package com.nuvio.tv.core.cast

import com.nuvio.tv.R
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** Gets a stream ready for a Cast device: what kind it is, and whether one can play it at all. */
object CastProbe {
    /**
     * [url] as [CastMedia]. Its kind comes from [mimeType] or its name; when neither says, from its first bytes.
     * [ownServer]: [url] is a small server in this app that only hands out a playlist (nuTube), so the relay can read it.
     */
    suspend fun media(
        url: String,
        headers: Map<String, String>,
        filename: String? = null,
        mimeType: String? = null,
        live: Boolean = false,
        subtitle: CastSubtitle? = null,
        ownServer: Boolean = false,
    ): CastMedia {
        val scheme = url.substringBefore(':', "").lowercase()
        val onNetwork = scheme == "http" || scheme == "https"
        if (!onNetwork && scheme != "file" && !url.startsWith("/")) throw CastFailure(R.string.cast_error_phone_only)
        // A torrent, Usenet or a provider's own player runs inside the app and can't be read by two at once.
        if (onNetwork && !ownServer && isOnThisPhone(url)) throw CastFailure(R.string.cast_error_phone_only)
        val type = CastTypes.of(url, filename) ?: castName(mimeType) ?: (if (onNetwork) readType(url, headers) else null)
            ?: if (live) CastTypes.TS else CastTypes.MP4
        return CastMedia(url, type, headers, live, rawTs = live && type == CastTypes.TS, subtitle = subtitle)
    }

    fun isOnThisPhone(url: String): Boolean =
        url.substringAfter("://", "").substringBefore('/').substringAfterLast('@').let { it.startsWith("127.") || it.startsWith("localhost") || it.startsWith("[::1]") }

    /** The player's own names for the same kinds. */
    private fun castName(mimeType: String?): String? = when (mimeType?.lowercase()) {
        null, "" -> null
        "application/x-mpegurl", "application/vnd.apple.mpegurl" -> CastTypes.HLS
        CastTypes.DASH -> CastTypes.DASH
        "video/mp2t" -> CastTypes.TS
        else -> mimeType.takeIf { it.startsWith("video/") || it.startsWith("audio/") }
    }

    private suspend fun readType(url: String, headers: Map<String, String>): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).apply {
            headers.forEach { (name, value) -> header(name, value) }
            if (headers.keys.none { it.equals("User-Agent", true) }) header("User-Agent", CastRelay.USER_AGENT)
        }.build()
        try {
            CastRelay.http().newCall(request).execute().use { answer ->
                if (!answer.isSuccessful) return@use null
                val source = checkNotNull(answer.body).source()
                source.request(PEEK_BYTES)
                CastTypes.of(source.buffer.snapshot().toByteArray().let { it.copyOf(minOf(it.size, PEEK_BYTES.toInt())) }, answer.header("Content-Type"))
            }
        } catch (_: IOException) {
            null
        }
    }

    private const val PEEK_BYTES = 512L
}
