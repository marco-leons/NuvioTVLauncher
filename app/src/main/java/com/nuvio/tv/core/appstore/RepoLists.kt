package com.nuvio.tv.core.appstore

import android.content.Context
import android.os.Build
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.updater.Checksum
import com.squareup.moshi.JsonReader
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.HashingSource
import okio.blackholeSink
import okio.buffer
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.jar.JarFile
import javax.inject.Inject
import javax.inject.Singleton

/** F-Droid and IzzyOnDroid. [certificate] is the SHA-256 of the key each signs its list with, as its site shows it. */
internal enum class RepoSite(val source: StoreSource, val address: String, val certificate: String) {
    IZZY(StoreSource.IZZY, "https://apt.izzysoft.de/fdroid/repo", "3bf0d6abfeae2f401707b6d966be743bf0eee49c2561b9ba39073711f628937a"),
    FDROID(StoreSource.FDROID, "https://f-droid.org/repo", "43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab")
}

/**
 * The lists of F-Droid and IzzyOnDroid, kept on this TV. They are looked at only while the App Store is open, twice a day at
 * most, and fetched only when they changed. A list counts only when the site's own key signed it.
 */
@Singleton
class RepoLists @Inject constructor(@ApplicationContext private val context: Context, client: OkHttpClient) {
    private val client = client.newBuilder().callTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS).build()
    private val prefs get() = context.getSharedPreferences("app_store", Context.MODE_PRIVATE)
    private val folder get() = File(context.filesDir, "app_store")

    private fun file(site: RepoSite) = File(folder, "${site.name.lowercase()}.tsv")

    /** The apps kept from last time; empty the first time. */
    internal suspend fun kept(): List<StoreApp> = withContext(Dispatchers.IO) { RepoSite.entries.flatMap(::read) }

    private fun read(site: RepoSite): List<StoreApp> = runCatching {
        file(site).bufferedReader().use { lines ->
            RepoIndexFile.readHead(lines) ?: return emptyList()
            lines.lineSequence().mapNotNull { RepoIndexFile.readApp(it, site.source, site.address) }.toList()
        }
    }.getOrDefault(emptyList())

    suspend fun description(app: StoreApp): String? = withContext(Dispatchers.IO) {
        RepoSite.entries.firstNotNullOfOrNull { site ->
            runCatching { file(site).bufferedReader().use { RepoIndexFile.description(it.lineSequence(), app.packages) } }.getOrNull()
        }
    }

    /** Fetches what is out of date. Returns the sites that couldn't be reached. [now]: also when it was looked at just before. */
    internal suspend fun refresh(now: Boolean, onNew: suspend () -> Unit): List<RepoSite> = withContext(Dispatchers.IO) {
        RepoSite.entries.filter { site ->
            try {
                if (refresh(site, now)) onNew()
                false
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("AppStore", "Could not read ${site.name}", e)
                true
            }
        }
    }

    private fun refresh(site: RepoSite, now: Boolean): Boolean {
        val device = device()
        val madeFor = listOf(device.sdk, device.abis.joinToString(","), device.languages.first()).joinToString("|")
        val kept = runCatching { file(site).bufferedReader().use(RepoIndexFile::readHead) }.getOrNull()
        val usable = kept?.madeFor == madeFor
        val checked = "checked_${site.name}"
        val age = System.currentTimeMillis() - prefs.getLong(checked, 0)
        if (usable && !now && age in 0..CHECK_EVERY_MS) return false

        val entry = entry(site)
        val stamp = entry.getLong("timestamp")
        // An older list than the one here is an old copy: it could hide an update that fixes something.
        val fetches = !usable || stamp > kept.stamp
        if (fetches) fetch(site, entry.getJSONObject("index"), RepoIndexFile.Head(stamp, madeFor), device)
        prefs.edit().putLong(checked, System.currentTimeMillis()).apply()
        return fetches
    }

    /** The small signed file that says what the list should be. */
    private fun entry(site: RepoSite): JSONObject {
        val jar = File.createTempFile("entry", ".jar", context.cacheDir)
        try {
            get("${site.address}/entry.jar").use { response -> jar.outputStream().use { checkNotNull(response.body).byteStream().copyTo(it) } }
            return JSONObject(signedEntry(jar, site.certificate))
        } finally {
            jar.delete()
        }
    }

    private fun fetch(site: RepoSite, index: JSONObject, head: RepoIndexFile.Head, device: RepoDevice) {
        folder.mkdirs()
        val part = File(folder, "${site.name.lowercase()}.part")
        try {
            get(site.address + index.getString("name")).use { response ->
                val hashed = HashingSource.sha256(checkNotNull(response.body).source())
                val source = hashed.buffer()
                part.bufferedWriter().use { out ->
                    RepoIndexFile.writeHead(out, head)
                    RepoIndex(JsonReader.of(source), site.source, site.address, device).read { RepoIndexFile.writeApp(out, it) }
                }
                source.readAll(blackholeSink())
                if (hashed.hash.hex() != index.getString("sha256").lowercase()) throw IOException("The list of ${site.name} is damaged")
            }
            if (!part.renameTo(file(site))) throw IOException("Could not keep the list of ${site.name}")
        } finally {
            part.delete()
        }
    }

    private fun get(url: String): Response {
        val response = client.newCall(Request.Builder().url(url).build()).execute()
        if (!response.isSuccessful) response.use { throw IOException("HTTP ${it.code}") }
        return response
    }

    private fun device(): RepoDevice {
        val locale = context.withAppLocale().resources.configuration.locales[0] ?: Locale.getDefault()
        return RepoDevice(Build.VERSION.SDK_INT, Build.SUPPORTED_ABIS.orEmpty().toList(), listOf(locale.toLanguageTag(), locale.language, "en-US", "en", "en-GB").distinct())
    }

    internal companion object {
        private const val CHECK_EVERY_MS = 12 * 60 * 60_000L

        /** entry.json out of [jar], only when it was signed with the key [certificate]. Reading it all is what checks the signature. */
        fun signedEntry(jar: File, certificate: String): String = JarFile(jar, true).use { file ->
            val entry = file.getJarEntry("entry.json") ?: throw IOException("No entry.json")
            val text = file.getInputStream(entry).use { it.readBytes() }.decodeToString()
            val signer = entry.codeSigners?.singleOrNull()?.signerCertPath?.certificates?.firstOrNull() ?: throw SecurityException("The list isn't signed")
            if (signer.encoded.sha256() != certificate) throw SecurityException("The list is signed with another key")
            text
        }
    }
}

internal fun ByteArray.sha256(): String = Checksum.toHex(MessageDigest.getInstance("SHA-256").digest(this))
