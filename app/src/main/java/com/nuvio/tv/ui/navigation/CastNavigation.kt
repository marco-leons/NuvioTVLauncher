package com.nuvio.tv.ui.navigation

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavHostController
import com.nuvio.tv.core.cast.CastRequest
import com.nuvio.tv.core.cast.HandedOverPlace
import com.nuvio.tv.core.cast.PlayTarget
import com.nuvio.tv.core.cast.TvPlayback
import com.nuvio.tv.core.party.PartyMedia
import com.nuvio.tv.core.party.PartyStream
import com.nuvio.tv.launcher.openMenuPage
import com.nuvio.tv.livetv.home.LiveTvLauncherRows
import com.nuvio.tv.livetv.ui.LiveTvFullscreen
import com.nuvio.tv.music.InAppMusic
import com.nuvio.tv.music.MusicCast
import com.nuvio.tv.music.MusicLaunch
import com.nuvio.tv.youtube.NuTubeCast
import com.nuvio.tv.youtube.NuTubeLinks

/** Opens what was cast on this phone again, where it got to. */
internal suspend fun NavHostController.openCastHere(context: Context, request: CastRequest) {
    val target = request.target
    if (request.reopen != null && target is PlayTarget.Video) {
        HandedOverPlace.leave(target.media.key, target.positionMs)
        navigate(request.reopen)
    } else {
        openPlayTarget(context, target)
    }
}

/** Opens [target], which may come from another device, at its place. */
@OptIn(UnstableApi::class)
internal suspend fun NavHostController.openPlayTarget(context: Context, target: PlayTarget) {
    when (target) {
        is PlayTarget.Video -> {
            HandedOverPlace.leave(target.media.key, target.positionMs)
            if (target.stream == null) openPartyMedia(target.media) else {
                if (currentDestination?.route?.startsWith("player/") == true) popBackStack()
                navigate(playerRoute(target.media, target.stream))
            }
        }
        is PlayTarget.NuTube -> {
            if (target.positionMs > 0) NuTubeCast.save(context, target, target.positionMs, target.durationMs)
            NuTubeLinks.pending.value = NuTubeLinks.Link.Video(target.videoId)
            openMenuPage(Screen.YouTube.route)
        }
        is PlayTarget.Live -> LiveTvLauncherRows.open(context, this, "nuvio://livetv/channel/${Uri.encode(target.key)}", name = target.name)
        is PlayTarget.SportsEvent -> LiveTvLauncherRows.open(context, this, "nuvio://livetv/game/${Uri.encode(target.id)}")
        is PlayTarget.Music -> {
            MusicCast.takeBack(InAppMusic.open(context).musicPlayer, target)
            openMenuPage(Screen.Music.route)
            MusicLaunch.openNowPlaying()
        }
    }
}

/** The player with the very stream the other device had. */
private fun playerRoute(media: PartyMedia, stream: PartyStream): String = Screen.Player.createRoute(
    streamUrl = stream.url,
    title = media.title,
    streamName = stream.name,
    headers = stream.headers,
    contentId = media.metaId,
    contentType = media.metaType,
    contentName = media.title,
    poster = media.poster,
    backdrop = media.background,
    logo = media.logo,
    videoId = media.videoId,
    season = media.season,
    episode = media.episode,
    episodeTitle = media.episodeTitle,
    bingeGroup = stream.bingeGroup,
    filename = stream.filename,
    videoSize = stream.videoSize,
    addonName = stream.addonName,
    addonLogo = stream.addonLogo,
    streamDescription = stream.description,
    streamType = stream.streamType,
    clearKeys = stream.clearKeys
)

/** On a TV: opens what a phone sends, and closes its page when the phone stops it. */
@Composable
internal fun TvPlaybackEffects(nav: NavHostController) {
    val context = LocalContext.current
    LaunchedEffect(nav) {
        TvPlayback.toOpen.collect { target ->
            if (target != null && TvPlayback.toOpen.compareAndSet(target, null)) {
                TvPlayback.toClose.value = false
                nav.openPlayTarget(context, target)
            }
        }
    }
    LaunchedEffect(nav) {
        TvPlayback.toClose.collect { close ->
            if (!close) return@collect
            TvPlayback.toClose.value = false
            if (nav.currentDestination?.route?.startsWith("player/") == true) nav.popBackStack()
            else if (LiveTvFullscreen.active.value) nav.openMenuPage(Screen.Home.route)
        }
    }
}
