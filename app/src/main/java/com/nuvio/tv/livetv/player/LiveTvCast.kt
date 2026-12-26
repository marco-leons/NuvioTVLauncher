package com.nuvio.tv.livetv.player

import com.nuvio.tv.R
import com.nuvio.tv.core.cast.CastFailure
import com.nuvio.tv.core.cast.CastPlayback
import com.nuvio.tv.core.cast.CastProbe
import com.nuvio.tv.core.cast.CastRequest
import com.nuvio.tv.core.cast.PlayTarget
import com.nuvio.tv.core.cast.TvPlaybackSource
import com.nuvio.tv.livetv.data.AddonChannels

/** The channel (or catch-up show, or recording) that plays, for casting it. [show] is what is on. Null when nothing plays. */
internal fun LiveTvPlaybackController.castRequest(show: String?): CastRequest? {
    val channel = playingChannel ?: return null
    val catchup = state.value.catchupTitle
    val recorded = catchup != null || savedRecordingId != null || savedRecordingPlaylist != null
    // The link in use may be this phone's own pause buffer, so a live channel is cast from the provider's.
    val url = (if (recorded) playingUrl else liveUrlFor(channel).takeIf { it.startsWith("http") && !CastProbe.isOnThisPhone(it) }) ?: channel.url
    val refusal = when {
        channel.drm != null -> R.string.cast_error_protected
        channel.stalkerRef != null || AddonChannels.isRef(url) -> R.string.cast_error_phone_only
        else -> null
    }
    return CastRequest(
        target = PlayTarget.Live(channel.key, channel.name, url.takeIf { refusal == null && it.startsWith("http") }, channel.headers, channel.logo),
        title = catchup ?: channel.name,
        subtitle = if (recorded) channel.name.takeIf { it != catchup } else show,
        art = channel.logo,
        live = !recorded,
        media = {
            if (refusal != null) throw CastFailure(refusal)
            CastProbe.media(url, channel.headers, live = !recorded)
        },
    )
}

/** Live TV on this TV, for the phone that sent it. */
internal class LiveTvSource(private val player: LiveTvPlaybackController) : TvPlaybackSource {
    override fun request(): CastRequest? = player.castRequest(show = null)

    override fun playback(): CastPlayback = player.state.value.let {
        CastPlayback(if (it.isBuffering) CastPlayback.Phase.LOADING else if (it.isPlaying) CastPlayback.Phase.PLAYING else CastPlayback.Phase.PAUSED)
    }

    override fun setPlaying(on: Boolean) { if (player.state.value.isPlaying != on) player.togglePause() }
    override fun seekTo(positionMs: Long) = Unit
    override fun stop() = player.stop()
}
