package com.nuvio.tv.core.appstore

import android.content.Context
import android.os.Build
import com.nuvio.tv.data.remote.api.GitHubReleaseApi
import com.nuvio.tv.data.remote.dto.GitHubAssetDto
import com.nuvio.tv.updater.Checksum
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The newest release of an app on GitHub. Without an account GitHub answers 60 questions an hour, so an answer is kept for
 * six hours, and after a refusal nothing is asked for a while.
 */
@Singleton
class GitHubApps @Inject constructor(
    @ApplicationContext context: Context,
    private val api: GitHubReleaseApi,
    private val client: OkHttpClient
) {
    private val prefs = context.getSharedPreferences("app_store_github", Context.MODE_PRIVATE)
    @Volatile private var refusedUntil = 0L

    /** The file of [repo]'s newest release for this TV; null when it has none, or GitHub can't be asked now. */
    suspend fun latest(repo: String): StoreFile? = withContext(Dispatchers.IO) {
        val kept = kept(repo)
        val now = System.currentTimeMillis()
        if (kept != null && now - kept.at in 0..KEEP_MS || now < refusedUntil) return@withContext kept?.file
        val (owner, name) = repo.split('/').takeIf { it.size == 2 } ?: return@withContext null
        try {
            val response = api.getLatestRelease(owner, name)
            when {
                response.isSuccessful -> {
                    val release = response.body()
                    val asset = release?.let { pick(it.assets, Build.SUPPORTED_ABIS.orEmpty().toList()) }
                    val file = asset?.let {
                        StoreFile(
                            StoreSource.GITHUB, release.tagName.orEmpty(), null, it.browserDownloadUrl,
                            Checksum.fromDigest(it.digest), it.size ?: 0,
                            // The same file as last time: who signed it is known.
                            kept?.file?.takeIf { old -> old.url == it.browserDownloadUrl && old.size == it.size }?.signers.orEmpty()
                        )
                    }
                    file.also { keep(repo, it, now) }
                }
                response.code() == 404 -> { keep(repo, null, now); null }
                response.code() == 403 || response.code() == 429 -> { refusedUntil = now + REST_MS; kept?.file }
                else -> kept?.file
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            kept?.file
        }
    }

    /** [file] with who signed it, read from the file on GitHub; unchanged when that can't be read. */
    suspend fun withSigners(repo: String, file: StoreFile): StoreFile = if (file.signers.isNotEmpty()) file else withContext(Dispatchers.IO) {
        val signers = try {
            ApkSigners.read(file.size) { from, count -> part(file.url, from, count) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptySet()
        }
        file.copy(signers = signers).also { if (signers.isNotEmpty()) keep(repo, it, kept(repo)?.at ?: 0) }
    }

    private fun part(url: String, from: Long, count: Int): ByteArray {
        val request = Request.Builder().url(url).header("Range", "bytes=$from-${from + count - 1}").header("Accept-Encoding", "identity").build()
        client.newCall(request).execute().use { response ->
            // A server that sends the whole file instead is left alone.
            if (response.code != 206) throw IOException("HTTP ${response.code}")
            return checkNotNull(response.body).source().readByteArray(count.toLong())
        }
    }

    private class Kept(val at: Long, val file: StoreFile?)

    private fun kept(repo: String): Kept? = runCatching {
        val json = JSONObject(prefs.getString(repo, null) ?: return null)
        Kept(
            json.getLong("at"),
            json.optString("url").ifEmpty { null }?.let { url ->
                val signers = json.optJSONArray("signers") ?: JSONArray()
                StoreFile(
                    StoreSource.GITHUB, json.optString("tag"), null, url, json.optString("sha256").ifEmpty { null },
                    json.optLong("size"), (0 until signers.length()).map(signers::getString).toSet()
                )
            }
        )
    }.getOrNull()

    private fun keep(repo: String, file: StoreFile?, at: Long) {
        val json = JSONObject().put("at", at)
        if (file != null) json.put("tag", file.versionName).put("url", file.url).put("sha256", file.sha256.orEmpty()).put("size", file.size).put("signers", JSONArray(file.signers))
        prefs.edit().putString(repo, json.toString()).apply()
    }

    internal companion object {
        private const val KEEP_MS = 6 * 60 * 60_000L
        private const val REST_MS = 20 * 60_000L

        /** How makers write a processor in a file's name. */
        private val ABI_NAMES = listOf(
            "arm64-v8a" to Regex("arm64|aarch64|armv8|v8a"),
            "armeabi-v7a" to Regex("armeabi|armv7|arm32|v7a|(?<![a-z])arm(?![a-z0-9])"),
            "x86_64" to Regex("x86[_-]64|x64|amd64"),
            "x86" to Regex("x86(?![_-]64)|i686")
        )
        private val TEST = Regex("debug|unsigned|(?<![a-z])(wear|wearos|auto|automotive|benchmark)(?![a-z])")
        private val TV = Regex("(?<![a-z])(tv|leanback|androidtv|firetv|atv)(?![a-z])")
        private val PHONE = Regex("(?<![a-z])(mobile|phone)(?![a-z])")

        /**
         * The APK of a release for a TV with these processors, the best one first in [abis]; null when there is none for it.
         * One made for a TV goes before one for phones, and the exact processor before one for all of them.
         */
        fun pick(assets: List<GitHubAssetDto>, abis: List<String>): GitHubAssetDto? = assets
            .mapNotNull { asset ->
                val name = asset.name.lowercase(Locale.ROOT)
                if (!name.endsWith(".apk") || TEST.containsMatchIn(name)) return@mapNotNull null
                val made = ABI_NAMES.filter { it.second.containsMatchIn(name) }.map { it.first }
                val fit = if (made.isEmpty() || made.size > 1) GENERAL else abis.indexOf(made.single()).takeIf { it >= 0 }?.let { if (it == 0) 0 else GENERAL + it }
                if (fit == null || made.size > 1 && made.none { it in abis }) null
                else asset to ((if (TV.containsMatchIn(name)) 0 else if (PHONE.containsMatchIn(name)) 200 else 100) + fit)
            }
            .minWithOrNull(compareBy({ it.second }, { it.first.name.length }))?.first

        private const val GENERAL = 1
    }
}
