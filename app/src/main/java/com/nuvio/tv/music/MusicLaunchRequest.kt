package com.nuvio.tv.music

/**
 * Lets another screen (the Home Music pill, the side menu's Radio entry) ask the Music page to open
 * straight onto Now Playing or the Radio tab.
 * The Music page reads it once when it starts. Fork file; MusicScreen makes the one call.
 */
object MusicLaunchRequest {
    /** Now Playing was asked for. Watched, so it also works while Music is open (the gear panel over Music). */
    val nowPlaying = kotlinx.coroutines.flow.MutableStateFlow(false)

    fun requestNowPlaying() {
        nowPlaying.value = true
    }

    /** The side menu's Radio entry (or See all on a Home radio row) asked for the Radio tab. Watched, so it also works while Music is open. */
    val radio = kotlinx.coroutines.flow.MutableStateFlow(false)

    fun requestRadio() {
        radio.value = true
    }

    /** True once if Now Playing was asked for, then it is cleared. */
    fun consumeNowPlaying(): Boolean {
        val asked = nowPlaying.value
        nowPlaying.value = false
        return asked
    }
}
