package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.R
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.launcher.ExperimentalSwitch
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val SUBTITLES_ON_SKIP_BACK = ExperimentalSwitch("subtitles_on_skip_back", R.string.subtitles_on_skip_back, R.string.subtitles_on_skip_back_sub)

/** Further back than this is looking for another scene, not for a line that was missed. */
internal const val SKIP_BACK_REACH_MS = 60_000L
private const val SKIP_BACK_CHECK_MS = 250L

/**
 * Where subtitles shown for a skip back go away again: the place the first skip left from, which later skips in the part
 * still being caught up with ([until]) keep. Null when a move from [from] to [to] shows none, or ends them.
 */
internal fun skipBackSubtitlesUntil(until: Long?, from: Long, to: Long): Long? =
    (until ?: from).takeIf { to < it && it - to <= SKIP_BACK_REACH_MS && (until != null || to < from) }

/** The subtitle a skip back turned on, while it shows. */
internal class SkipBackSubtitles(val until: Long, val stream: String?, val internal: TrackInfo?, val addon: Subtitle?, val job: Job)

/** Call before moving to [target]: with subtitles off, a short skip back shows them for the part that was missed. */
internal fun PlayerRuntimeController.showSubtitlesForSkipBack(target: Long) {
    val from = currentPlaybackPositionMs() ?: return
    val showing = watching.skipBack?.takeIf { skipBackSubtitlesShowing(it) }
    val until = skipBackSubtitlesUntil(showing?.until, from, target)
    showing?.job?.cancel()
    watching.skipBack = null
    if (until == null) {
        if (showing != null) disableSubtitles()
        return
    }
    val state = _uiState.value
    val off = state.selectedAddonSubtitle == null && state.selectedSubtitleTrackIndex < 0
    // A subtitle the media server has to draw into the picture would restart the stream.
    if (showing == null && (!off || !SUBTITLES_ON_SKIP_BACK.on(context).value || hasBurnedInServerSubtitle || state.serverSubtitleTracks.isNotEmpty())) return
    val (internal, addon) = when {
        showing != null -> showing.internal to showing.addon
        else -> subtitleForSkipBack() ?: return
    }
    if (off) {
        if (internal != null) selectSubtitleTrack(internal.index) else if (addon != null) selectAddonSubtitle(addon)
    }
    val job = scope.launch {
        delay(SKIP_BACK_CHECK_MS * 4) // The player reports the old place until the skip is done
        while (true) {
            val now = watching.skipBack ?: return@launch
            if (!skipBackSubtitlesShowing(now)) break
            if ((currentPlaybackPositionMs() ?: 0L) >= now.until) {
                disableSubtitles()
                break
            }
            delay(SKIP_BACK_CHECK_MS)
        }
        watching.skipBack = null
    }
    watching.skipBack = SkipBackSubtitles(until, currentStreamUrl, internal, addon, job)
}

/** False once the viewer picked another subtitle, turned them off, or another stream plays. */
private fun PlayerRuntimeController.skipBackSubtitlesShowing(shown: SkipBackSubtitles): Boolean {
    val state = _uiState.value
    if (shown.stream != currentStreamUrl) return false
    // A selection the player hasn't reported yet reads as none.
    return if (shown.addon != null) state.selectedAddonSubtitle.let { it == null || it.url == shown.addon.url }
    else state.selectedAddonSubtitle == null && (state.selectedSubtitleTrackIndex < 0 || state.selectedSubtitleTrackIndex == shown.internal?.index)
}

/** The preferred languages first, then the one being spoken, then the app's. */
private fun PlayerRuntimeController.subtitleForSkipBack(): Pair<TrackInfo?, Subtitle?>? {
    val state = _uiState.value
    val audio = selectedAudioTrackForSubtitleMatching(state)
    val targets = (subtitleLanguageTargets() + listOfNotNull(audio?.let(::selectedAudioLanguageTarget), Locale.getDefault().language))
        .filterNot { it.isBlank() || it == "none" }.distinct()
    for (target in targets) {
        val index = findBestInternalSubtitleTrackIndex(state.subtitleTracks, listOf(target), normalOnly = true, selectedAudioTrack = audio)
        state.subtitleTracks.getOrNull(index)?.let { return it to null }
        state.addonSubtitles.firstOrNull { !it.isTranslated && !addonSubtitleIsForced(it) && PlayerSubtitleUtils.matchesLanguageCode(it.lang, target) }
            ?.let { return null to it }
    }
    return null
}
