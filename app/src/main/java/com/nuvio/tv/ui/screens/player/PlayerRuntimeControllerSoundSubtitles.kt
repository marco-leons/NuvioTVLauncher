@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.R
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.ui.screens.player.audiosync.AudioSyncFallback
import com.nuvio.tv.ui.screens.player.audiosync.AudioSyncTaps
import com.nuvio.tv.ui.screens.player.audiosync.asr.AsrModel
import com.nuvio.tv.ui.screens.player.audiosync.asr.SoundListener
import com.nuvio.tv.ui.screens.player.audiosync.selectedAudioFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val SOUND_SUBTITLES = ExperimentalSwitch("sound_subtitles", R.string.sound_subtitles, R.string.sound_subtitles_sub)

private const val SOUND_SCHEME = "nuvio-sound://"
private const val ENGLISH = "en"
private const val CHECK_MS = 400L

/** The subtitle the TV writes down from the sound. */
internal val Subtitle.isFromSound: Boolean get() = url.isSoundSubtitle
internal val String.isSoundSubtitle: Boolean get() = startsWith(SOUND_SCHEME)

/** Made while the video plays, from its sound or by the AI: there is no file to read or to time. */
internal val Subtitle.isMadeHere: Boolean get() = isTranslated || isFromSound

/** English is what the speech model knows. Audio that doesn't say its language counts when the title is in English. */
private fun PlayerRuntimeController.speaksEnglish(): Boolean {
    val audio = selectedAudioTrackForSubtitleMatching(_uiState.value) ?: return false
    val language = selectedAudioLanguageTarget(audio) ?: contentLanguage ?: return false
    return PlayerSubtitleUtils.matchesLanguageCode(language, ENGLISH)
}

/** Adds the subtitle to the list when there is no other in English, the video is in English and the speech model is on the TV. */
internal fun PlayerRuntimeController.offerSoundSubtitle() {
    if (!SOUND_SUBTITLES.on(context).value || nuTubeVideoId() != null || isUsingMpvEngine()) return
    val state = _uiState.value
    if (state.isLive || state.isLoadingAddonSubtitles || !hasScannedTextTracksOnce || !speaksEnglish()) return
    if (state.addonSubtitles.any { it.isFromSound || !addonSubtitleIsForced(it) && PlayerSubtitleUtils.matchesLanguageCode(it.lang, ENGLISH) }) return
    if (state.serverSubtitleTracks.any { PlayerSubtitleUtils.matchesLanguageCode(it.language, ENGLISH) }) return
    val audio = selectedAudioTrackForSubtitleMatching(state)
    if (findBestInternalSubtitleTrackIndex(state.subtitleTracks, listOf(ENGLISH), normalOnly = true, selectedAudioTrack = audio) >= 0) return
    if (!AsrModel.isReady(context)) return
    val subtitle = Subtitle(
        id = "sound-$ENGLISH", url = "$SOUND_SCHEME$ENGLISH.srt", lang = ENGLISH,
        addonName = context.getString(R.string.sound_subtitles_name), addonLogo = null
    )
    _uiState.update { it.copy(addonSubtitles = it.addonSubtitles + subtitle) }
}

/** Shows what is said as the TV writes it down, until another subtitle is picked or the TV turns out too slow. */
internal fun PlayerRuntimeController.startSoundSubtitle(subtitle: Subtitle) {
    if (watching.listening?.isActive == true && _uiState.value.selectedAddonSubtitle?.url == subtitle.url) return
    disableSubtitles()
    pendingAddonSubtitleLanguage = null
    pendingAddonSubtitleTrackId = null
    pendingAudioSelectionAfterSubtitleRefresh = null
    _uiState.update { it.copy(selectedAddonSubtitle = subtitle, selectedSubtitleTrackIndex = -1) }
    val stream = currentStreamUrl
    watching.listening?.cancel()
    watching.listening = scope.launch {
        val listener = SoundListener(context.applicationContext, stream, watching.fromSound?.takeIf { it.first == stream }?.second.orEmpty())
        AudioSyncTaps.hear(listener)
        try {
            sayWhy(context.getString(R.string.sound_subtitles_start))
            showWhatIsSaid(subtitle, listener) { isActive && currentStreamUrl == stream && _uiState.value.selectedAddonSubtitle?.url == subtitle.url }
        } finally {
            AudioSyncTaps.stopHearing(listener)
            listener.close()
            watching.fromSound = stream to listener.lines
        }
    }
}

private suspend fun PlayerRuntimeController.showWhatIsSaid(subtitle: Subtitle, listener: SoundListener, current: () -> Boolean) {
    var shown: List<SubtitleSyncCue>? = null
    while (current()) {
        listener.positionMs = currentPlaybackPositionMs() ?: 0L
        _exoPlayer?.currentTracks?.selectedAudioFormat()?.let { listener.audio = it }
        val lines = listener.lines
        if (lines.isNotEmpty() && (lines !== shown || activeSidecarSubtitleKey != subtitle.url)) {
            val cues = withContext(Dispatchers.Default) { translatedCues(lines, emptyMap()) }
            if (!current()) return
            if (!commitPreparedSidecarSubtitle(subtitle.url, subtitle.url, cues, originalCues = cues)) startPreparedSidecarSubtitle(subtitle.url, cues, cues)
            shown = lines
        }
        val problem = when {
            listener.state == SoundListener.State.TOO_SLOW -> R.string.sound_subtitles_too_slow
            listener.state == SoundListener.State.FAILED -> R.string.sound_subtitles_failed
            !speaksEnglish() -> R.string.sound_subtitles_not_english
            else -> null
        }
        // What was written down so far stays on, so a scene isn't cut off in the middle.
        if (problem != null) return sayWhy(context.getString(problem))
        delay(CHECK_MS)
    }
}

/** What was written down so far as a file, for what reads a subtitle's lines from its address. */
internal fun PlayerRuntimeController.soundSubtitleBody(): String =
    AudioSyncFallback.toSrt(translatedCues(watching.fromSound?.takeIf { it.first == currentStreamUrl }?.second.orEmpty(), emptyMap()))
