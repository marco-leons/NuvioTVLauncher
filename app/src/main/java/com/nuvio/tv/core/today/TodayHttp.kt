package com.nuvio.tv.core.today

import android.content.Context
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.network.IPv4FirstDns
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * How the Today page asks its sources. Not the app's shared client: that one logs addresses, and a private calendar's
 * address is its key. Transitous and OpenStreetMap want to know which app is asking and where to reach its makers.
 */
@Singleton
class TodayHttp @Inject constructor(@ApplicationContext context: Context) {
    class Refused(val code: Int) : IOException("HTTP $code")

    private val client by lazy {
        OkHttpClient.Builder()
            .dns(IPv4FirstDns())
            .followSslRedirects(false) // Never on to a page that anyone on the way can read
            .cache(Cache(File(context.cacheDir, "today_http"), CACHE_BYTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .build()
    }

    /** What [url] answers, as text. [secret]: its address or [key] is private, so nothing of it is kept on the TV. */
    suspend fun text(url: String, key: String? = null, secret: Boolean = key != null): String = String(bytes(url, key, secret), Charsets.UTF_8)

    suspend fun bytes(url: String, key: String? = null, secret: Boolean = key != null): ByteArray =
        ask(request(url, key).apply { if (secret) cacheControl(CacheControl.Builder().noStore().build()) }.build())

    /** Sends an empty POST, which is how Todoist ticks a task off. */
    suspend fun post(url: String, key: String) { ask(request(url, key).post(ByteArray(0).toRequestBody()).build()) }

    /** Sends [body], for a source that takes its question that way. What it answers, as text. */
    suspend fun send(url: String, body: String, type: String): String =
        String(ask(request(url, key = null).post(body.toByteArray().toRequestBody(type.toMediaType())).build()), Charsets.UTF_8)

    private fun request(url: String, key: String?) = Request.Builder().url(url).header("User-Agent", USER_AGENT)
        .apply { if (key != null) header("Authorization", "Bearer $key") }

    private suspend fun ask(request: Request): ByteArray = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw Refused(response.code)
            val source = response.body?.source() ?: return@use ByteArray(0)
            if (source.request(MAX_BYTES + 1)) throw IOException("Too large")
            source.readByteArray()
        }
    }

    companion object {
        val USER_AGENT = "NuvioTVLauncher/${BuildConfig.VERSION_NAME} (+https://github.com/marco-leons/NuvioTVLauncher)"
        private const val CACHE_BYTES = 20L * 1024 * 1024
        private const val MAX_BYTES = 8L * 1024 * 1024
    }
}

internal fun String.forUrl(): String = java.net.URLEncoder.encode(this, "UTF-8")
