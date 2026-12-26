package com.nuvio.tv.core.cast

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/** Turns the usual subtitle file (SRT) into the kind a Cast device reads (WebVTT). */
internal object CastSubtitles {
    const val TYPE = "text/vtt"

    /** Only these: an ASS file is drawn by the player itself, and a Cast device has nothing for it. */
    fun canShow(url: String): Boolean = url.startsWith("http", ignoreCase = true) &&
        url.substringBefore('?').substringBefore('#').substringAfterLast('.').lowercase() !in setOf("ass", "ssa", "sup", "sub", "idx", "ttml", "zip")

    fun toWebVtt(file: ByteArray, delayMs: Long = 0L): String {
        val text = decode(file).removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val cues = text.lines().joinToString("\n") { line -> TIMES.matchEntire(line.trim())?.let { cueLine(it, delayMs) } ?: line.replace(STYLE, "") }
        return if (cues.trimStart().startsWith("WEBVTT")) cues.trimStart() else "WEBVTT\n\n" + cues.trimStart()
    }

    /** Older files are often not in UTF-8. */
    private fun decode(file: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file)).toString()
    } catch (_: CharacterCodingException) {
        file.toString(charset("windows-1252"))
    }

    private fun cueLine(match: MatchResult, delayMs: Long): String {
        val (from, to, rest) = match.destructured
        return "${shifted(from, delayMs)} --> ${shifted(to, delayMs)}${if (match.value.contains(',')) "" else rest}"
    }

    private fun shifted(time: String, delayMs: Long): String {
        val (clock, fraction) = time.replace(',', '.').split('.')
        val seconds = clock.split(':').fold(0L) { sum, part -> sum * 60 + part.toLong() }
        val ms = (seconds * 1000 + fraction.padEnd(3, '0').toLong() + delayMs).coerceAtLeast(0L)
        return "%02d:%02d:%02d.%03d".format(java.util.Locale.ROOT, ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
    }

    private const val TIME = """((?:\d{1,3}:)?\d{1,2}:\d{2}[.,]\d{1,3})"""
    private val TIMES = Regex("""$TIME\s*-->\s*$TIME(.*)""")
    private val STYLE = Regex("""\{\\[^}]*\}""")
}
