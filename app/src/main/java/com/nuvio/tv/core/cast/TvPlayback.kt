package com.nuvio.tv.core.cast

import androidx.annotation.MainThread
import kotlinx.coroutines.flow.MutableStateFlow

/** Something that plays on this TV, for a phone that follows it and has its buttons. Used on the main thread. */
@MainThread
interface TvPlaybackSource {
    /** What plays, as another device can open it; null when nothing does. */
    fun request(): CastRequest?
    fun playback(): CastPlayback
    fun setPlaying(on: Boolean)
    fun seekTo(positionMs: Long)
    fun skip(forward: Boolean) = Unit

    /** Stops it, before its page is closed. */
    fun stop()
}

/** Where a phone's request to play something meets the pages of this TV. */
object TvPlayback {
    /** The video player that is open (movies, series, nuTube, recordings). Live TV and Music are always there to ask. */
    @Volatile var player: TvPlaybackSource? = null

    /** Something to open, taken by the app's pages; it stays untaken while a profile still has to be picked. */
    val toOpen = MutableStateFlow<PlayTarget?>(null)

    /** The page of what was stopped has to go too. */
    val toClose = MutableStateFlow(false)

    fun left(source: TvPlaybackSource) { if (player === source) player = null }
}
