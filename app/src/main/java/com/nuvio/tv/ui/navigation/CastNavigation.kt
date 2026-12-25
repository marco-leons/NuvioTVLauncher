package com.nuvio.tv.ui.navigation

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavHostController
import com.nuvio.tv.core.cast.CastRequest
import com.nuvio.tv.core.cast.HandedOverPlace
import com.nuvio.tv.core.cast.PlayTarget
import com.nuvio.tv.launcher.openMenuPage
import com.nuvio.tv.livetv.home.LiveTvLauncherRows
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
            openPartyMedia(target.media)
        }
        is PlayTarget.NuTube -> {
            if (target.positionMs > 0) NuTubeCast.save(context, target, target.positionMs, target.durationMs)
            NuTubeLinks.pending.value = NuTubeLinks.Link.Video(target.videoId)
            openMenuPage(Screen.YouTube.route)
        }
        is PlayTarget.Live -> LiveTvLauncherRows.open(context, this, "nuvio://livetv/channel/${Uri.encode(target.key)}")
        is PlayTarget.SportsEvent -> LiveTvLauncherRows.open(context, this, "nuvio://livetv/game/${Uri.encode(target.id)}")
        is PlayTarget.Music -> {
            MusicCast.takeBack(InAppMusic.open(context).musicPlayer, target)
            openMenuPage(Screen.Music.route)
            MusicLaunch.openNowPlaying()
        }
    }
}
