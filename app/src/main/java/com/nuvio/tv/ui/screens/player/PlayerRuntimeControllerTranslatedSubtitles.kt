@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player

import android.widget.Toast
import androidx.media3.common.text.Cue
import androidx.media3.extractor.text.CuesWithTiming
import com.nuvio.tv.R
import com.nuvio.tv.core.discover.ask.AskFailure
import com.nuvio.tv.core.discover.ask.AskTranslation
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.ui.screens.discover.ask.failureText
import com.nuvio.tv.ui.screens.player.audiosync.AudioSyncFallback
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val TRANSLATED_SUBTITLES = ExperimentalSwitch("translated_subtitles", R.string.translated_subtitles, R.string.translated_subtitles_sub)

private const val TRANSLATED_SCHEME = "nuvio-translated://"

/** The subtitle the AI makes, in the list beside the add-ons' own. */
internal val Subtitle.isTranslated: Boolean get() = url.isTranslatedSubtitle
internal val String.isTranslatedSubtitle: Boolean get() = startsWith(TRANSLATED_SCHEME)

internal const val TRANSLATE_LINES = 40
/** The first lines come in a small batch, so they are there sooner. */
internal const val TRANSLATE_LINES_NOW = 15
private const val TRANSLATE_AHEAD_MS = 6 * 60_000L
private const val TRANSLATE_NOW_MS = 20_000L
private const val TRANSLATE_CHECK_MS = 2_000L
private const val TRANSLATE_RETRY_MS = 15_000L
private const val TRANSLATE_FAILURES = 5
private const val EMBEDDED_CHECK_MS = 5_000L
private const val EMBEDDED_CHECKS = 60

/** The AI can't help until the viewer changes something, so asking again is no use. */
private val FINAL_FAILURES = setOf(
    AskFailure.NO_KEY, AskFailure.BAD_KEY, AskFailure.NO_CREDIT, AskFailure.MODEL_GONE, AskFailure.REGION, AskFailure.REJECTED, AskFailure.DAILY_LIMIT
)

/**
 * The lines to translate next, from [positionMs] on: none while everything soon to be said is [done], so a video that is
 * stopped half way isn't translated to its end, and lines that load bit by bit wait until there are a few.
 */
internal fun nextLinesToTranslate(lines: List<SubtitleSyncCue>, done: Set<String>, positionMs: Long): List<String> {
    val open = lines.filter { it.endTimeMs >= positionMs && it.startTimeMs <= positionMs + TRANSLATE_AHEAD_MS && it.text !in done }
    val soon = open.isNotEmpty() && open.first().startTimeMs <= positionMs + TRANSLATE_NOW_MS
    val texts = open.map { it.text }.distinct()
    return when {
        soon -> texts.take(TRANSLATE_LINES_NOW)
        texts.size >= TRANSLATE_LINES -> texts.take(TRANSLATE_LINES)
        else -> emptyList()
    }
}

/** A subtitle language of the app as the AI is told it; the app's own "pt" is the one of Portugal. */
internal fun translationLocale(language: String): Locale =
    PlayerSubtitleUtils.normalizeLanguageCode(language).let { Locale.forLanguageTag(if (it == "pt") "pt-PT" else it) }

/** The language to translate to: the first preferred one, when neither the video nor an add-on has it and it isn't the one being spoken. */
private fun PlayerRuntimeController.translationTarget(state: PlayerUiState): String? {
    val target = subtitleLanguageTargets().firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
    val audio = selectedAudioTrackForSubtitleMatching(state) ?: return null
    if (selectedAudioLanguageTarget(audio)?.let { PlayerSubtitleUtils.matchesLanguageCode(it, target) } == true) return null
    if (findBestInternalSubtitleTrackIndex(state.subtitleTracks, listOf(target), normalOnly = true, selectedAudioTrack = audio) >= 0) return null
    if (state.serverSubtitleTracks.any { PlayerSubtitleUtils.matchesLanguageCode(it.language, target) }) return null
    if (state.addonSubtitles.any { !it.isFromSound && !addonSubtitleIsForced(it) && PlayerSubtitleUtils.matchesLanguageCode(it.lang, target) }) return null
    return target
}

/** Adds the translated subtitle to the list when there is none in the viewer's language and something to translate from. */
internal fun PlayerRuntimeController.offerTranslatedSubtitle() {
    if (!TRANSLATED_SUBTITLES.on(context).value || nuTubeVideoId() != null) return
    val state = _uiState.value
    if (state.isLive || state.isLoadingAddonSubtitles || !hasScannedTextTracksOnce) return
    val target = translationTarget(state) ?: return
    when (watching.aiReady) {
        false -> return
        null -> {
            if (watching.aiCheck == null) watching.aiCheck = scope.launch {
                watching.aiReady = withContext(Dispatchers.IO) { playerAsk(context).ready() }
                tryAutoSelectPreferredSubtitleFromAvailableTracks()
            }
            return
        }
        true -> Unit
    }
    if (subtitlesToRead().isEmpty() && embeddedSpokenLines().isEmpty()) return waitForEmbeddedLines()
    val subtitle = Subtitle(
        id = "translated-$target",
        url = "$TRANSLATED_SCHEME$target.srt",
        lang = target,
        addonName = context.getString(R.string.translated_subtitles_name),
        addonLogo = null
    )
    _uiState.update { it.copy(addonSubtitles = it.addonSubtitles + subtitle) }
}

/** The video's own subtitles are only known once a few lines of them have loaded. */
private fun PlayerRuntimeController.waitForEmbeddedLines() {
    val stream = currentStreamUrl
    if (watching.waitingFor == stream || isUsingMpvEngine() || _uiState.value.subtitleTracks.isEmpty()) return
    watching.waitingFor = stream
    scope.launch {
        repeat(EMBEDDED_CHECKS) {
            delay(EMBEDDED_CHECK_MS)
            if (currentStreamUrl != stream) return@launch
            if (embeddedSpokenLines().isNotEmpty()) {
                tryAutoSelectPreferredSubtitleFromAvailableTracks()
                return@launch
            }
        }
    }
}

/** Shows the translated [subtitle]: each line as it is spoken until its translation is there. */
internal fun PlayerRuntimeController.startTranslatedSubtitle(subtitle: Subtitle) {
    if (watching.translating?.isActive == true && _uiState.value.selectedAddonSubtitle?.url == subtitle.url) return
    disableSubtitles()
    pendingAddonSubtitleLanguage = null
    pendingAddonSubtitleTrackId = null
    pendingAudioSelectionAfterSubtitleRefresh = null
    _uiState.update { it.copy(selectedAddonSubtitle = subtitle, selectedSubtitleTrackIndex = -1) }
    val stream = currentStreamUrl
    if (watching.translatedFor != stream + subtitle.lang) {
        watching.translatedFor = stream + subtitle.lang
        watching.translated.clear()
    }
    watching.translating?.cancel()
    watching.translating = scope.launch {
        var mpvTrack: Int? = null
        fun current() = isActive && currentStreamUrl == stream && _uiState.value.selectedAddonSubtitle?.url == subtitle.url
        try {
            translateWhilePlaying(subtitle, ::current) { cues -> mpvTrack = showTranslated(subtitle, cues, mpvTrack) }
        } finally {
            if (currentStreamUrl == stream) mpvTrack?.let { mpvView?.removeSubtitleTrack(it) }
        }
    }
}

private suspend fun PlayerRuntimeController.translateWhilePlaying(subtitle: Subtitle, current: () -> Boolean, show: suspend (List<CuesWithTiming>) -> Unit) {
    val locale = translationLocale(subtitle.lang)
    val title = _uiState.value.let { it.contentName ?: it.title }
    val done = watching.translated
    var shown: Pair<Int, Int>? = null
    var failures = 0
    var stopped = false
    var saidEmpty = false
    while (current()) {
        val lines = spokenLines()
        if (!current()) return
        if (lines.isEmpty() && !saidEmpty) {
            saidEmpty = true
            sayWhy(context.getString(R.string.translated_subtitles_nothing))
        }
        val now = lines.size to done.size
        if (lines.isNotEmpty() && (now != shown || !isUsingMpvEngine() && activeSidecarSubtitleKey != subtitle.url)) {
            val words = HashMap(done)
            val cues = withContext(Dispatchers.Default) { translatedCues(lines, words) }
            if (!current()) return
            show(cues)
            shown = now
        }
        val next = if (stopped) emptyList() else nextLinesToTranslate(lines, done.keys, currentPlaybackPositionMs() ?: 0L)
        if (next.isEmpty()) {
            delay(TRANSLATE_CHECK_MS)
            continue
        }
        when (val answer = playerAsk(context).translate(next, locale, title)) {
            is AskTranslation.Lines -> {
                failures = 0
                // A line the answer left out stays as it was spoken, so it isn't asked for over and over.
                val mostlyThere = answer.byIndex.size >= next.size / 2
                next.forEachIndexed { i, line -> (answer.byIndex[i] ?: line.takeIf { mostlyThere })?.let { done[line] = it } }
            }
            is AskTranslation.Failed -> {
                failures++
                stopped = answer.failure in FINAL_FAILURES || failures >= TRANSLATE_FAILURES
                if (!stopped) delay(TRANSLATE_RETRY_MS * failures)
                else if (current()) sayWhy(context.getString(R.string.translated_subtitles_stopped, context.getString(failureText(answer.failure))))
            }
        }
    }
}

internal fun PlayerRuntimeController.sayWhy(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

internal fun translatedCues(lines: List<SubtitleSyncCue>, translated: Map<String, String>): List<CuesWithTiming> =
    PlayerSubtitleRtlFix.fixTimedCues(lines.map { line ->
        val cue = Cue.Builder().setText(translated[line.text] ?: line.text).build()
        CuesWithTiming(listOf(cue), line.startTimeMs * 1_000L, (line.endTimeMs - line.startTimeMs).coerceAtLeast(1L) * 1_000L)
    })

/** Puts [cues] on screen in place of the ones before; gives mpv's track for them. */
private suspend fun PlayerRuntimeController.showTranslated(subtitle: Subtitle, cues: List<CuesWithTiming>, mpvTrack: Int?): Int? {
    if (!isUsingMpvEngine()) {
        if (!commitPreparedSidecarSubtitle(subtitle.url, subtitle.url, cues, originalCues = cues)) startPreparedSidecarSubtitle(subtitle.url, cues, cues)
        return null
    }
    val path = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "subtitles").also { it.mkdirs() }
        File(folder, "mpv_translated_${hashCode()}.srt").apply { writeText(AudioSyncFallback.toSrt(cues)) }.absolutePath
    }
    val view = mpvView ?: return mpvTrack
    val wasPlaying = isPlaybackCurrentlyPlaying()
    val track = view.replaceExternalSubtitle(
        path = path,
        title = buildAddonSubtitleTrackId(subtitle),
        language = PlayerSubtitleUtils.normalizeLanguageCode(subtitle.lang),
        replaceTrackId = mpvTrack
    ) ?: return mpvTrack
    keepMpvPlayingIfNeeded(wasPlaying)
    updateMpvAvailableTracks()
    return track
}

/** The translated subtitle as a file, for what reads a subtitle's lines from its address. */
internal suspend fun PlayerRuntimeController.translatedSubtitleBody(): String {
    val lines = spokenLines()
    val words = HashMap(watching.translated)
    return withContext(Dispatchers.Default) { AudioSyncFallback.toSrt(translatedCues(lines, words)) }
}
