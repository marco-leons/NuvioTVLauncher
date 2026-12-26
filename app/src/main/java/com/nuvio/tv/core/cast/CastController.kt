package com.nuvio.tv.core.cast

import android.content.Context
import android.net.wifi.WifiManager
import android.os.PowerManager
import androidx.annotation.StringRes
import com.nuvio.tv.R
import com.nuvio.tv.core.phonelink.TvLink
import com.nuvio.tv.mobile.MobileMode
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What is being cast and where, for the cast button, the bar and the control page. */
data class CastState(
    /** This phone can cast (it has Google Play services, or the TV link). */
    val available: Boolean = false,
    val devices: List<CastDevice> = emptyList(),
    /** The device in use, also while connecting to it. */
    val device: CastDevice? = null,
    val connecting: Boolean = false,
    val request: CastRequest? = null,
    val playback: CastPlayback = CastPlayback(),
    @StringRes val error: Int? = null,
) {
    val casting: Boolean get() = device != null && !connecting && request != null
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface CastEntryPoint {
    fun tvLink(): TvLink
}

/** Sends playback from the phone or tablet to another screen, and brings it back. Used on the main thread. */
object CastController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(CastState())
    val state: StateFlow<CastState> = _state.asStateFlow()

    /** What was taken back, for the app to open here; whoever opens it sets this to null. */
    val takenBack = MutableStateFlow<CastRequest?>(null)

    private val routes = mutableListOf<CastRoute>()
    private var active: CastRoute? = null
    private var loading: Job? = null
    private var searching = false
    private var started = false
    private var savedAtMs = 0L
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    /** Gets casting ready on a phone or tablet; on a TV it does nothing. */
    fun start(context: Context) {
        if (started || !MobileMode.isPhoneDevice(context)) return
        started = true
        val app = context.applicationContext
        wake = app.getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nuvio:cast")
        @Suppress("DEPRECATION")
        wifi = app.getSystemService(WifiManager::class.java)?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "nuvio:cast")
        add(NuvioTvRoute(EntryPointAccessors.fromApplication(app, CastEntryPoint::class.java).tvLink(), scope, ::showOther))
        GoogleCastRoute.create(app, scope, ::add)
    }

    /** The TV went on by itself: the bar and the controls follow, and that is what is taken back. */
    private fun showOther(request: CastRequest) {
        if (active is NuvioTvRoute) _state.update { if (it.request == null) it else it.copy(request = request) }
    }

    internal fun add(route: CastRoute) {
        routes += route
        _state.update { it.copy(available = true) }
        if (searching) route.search(true)
        scope.launch { route.devices.collect { listDevices() } }
        scope.launch { route.connected.collect { device -> onConnected(route, device) } }
        scope.launch { route.playback.collect { if (route === active) onPlayback(it) } }
    }

    private fun listDevices() {
        val all = routes.flatMap { it.devices.value }
        // A Google TV that runs Nuvio is found both ways: Nuvio's own is the one to use.
        val nuvio = all.filter { it.kind == CastDevice.Kind.NUVIO_TV }.mapNotNull { it.host }.toSet()
        _state.update { now ->
            now.copy(devices = all.filter { it.kind == CastDevice.Kind.NUVIO_TV || it.host !in nuvio }.sortedWith(compareBy({ it.kind }, { it.name.lowercase() })))
        }
    }

    /** Looks for devices while the list is open. */
    fun search(on: Boolean) {
        searching = on
        routes.forEach { it.search(on) }
    }

    /** Plays [request] on [device], connecting to it first. */
    fun cast(request: CastRequest, device: CastDevice) {
        val now = _state.value
        if (now.device?.id == device.id && !now.connecting && active?.connected?.value != null) return play(request)
        val route = routes.firstOrNull { r -> r.devices.value.any { it.id == device.id } } ?: return
        if (active !== route) active?.disconnect()
        active = route
        _state.update { it.copy(device = device, connecting = true, request = request, error = null, playback = CastPlayback(CastPlayback.Phase.LOADING, request.positionMs)) }
        route.connect(device)
    }

    /** Plays [request] on the device in use. */
    fun play(request: CastRequest) {
        val route = active ?: return
        saveProgress()
        savedAtMs = 0L
        _state.update { it.copy(request = request, error = null, playback = CastPlayback(CastPlayback.Phase.LOADING, request.positionMs, volume = it.playback.volume)) }
        loading?.cancel()
        loading = scope.launch {
            try {
                route.load(request, request.positionMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail((e as? CastFailure)?.messageRes ?: R.string.cast_error_stream)
            }
        }
    }

    private fun onConnected(route: CastRoute, device: CastDevice?) {
        if (device != null) {
            active = route
            keepAwake(true)
            _state.update { it.copy(device = device, connecting = false) }
            _state.value.request?.let(::play)
        } else if (route === active && !_state.value.connecting) {
            end()
        }
    }

    private fun onPlayback(playback: CastPlayback) {
        val now = _state.value
        if (now.connecting) {
            if (playback.phase == CastPlayback.Phase.FAILED) {
                active = null
                _state.update { it.copy(device = null, connecting = false, request = null, error = R.string.cast_error_connection) }
            }
            return
        }
        val before = now.playback.phase
        _state.update { it.copy(playback = playback) }
        if (playback.phase == before) {
            if (playback.phase == CastPlayback.Phase.PLAYING && kotlin.math.abs(playback.positionMs - savedAtMs) >= SAVE_EVERY_MS) saveProgress()
            return
        }
        when (playback.phase) {
            CastPlayback.Phase.PAUSED -> saveProgress()
            CastPlayback.Phase.FAILED -> fail(R.string.cast_error_stream)
            CastPlayback.Phase.ENDED -> { saveProgress(); playNext() }
            else -> Unit
        }
    }

    private fun playNext() {
        val finished = _state.value.request ?: return
        loading?.cancel()
        loading = scope.launch {
            val next = finished.next?.invoke()
            if (next != null) play(next)
            // Nothing after it: the screen is let go, unless Music keeps its queue there.
            else if (finished.owner == null && _state.value.request === finished) stop()
        }
    }

    private fun saveProgress() {
        val now = _state.value
        val request = now.request ?: return
        if (now.device?.kind == CastDevice.Kind.NUVIO_TV) return // The TV keeps it itself
        if (request.live || now.playback.positionMs <= 0 || now.playback.durationMs <= 0) return
        val ended = now.playback.phase == CastPlayback.Phase.ENDED
        if (ended && savedAtMs == now.playback.durationMs) return // Stopping after the end doesn't save it again
        savedAtMs = if (ended) now.playback.durationMs else now.playback.positionMs
        request.onProgress(savedAtMs, now.playback.durationMs)
    }

    private fun fail(@StringRes message: Int) = _state.update { it.copy(error = message, playback = it.playback.copy(phase = CastPlayback.Phase.FAILED)) }

    fun clearError() = _state.update { it.copy(error = null) }

    fun togglePlay() {
        when (_state.value.playback.phase) {
            CastPlayback.Phase.PLAYING, CastPlayback.Phase.LOADING -> active?.pause()
            CastPlayback.Phase.PAUSED -> active?.play()
            // Again from the start when it had ended, and where it stopped when it failed
            else -> _state.value.let { now -> now.request?.let { play(it.from(if (now.playback.phase == CastPlayback.Phase.ENDED) 0L else now.playback.positionMs)) } }
        }
    }

    fun pause() { active?.pause() }

    fun skip(forward: Boolean) { _state.value.request?.skip?.invoke(forward) ?: active?.skip(forward) }
    fun seekTo(positionMs: Long) { active?.seek(positionMs.coerceAtLeast(0L)) }
    fun setVolume(volume: Float) { active?.setVolume(volume) }

    /** Stops casting; what played stops too. */
    fun stop() {
        saveProgress()
        val route = active
        end()
        route?.disconnect()
    }

    /** Stops casting and opens what played on this phone, where it was. */
    fun takeBack() {
        val now = _state.value
        val request = now.request ?: return
        val tv = active as? NuvioTvRoute
        if (tv == null) {
            stop()
            takenBack.value = request.from(now.playback.positionMs)
            return
        }
        scope.launch {
            val target = tv.take() ?: request.target.at(now.playback.positionMs)
            stop()
            // The phone's own way back only fits what it sent; the TV can be an episode further by now.
            val same = request.reopen != null && (target as? PlayTarget.Video)?.media?.key == (request.target as? PlayTarget.Video)?.media?.key
            takenBack.value = CastRequest(target, request.title, live = request.live, media = request.media, reopen = request.reopen.takeIf { same })
        }
    }

    private fun end() {
        loading?.cancel()
        active = null
        keepAwake(false)
        _state.update { CastState(available = it.available, devices = it.devices, error = it.error) }
    }

    /** The stream passes through this phone, so it stays awake and on the Wi-Fi while casting. */
    private fun keepAwake(on: Boolean) {
        runCatching { wake?.let { if (on && !it.isHeld) it.acquire(WAKE_LIMIT_MS) else if (!on && it.isHeld) it.release() } }
        runCatching { wifi?.let { if (on && !it.isHeld) it.acquire() else if (!on && it.isHeld) it.release() } }
    }

    internal fun forgetForTest() {
        scope.coroutineContext.cancelChildren()
        routes.clear()
        active = null
        _state.value = CastState()
        takenBack.value = null
    }

    private const val SAVE_EVERY_MS = 15_000L
    private const val WAKE_LIMIT_MS = 12 * 60 * 60 * 1000L
}
