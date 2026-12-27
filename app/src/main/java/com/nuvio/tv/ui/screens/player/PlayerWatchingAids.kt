@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player

import android.content.Context
import com.nuvio.tv.core.discover.ask.AskService
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.ui.screens.player.autosync.EmbeddedSubtitleCueStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/** What the recap, the translated subtitles and the subtitles for a skip back keep while a video plays. */
internal class PlayerWatchingAids {
    var skipBack: SkipBackSubtitles? = null
    /** Every subtitle the add-ons gave, also those Preferred Languages Only hides. */
    var fetchedSubtitles: List<Subtitle> = emptyList()
    /** The spoken lines read for a stream, by its address; empty when no add-on's subtitle could be read. */
    var spoken: Pair<String, List<SubtitleSyncCue>>? = null
    /** Whether an AI is set up; null until it was looked up. */
    var aiReady: Boolean? = null
    var aiCheck: Job? = null
    var translating: Job? = null
    /** Writes down what is said, and the lines of it for a stream by its address. */
    var listening: Job? = null
    var fromSound: Pair<String, List<SubtitleSyncCue>>? = null
    /** The stream whose own subtitles are being waited for, to translate from. */
    var waitingFor: String? = null
    /** Lines already translated, by what was said, for [translatedFor]. */
    val translated = HashMap<String, String>()
    var translatedFor: String? = null
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface PlayerAskEntryPoint {
    fun askService(): AskService
}

/** The AI set up under Discover, for the player. */
internal fun playerAsk(context: Context): AskService =
    EntryPointAccessors.fromApplication(context.applicationContext, PlayerAskEntryPoint::class.java).askService()

private const val SUBTITLES_TO_TRY = 3
private val PICTURE_SUBTITLES = setOf("sup", "sub", "idx")

/** [subtitles] that hold readable text, the easiest to follow the story with first: [languages] in their order, then the rest. */
internal fun readableSubtitles(subtitles: List<Subtitle>, languages: List<String>): List<Subtitle> =
    subtitles
        .filterNot { it.isMadeHere || addonSubtitleIsForced(it) || it.url.substringBefore('?').substringAfterLast('.').lowercase() in PICTURE_SUBTITLES }
        .sortedBy { subtitle -> languages.indexOfFirst { PlayerSubtitleUtils.matchesLanguageCode(subtitle.lang, it) }.let { if (it < 0) languages.size else it } }

/** The add-ons' subtitles to read the spoken lines from: in the language being spoken first, then English. */
internal fun PlayerRuntimeController.subtitlesToRead(): List<Subtitle> {
    val audio = selectedAudioTrackForSubtitleMatching(_uiState.value)?.let(::selectedAudioLanguageTarget)
    return readableSubtitles(streamSubtitles + watching.fetchedSubtitles, listOfNotNull(audio, contentLanguage, "en").distinct())
}

/** What is said in the video, with its times: from the add-ons' subtitles, else as much as the video's own have shown so far. */
internal suspend fun PlayerRuntimeController.spokenLines(): List<SubtitleSyncCue> {
    val stream = currentStreamUrl
    watching.spoken?.takeIf { it.first == stream }?.let { return it.second.ifEmpty { embeddedSpokenLines() } }
    val subtitles = subtitlesToRead().take(SUBTITLES_TO_TRY)
    for (subtitle in subtitles) {
        val lines = try {
            val body = downloadSubtitleBody(subtitle.url, subtitle.lang, subtitle.headers)
            withContext(Dispatchers.Default) {
                parseSidecarTimedCuesRobust(body, subtitle.url).cues.map { timed ->
                    val start = timed.startTimeUs / 1_000L
                    val length = timed.durationUs.takeIf { it > 0 }?.div(1_000L) ?: OPEN_ENDED_LINE_MS
                    SubtitleSyncCue(start, start + length, timed.cues.mapNotNull { it.text?.toString()?.trim() }.filter(String::isNotEmpty).joinToString("\n"))
                }.filter { it.text.isNotBlank() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        if (lines.isNotEmpty()) {
            watching.spoken = stream to lines
            return lines
        }
    }
    if (subtitles.isNotEmpty()) watching.spoken = stream to emptyList() // None could be read: don't download them again
    return embeddedSpokenLines()
}

/** The lines of the video's own subtitles that went by so far, with what is loaded ahead. ExoPlayer only: mpv keeps them to itself. */
internal fun PlayerRuntimeController.embeddedSpokenLines(): List<SubtitleSyncCue> {
    if (isUsingMpvEngine()) return emptyList()
    val audio = selectedAudioTrackForSubtitleMatching(_uiState.value)?.let(::selectedAudioLanguageTarget)
    val tracks = EmbeddedSubtitleCueStore.candidateTracks(currentStreamUrl, audio ?: "en")
        .map { track -> track.copy(cues = track.cues.filter { it.text.isNotBlank() }) }
        .filter { it.cues.isNotEmpty() }
    val best = tracks.firstOrNull() ?: return emptyList()
    // A skip starts a new list for the same track: put them together again.
    return tracks.filter { it.key == best.key }.flatMap { it.cues }.distinct().sortedBy { it.startTimeMs }
}

private const val OPEN_ENDED_LINE_MS = 3_000L
