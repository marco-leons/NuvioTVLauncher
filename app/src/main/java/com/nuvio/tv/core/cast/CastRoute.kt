package com.nuvio.tv.core.cast

import kotlinx.coroutines.flow.StateFlow

/** A screen playback can be sent to. [host] is its address on the network, when known. */
data class CastDevice(val id: String, val name: String, val kind: Kind, val host: String? = null, /** False for a TV with Nuvio that this phone has to pair with first. */ val paired: Boolean = true) {
    enum class Kind { NUVIO_TV, GOOGLE_CAST }
}

/** What the device says it is doing. */
data class CastPlayback(
    val phase: Phase = Phase.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** From 0 to 1; null when the device doesn't let its volume be set. */
    val volume: Float? = null,
) {
    enum class Phase { IDLE, LOADING, PLAYING, PAUSED, ENDED, FAILED }
}

/** One way of casting: it finds devices, connects to one and plays on it. Called on the main thread. */
interface CastRoute {
    val devices: StateFlow<List<CastDevice>>

    /** The device playback goes to, once connected; null when there is none any more. */
    val connected: StateFlow<CastDevice?>
    val playback: StateFlow<CastPlayback>

    /** Looks for devices while [on]; that costs battery, so only while the list is on screen. */
    fun search(on: Boolean)
    fun connect(device: CastDevice)

    /** Plays [request] from [positionMs]; a [CastFailure] says why it can't. */
    suspend fun load(request: CastRequest, positionMs: Long)
    fun play()
    fun pause()
    fun seek(positionMs: Long)
    fun setVolume(volume: Float)

    /** The next or previous song, on a device that keeps the queue itself. */
    fun skip(forward: Boolean) = Unit

    /** Stops what plays and lets go of the device. */
    fun disconnect()
}

/** Something to cast: what the player, Live TV, Music or nuTube has on. */
class CastRequest(
    /** For a TV running Nuvio, and for taking playback back to the phone. */
    val target: PlayTarget,
    val title: String,
    val subtitle: String? = null,
    val art: String? = null,
    val live: Boolean = false,
    val positionMs: Long = 0L,
    /** The stream for a Google Cast device; a [CastFailure] says why there is none. */
    val media: suspend () -> CastMedia,
    /** Told now and then how far playback is, and at its end, to keep the resume point. */
    val onProgress: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    /** What comes after this one, asked at its end. */
    val next: (suspend () -> CastRequest?)? = null,
    /** The page this phone had it open on, to open again when it is taken back; null when [target] says enough. */
    val reopen: String? = null,
    /** Whoever keeps its own controls in step with this one (Music), to know its requests by. */
    val owner: Any? = null,
    /** The next or previous song, when the queue is kept on this phone. */
    val skip: ((forward: Boolean) -> Unit)? = null,
) {
    /** The same thing, starting at [positionMs]. */
    fun from(positionMs: Long) = CastRequest(target.at(positionMs), title, subtitle, art, live, positionMs, media, onProgress, next, reopen, owner, skip)
}
