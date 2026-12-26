package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.R
import com.nuvio.tv.core.cast.CastFailure
import com.nuvio.tv.core.cast.CastPlayback
import com.nuvio.tv.core.cast.CastProbe
import com.nuvio.tv.core.cast.CastRequest
import com.nuvio.tv.core.cast.CastSubtitle
import com.nuvio.tv.core.cast.CastSubtitles
import com.nuvio.tv.core.cast.PlayTarget
import com.nuvio.tv.core.cast.TvPlaybackSource
import com.nuvio.tv.core.player.isStalkerPlaybackAddress
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.livetv.record.RecordingResume
import com.nuvio.tv.mobile.CastPick
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.youtube.NuTubeBackground
import com.nuvio.tv.youtube.NuTubeCast
import com.nuvio.tv.youtube.YouTubeProgress
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Outlives the player: while a video is cast, its page here is closed and its place is still kept. */
private val progressScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** What plays now, for casting it from where it is. Nothing in it holds on to the player, which closes next. */
internal fun PlayerRuntimeController.castRequest(): CastRequest {
    val position = currentPlaybackPositionMs() ?: 0L
    val live = playbackTimeline.value.isLive || youtubeLive
    val url = currentStreamUrl
    val headers = currentHeaders
    val filename = currentFilename
    val mimeType = currentStreamMimeType
    val nuTubeId = contentId?.takeIf(YouTubeProgress::isYouTubeId)?.removePrefix(YouTubeProgress.ID_PREFIX)
    val name = contentName?.takeIf { it.isNotBlank() } ?: title
    if (nuTubeId != null) {
        return NuTubeCast.request(context, PlayTarget.NuTube(nuTubeId, name, poster, position, currentPlaybackDurationMs()), live) {
            CastProbe.media(url, headers, mimeType = mimeType, live = live, ownServer = true)
        }
    }
    val inApp = isTorrentStream || isStalkerPlaybackAddress(url) || mediaSourceFactory.stalkerMediaPolicy != null
    val protectedStream = currentClearKeys != null
    val subtitle = _uiState.value.selectedAddonSubtitle?.takeIf { CastSubtitles.canShow(it.url) }?.let {
        CastSubtitle(it.url, it.headers.orEmpty(), it.lang, it.getDisplayLanguage(), _uiState.value.subtitleDelayMs.toLong())
    }
    return CastRequest(
        target = PlayTarget.Video(currentPartyMedia(), currentPartyStream(), position),
        title = name,
        subtitle = currentEpisodeTitle ?: _uiState.value.currentStreamName.takeIf { currentSeason == null },
        art = poster ?: backdrop,
        live = live,
        positionMs = position,
        media = {
            if (inApp) throw CastFailure(R.string.cast_error_phone_only)
            if (protectedStream) throw CastFailure(R.string.cast_error_protected)
            CastProbe.media(url, headers, filename, mimeType, live, subtitle)
        },
        onProgress = castProgressSaver(),
        reopen = reopenRoute(),
    )
}

/** Keeps the place of what plays now, as the player does, but after the player has gone. */
private fun PlayerRuntimeController.castProgressSaver(): (Long, Long) -> Unit {
    val app = context.applicationContext
    val id = contentId?.takeIf { it.isNotEmpty() } ?: return { _, _ -> }
    val type = contentType?.takeIf { it.isNotEmpty() } ?: return { _, _ -> }
    if (RecordingResume.isRecording(type)) return { position, duration -> RecordingResume.save(app, id, position, duration) }
    if (type.equals("cloud", ignoreCase = true) || isPlayingDiscExtra()) return { _, _ -> }
    val repository = watchProgressRepository
    val profile = profileId
    val now: WatchProgress = currentWatchProgress(id, type, 0L, 0L, 0L)
    var finished = false
    return { position, duration ->
        progressScope.launch {
            try {
                val progress = now.copy(
                    contentId = repository.normalizeParentContentId(parentContentId = id, videoId = now.videoId, profileId = profile),
                    position = position, duration = duration, lastWatched = System.currentTimeMillis()
                )
                if (!progress.isCompleted()) {
                    if (!finished) repository.saveProgress(progress, profileId = profile)
                } else if (!finished) {
                    finished = true
                    repository.markAsCompleted(progress, profileId = profile)
                }
            } catch (e: IOException) {
                android.util.Log.w(PlayerRuntimeController.TAG, "Watch progress of a cast could not be saved", e)
            }
        }
    }
}

/** The way back to this page, with the stream that plays now. */
private fun PlayerRuntimeController.reopenRoute(): String = Screen.Player.createRoute(
    streamUrl = currentStreamUrl,
    title = title,
    streamName = _uiState.value.currentStreamName ?: streamName,
    year = year,
    headers = currentHeaders,
    contentId = contentId,
    contentType = contentType,
    contentName = contentName,
    poster = poster,
    backdrop = backdrop,
    logo = logo,
    videoId = currentVideoId,
    season = currentSeason,
    episode = currentEpisode,
    episodeTitle = currentEpisodeTitle,
    bingeGroup = currentStreamBingeGroup,
    filename = currentFilename,
    videoHash = currentVideoHash,
    videoSize = currentVideoSize,
    addonName = currentAddonName,
    addonLogo = currentAddonLogo,
    streamDescription = currentStreamDescription,
    infoHash = currentInfoHash,
    fileIdx = currentFileIdx,
    contentLanguage = contentLanguage,
    cloudSessionToken = cloudSessionToken,
    profileId = profileId,
    clearKeys = currentClearKeys
)

/** The player's Cast button on a phone: sends what plays, then closes the player with [exit]. */
internal fun PlayerViewModel.castPick(exit: () -> Unit) = CastPick(
    request = ::castRequest,
    leave = {
        if (isYouTubePlayback()) NuTubeBackground.carryOnAs(NuTubeBackground.CarryOn.OTHER_SCREEN)
        exit()
    }
)

/** The player on this TV, for the phone that sent what it plays. */
internal class PlayerTvSource(private val player: PlayerViewModel) : TvPlaybackSource {
    override fun request(): CastRequest = player.castRequest()

    /** Never "ended": what comes after it is up to the TV, and the phone just follows. */
    override fun playback(): CastPlayback {
        val now = player.uiState.value
        val phase = if (now.isBuffering) CastPlayback.Phase.LOADING else if (now.isPlaying) CastPlayback.Phase.PLAYING else CastPlayback.Phase.PAUSED
        return player.playbackTimeline.value.let { CastPlayback(phase, it.currentPosition, it.duration) }
    }

    override fun setPlaying(on: Boolean) { if (player.uiState.value.isPlaying != on) player.onEvent(PlayerEvent.OnPlayPause) }
    override fun seekTo(positionMs: Long) = player.onEvent(PlayerEvent.OnSeekTo(positionMs))
    override fun stop() {
        if (player.isYouTubePlayback()) NuTubeBackground.carryOnAs(NuTubeBackground.CarryOn.OTHER_SCREEN)
        player.stopAndRelease()
    }
}
