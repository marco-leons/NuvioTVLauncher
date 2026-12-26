package com.nuvio.tv.core.cast

import com.nuvio.tv.R
import com.nuvio.tv.core.phonelink.LinkedTv
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.TvLink
import com.nuvio.tv.core.phonelink.TvLinkState
import java.io.Closeable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A TV that runs Nuvio, over the paired phone's connection: the TV plays it itself, with its own player and sources. */
internal class NuvioTvRoute(
    private val link: TvLink,
    private val scope: CoroutineScope,
    /** The TV went on to something else: the next episode or song, or another channel. */
    private val onOther: (CastRequest) -> Unit,
) : CastRoute {
    override val devices: StateFlow<List<CastDevice>> = link.tvs.map { all -> all.map { it.toDevice() } }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    private val _connected = MutableStateFlow<CastDevice?>(null)
    override val connected: StateFlow<CastDevice?> = _connected.asStateFlow()
    private val _playback = MutableStateFlow(CastPlayback())
    override val playback: StateFlow<CastPlayback> = _playback.asStateFlow()

    private var searching: AutoCloseable? = null
    private var held: Closeable? = null
    private var following: Job? = null

    private fun LinkedTv.toDevice() = CastDevice(id, name, CastDevice.Kind.NUVIO_TV, host, paired)

    override fun search(on: Boolean) {
        searching?.close()
        searching = if (on) link.search() else null
    }

    override fun connect(device: CastDevice) {
        letGo()
        link.select(device.id)
        held = link.hold("cast")
        _playback.value = CastPlayback(CastPlayback.Phase.LOADING)
        following = scope.launch {
            val reached = withTimeoutOrNull(REACH_MS) {
                link.state.first { (it is TvLinkState.Connected && it.tv.id == device.id) || it is TvLinkState.NotPaired }
            } as? TvLinkState.Connected
            if (reached == null || "play" !in reached.features) {
                letGo()
                _playback.value = CastPlayback(CastPlayback.Phase.FAILED)
                return@launch
            }
            _connected.value = device
            link.messages("play").collect { message ->
                when (message.type) {
                    "play.state" -> PlayMessages.playback(message.body).let {
                        if (it.phase == CastPlayback.Phase.IDLE) over() else _playback.value = it
                    }
                    "play.now" -> PlayMessages.request(message.body)?.let(onOther)
                }
            }
        }
    }

    override suspend fun load(request: CastRequest, positionMs: Long) {
        _playback.update { it.copy(phase = CastPlayback.Phase.LOADING, positionMs = positionMs, durationMs = 0L) }
        try {
            link.request("play.start", PlayMessages.start(request.target.at(positionMs)), START_MS)
        } catch (e: PhoneLinkException) {
            throw CastFailure(messageFor(e.code))
        }
    }

    override fun play() { link.send("play.resume") }
    override fun pause() { link.send("play.pause") }
    override fun skip(forward: Boolean) { link.send("play.skip", buildJsonObject { put("forward", forward) }) }
    override fun setVolume(volume: Float) {
        link.send("play.volume", buildJsonObject { put("volume", volume) })
        _playback.update { it.copy(volume = volume) }
    }

    override fun seek(positionMs: Long) {
        link.send("play.seek", buildJsonObject { put("position", positionMs) })
        _playback.update { it.copy(positionMs = positionMs) }
    }

    /** What the TV has on now, with its exact place, once it has stopped there; null when it doesn't answer. */
    suspend fun take(): PlayTarget? = try {
        PlayMessages.target(link.request("play.take", timeoutMs = START_MS))
    } catch (_: PhoneLinkException) {
        null
    }

    override fun disconnect() {
        link.send("play.stop")
        over()
    }

    private fun over() {
        letGo()
        _playback.value = CastPlayback()
        _connected.value = null
    }

    /** The connection stays a moment longer by itself, so what was just sent still goes out. */
    private fun letGo() {
        held?.close()
        held = null
        following?.cancel()
        following = null
    }

    companion object {
        private const val REACH_MS = 8_000L
        private const val START_MS = 14_000L

        fun messageFor(code: String): Int = when (code) {
            PlayOnTvFeature.NOT_READY -> R.string.cast_error_tv_profile
            PlayOnTvFeature.NO_CHANNEL -> R.string.cast_error_tv_channel
            PhoneLinkException.NOT_ON_SCREEN -> R.string.cast_error_tv_screen
            else -> R.string.cast_error_connection
        }
    }
}
