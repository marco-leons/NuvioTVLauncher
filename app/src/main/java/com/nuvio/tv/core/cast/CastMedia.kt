package com.nuvio.tv.core.cast

import androidx.annotation.StringRes
import com.nuvio.tv.R

/** A stream as a Google Cast device gets it. The phone's [CastRelay] fetches [url] with [headers] for it. */
data class CastMedia(
    val url: String,
    val mimeType: String,
    val headers: Map<String, String> = emptyMap(),
    val live: Boolean = false,
    /** A live MPEG-TS stream, which the relay cuts into HLS: Cast devices don't play one as it comes. */
    val rawTs: Boolean = false,
    val subtitle: CastSubtitle? = null,
)

/** A subtitle file to show with it, [delayMs] later than its own times. */
data class CastSubtitle(val url: String, val headers: Map<String, String> = emptyMap(), val language: String? = null, val name: String? = null, val delayMs: Long = 0L)

/** Why something can't be cast, as a text for the viewer. */
class CastFailure(@StringRes val messageRes: Int) : Exception()

/** What kind of stream an address is, for the type a Cast device has to be told. */
object CastTypes {
    const val HLS = "application/x-mpegURL"
    const val DASH = "application/dash+xml"
    const val MP4 = "video/mp4"
    const val TS = "video/mp2t"

    private val byExtension = mapOf(
        "m3u8" to HLS, "m3u" to HLS, "mpd" to DASH, "mp4" to MP4, "m4v" to MP4, "mov" to MP4, "webm" to "video/webm",
        "mkv" to "video/x-matroska", "ts" to TS, "m2ts" to TS, "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac",
        "ogg" to "audio/ogg", "opus" to "audio/ogg", "flac" to "audio/flac", "wav" to "audio/wav",
    )

    /** Files no Cast device can open, whatever is in them. */
    private val refused = setOf("avi", "wmv", "flv", "iso", "vob", "rmvb", "mpg", "mpeg", "3gp")

    private fun extension(name: String?): String? =
        name?.substringBefore('?')?.substringBefore('#')?.substringAfterLast('/')?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotEmpty() }

    /** The type of [url], by the name of its file ([filename] when the address doesn't end in one); null when it doesn't say. */
    fun of(url: String, filename: String? = null): String? {
        val extensions = listOfNotNull(extension(url), extension(filename))
        if (extensions.any { it in refused }) throw CastFailure(R.string.cast_error_format)
        return extensions.firstNotNullOfOrNull(byExtension::get)
    }

    /** The type of a stream by its first bytes ([start]) and what its server calls it ([told]); null when neither says. */
    fun of(start: ByteArray, told: String?): String? {
        val text = start.toString(Charsets.ISO_8859_1)
        val name = told?.substringBefore(';')?.trim()?.lowercase()
        return when {
            "#EXTM3U" in text -> HLS
            "<MPD" in text -> DASH
            text.startsWith("G") && (start.size <= TS_PACKET || start[TS_PACKET] == 'G'.code.toByte()) -> TS
            text.startsWith("ftyp", 4) -> if (name?.startsWith("audio/") == true) "audio/mp4" else MP4
            text.startsWith("\u001A\u0045\u00DF\u00A3") -> if ("webm" in text) "video/webm" else "video/x-matroska"
            text.startsWith("ID3") -> "audio/mpeg"
            text.startsWith("OggS") -> "audio/ogg"
            text.startsWith("fLaC") -> "audio/flac"
            text.startsWith("RIFF") && text.startsWith("WAVE", 8) -> "audio/wav"
            text.startsWith("RIFF") || text.startsWith("FLV") -> throw CastFailure(R.string.cast_error_format)
            name != null && (name.startsWith("video/") || name.startsWith("audio/")) -> name
            else -> null
        }
    }

    private const val TS_PACKET = 188
}
