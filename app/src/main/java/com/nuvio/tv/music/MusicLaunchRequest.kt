package com.nuvio.tv.music

/**
 * Lets another screen (the Home Music pill, the side menu's Radio entry) ask the Music page to open
 * straight onto Now Playing or the Radio tab.
 * The Music page reads it once when it starts. Fork file; MusicScreen makes the one call.
 */
object MusicLaunchRequest {
    @Volatile
    private var openNowPlaying = false

    fun requestNowPlaying() {
        openNowPlaying = true
    }

    /** The side menu's Radio entry (or the Radio Now Playing card) asked for the Radio tab. Watched, so it also works while Music is open. */
    val radio = kotlinx.coroutines.flow.MutableStateFlow(false)

    fun requestRadio() {
        radio.value = true
    }

    /** True once if Now Playing was asked for, then it is cleared. */
    fun consumeNowPlaying(): Boolean {
        val asked = openNowPlaying
        openNowPlaying = false
        return asked
    }
}
