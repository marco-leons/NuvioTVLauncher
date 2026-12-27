package com.nuvio.tv.ui.screens.player.audiosync.asr

import com.nuvio.tv.ui.screens.player.SubtitleSyncCue

private const val LINE_CHARS = 42
private const val CUE_CHARS = LINE_CHARS * 2
private const val PAUSE_MS = 900L
private const val WORD_MS = 700L
private const val SHORTEST_CUE_MS = 1_200L
private const val LONGEST_CUE_MS = 6_000L

/** Word starts that are written with a capital wherever they stand. */
private val SPEAKER = Regex("^i('|$)")

/**
 * [words] of one stretch of speech (seconds from its start, word) as subtitles: two lines at most, and a new one after a
 * pause. The model writes only capitals and no full stops, so just the first letter of the stretch gets one.
 */
internal fun soundCues(startMs: Long, endMs: Long, words: List<Pair<Double, String>>): List<SubtitleSyncCue> {
    val spoken = words.mapNotNull { (at, word) ->
        word.trim().lowercase().takeIf { it.isNotEmpty() }?.let { startMs + (at * 1_000).toLong() to it.replace(SPEAKER, "I$1") }
    }
    if (spoken.isEmpty()) return emptyList()
    val groups = ArrayList<ArrayList<Pair<Long, String>>>()
    var chars = 0
    spoken.forEach { word ->
        val last = groups.lastOrNull()?.last()
        if (last == null || word.first - last.first > PAUSE_MS + WORD_MS || chars + word.second.length + 1 > CUE_CHARS) {
            groups += arrayListOf(word)
            chars = word.second.length
        } else {
            groups.last() += word
            chars += word.second.length + 1
        }
    }
    return groups.mapIndexed { i, group ->
        val from = group.first().first
        val next = groups.getOrNull(i + 1)?.first()?.first ?: Long.MAX_VALUE
        val said = maxOf(group.last().first + WORD_MS, if (i == groups.lastIndex) endMs else 0L, from + SHORTEST_CUE_MS)
        val text = group.joinToString(" ") { it.second }.let { if (i == 0) it.replaceFirstChar(Char::titlecase) else it }
        SubtitleSyncCue(from, minOf(said, from + LONGEST_CUE_MS, next), twoLines(text))
    }
}

/** [text] over two lines about as long as each other when it is too long for one. */
private fun twoLines(text: String): String {
    if (text.length <= LINE_CHARS) return text
    val at = text.indices.filter { text[it] == ' ' }.minByOrNull { kotlin.math.abs(it - text.length / 2) } ?: return text
    return text.substring(0, at) + "\n" + text.substring(at + 1)
}

/** [lines] with those of a stretch just heard put in; what was there before from the same moments (a skip back) goes. */
internal fun withSoundCues(lines: List<SubtitleSyncCue>, startMs: Long, endMs: Long, heard: List<SubtitleSyncCue>): List<SubtitleSyncCue> =
    (lines.filterNot { it.startTimeMs in startMs until endMs } + heard).sortedBy { it.startTimeMs }

/** Whether a TV keeps up with the speech: fed how long each stretch was and how long it took to write down. */
internal class SpeechPace {
    private var spokenMs = 0L
    private var workedMs = 0L

    /** True once enough was heard to know that the words come slower than they are spoken. */
    fun tooSlow(speechMs: Long, tookMs: Long): Boolean {
        spokenMs += speechMs
        workedMs += tookMs
        return spokenMs >= JUDGED_AFTER_MS && workedMs > spokenMs * KEEPS_UP
    }

    private companion object {
        const val JUDGED_AFTER_MS = 30_000L
        /** Below 1, as the TV has the film to play too. */
        const val KEEPS_UP = 0.8
    }
}

/** Which of the stretches waiting to be written down is next: the one spoken soonest, and what has gone by last, newest first. */
internal fun nextStretch(startsMs: List<Long>, positionMs: Long): Int? =
    startsMs.indices.minByOrNull { i -> (startsMs[i] - positionMs).let { if (it >= -SPEECH_GOING_ON_MS) it else Long.MAX_VALUE / 2 - it } }

/** The longest stretch there is, so one that began this long ago may still be going on. */
private const val SPEECH_GOING_ON_MS = 12_000L
