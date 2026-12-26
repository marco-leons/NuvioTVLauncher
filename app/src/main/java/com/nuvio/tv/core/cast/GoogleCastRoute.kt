package com.nuvio.tv.core.cast

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.MediaTrack
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.android.gms.common.images.WebImage
import com.nuvio.tv.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Google Cast, through Google's own Cast library and the player every Cast device comes with. */
internal class GoogleCastRoute(private val context: Context, private val scope: CoroutineScope, cast: CastContext) : CastRoute {
    private val router = MediaRouter.getInstance(context)
    private val selector = MediaRouteSelector.Builder()
        .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
        .build()
    private val sessions = cast.sessionManager

    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    override val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()
    private val _connected = MutableStateFlow<CastDevice?>(null)
    override val connected: StateFlow<CastDevice?> = _connected.asStateFlow()
    private val _playback = MutableStateFlow(CastPlayback())
    override val playback: StateFlow<CastPlayback> = _playback.asStateFlow()

    private var session: CastSession? = null
    private var client: RemoteMediaClient? = null
    private var relay: CastRelay? = null
    private var ticker: Job? = null

    private val routerCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = listDevices()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = listDevices()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = listDevices()
    }

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) = Unit
        override fun onSessionStarted(session: CastSession, id: String) = attach(session)
        override fun onSessionStartFailed(session: CastSession, error: Int) { Log.w(TAG, "session refused: $error"); detach(failed = true) }
        override fun onSessionEnding(session: CastSession) = Unit
        override fun onSessionEnded(session: CastSession, error: Int) = detach(failed = false)
        override fun onSessionResuming(session: CastSession, id: String) = Unit
        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = attach(session)
        override fun onSessionResumeFailed(session: CastSession, error: Int) = detach(failed = false)
        override fun onSessionSuspended(session: CastSession, reason: Int) = Unit // The library reconnects by itself.
    }

    private val clientCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() = readStatus()
    }

    init {
        sessions.addSessionManagerListener(sessionListener, CastSession::class.java)
    }

    override fun search(on: Boolean) {
        router.removeCallback(routerCallback)
        if (on) router.addCallback(selector, routerCallback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        listDevices()
    }

    private fun routes() = router.routes.filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) }

    private fun MediaRouter.RouteInfo.toDevice() = CastDevice(
        id = id, name = name, kind = CastDevice.Kind.GOOGLE_CAST,
        host = com.google.android.gms.cast.CastDevice.getFromBundle(extras)?.inetAddress?.hostAddress,
    )

    private fun listDevices() {
        _devices.value = routes().map { it.toDevice() }
    }

    override fun connect(device: CastDevice) {
        val route = routes().firstOrNull { it.id == device.id }
        _playback.value = CastPlayback(if (route == null) CastPlayback.Phase.FAILED else CastPlayback.Phase.LOADING) // Also so that failing twice is told twice
        if (route != null) router.selectRoute(route)
    }

    private fun attach(started: CastSession) {
        client?.unregisterCallback(clientCallback)
        session = started
        client = started.remoteMediaClient?.also { it.registerCallback(clientCallback) }
        val name = started.castDevice?.friendlyName.orEmpty()
        _playback.value = CastPlayback(volume = started.volume.toFloat())
        _connected.value = CastDevice(router.selectedRoute.id, name, CastDevice.Kind.GOOGLE_CAST, started.castDevice?.inetAddress?.hostAddress)
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                delay(TICK_MS)
                readStatus()
            }
        }
    }

    private fun detach(failed: Boolean) {
        ticker?.cancel()
        client?.unregisterCallback(clientCallback)
        client = null
        session = null
        dropRelay()
        _playback.value = CastPlayback(phase = if (failed) CastPlayback.Phase.FAILED else CastPlayback.Phase.IDLE)
        _connected.value = null
    }

    private fun dropRelay() {
        val old = relay ?: return
        relay = null
        scope.launch(Dispatchers.IO) { old.stop() }
    }

    override suspend fun load(request: CastRequest, positionMs: Long) {
        _playback.update { it.copy(phase = CastPlayback.Phase.LOADING, positionMs = positionMs, durationMs = 0L) }
        val media = request.media()
        val started = withContext(Dispatchers.IO) { CastRelay.start(context, media) } ?: throw CastFailure(R.string.cast_error_network)
        dropRelay()
        val client = client
        if (client == null) {
            withContext(Dispatchers.IO) { started.stop() }
            throw CastFailure(R.string.cast_error_connection)
        }
        relay = started
        val type = if (media.mimeType.startsWith("audio/") || request.target is PlayTarget.Music) MediaMetadata.MEDIA_TYPE_MUSIC_TRACK else MediaMetadata.MEDIA_TYPE_MOVIE
        val about = MediaMetadata(type).apply {
            putString(MediaMetadata.KEY_TITLE, request.title)
            request.subtitle?.let { putString(if (type == MediaMetadata.MEDIA_TYPE_MUSIC_TRACK) MediaMetadata.KEY_ARTIST else MediaMetadata.KEY_SUBTITLE, it) }
            request.art?.takeIf { it.startsWith("http") }?.let { addImage(WebImage(Uri.parse(it))) }
        }
        val info = MediaInfo.Builder(started.address)
            .setContentUrl(started.address)
            .setContentType(if (media.rawTs) CastTypes.HLS else media.mimeType)
            .setStreamType(if (media.live) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
            .setMetadata(about)
            .apply { started.subtitleAddress?.let { setMediaTracks(listOf(subtitleTrack(it, media.subtitle))) } }
            .build()
        client.load(
            MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true)
                .apply {
                    if (!media.live && positionMs > 0) setCurrentTime(positionMs)
                    if (media.subtitle != null) setActiveTrackIds(longArrayOf(SUBTITLE_TRACK))
                }
                .build()
        ).setResultCallback { result ->
            if (relay === started && !result.status.isSuccess && result.status.statusCode != REPLACED) {
                Log.w(TAG, "the device refused the stream: ${result.status.statusCode}")
                _playback.update { it.copy(phase = CastPlayback.Phase.FAILED) }
            }
        }
    }

    private fun subtitleTrack(address: String, subtitle: CastSubtitle?) = MediaTrack.Builder(SUBTITLE_TRACK, MediaTrack.TYPE_TEXT)
        .setContentId(address).setContentType(CastSubtitles.TYPE).setSubtype(MediaTrack.SUBTYPE_SUBTITLES)
        .setLanguage(subtitle?.language ?: "und").setName(subtitle?.name)
        .build()

    private fun readStatus() {
        val client = client ?: return
        val volume = runCatching { session?.volume?.toFloat() }.getOrNull()
        val status = client.mediaStatus
        // An answer about what played before this one would end the new one at once.
        val ours = relay != null && status?.mediaInfo?.contentId == relay?.address
        if (status == null || !ours) {
            _playback.update { it.copy(volume = volume) }
            return
        }
        val phase = when (status.playerState) {
            MediaStatus.PLAYER_STATE_PLAYING -> CastPlayback.Phase.PLAYING
            MediaStatus.PLAYER_STATE_PAUSED -> CastPlayback.Phase.PAUSED
            MediaStatus.PLAYER_STATE_BUFFERING, MediaStatus.PLAYER_STATE_LOADING -> CastPlayback.Phase.LOADING
            MediaStatus.PLAYER_STATE_IDLE -> when (status.idleReason) {
                MediaStatus.IDLE_REASON_FINISHED -> CastPlayback.Phase.ENDED
                MediaStatus.IDLE_REASON_ERROR -> CastPlayback.Phase.FAILED
                MediaStatus.IDLE_REASON_CANCELED -> CastPlayback.Phase.IDLE
                else -> _playback.value.phase
            }
            else -> _playback.value.phase
        }
        val idle = status.playerState == MediaStatus.PLAYER_STATE_IDLE
        _playback.update {
            it.copy(
                phase = phase, volume = volume,
                positionMs = if (idle) it.positionMs else client.approximateStreamPosition,
                durationMs = client.streamDuration.takeIf { ms -> ms > 0 } ?: it.durationMs,
            )
        }
    }

    override fun play() { client?.play() }
    override fun pause() { client?.pause() }

    override fun seek(positionMs: Long) {
        client?.seek(MediaSeekOptions.Builder().setPosition(positionMs).build())
        _playback.update { it.copy(positionMs = positionMs) }
    }

    override fun setVolume(volume: Float) {
        val to = volume.coerceIn(0f, 1f)
        runCatching { session?.volume = to.toDouble() }.onFailure { Log.w(TAG, "volume not set") }
        _playback.update { it.copy(volume = to) }
    }

    override fun disconnect() = sessions.endCurrentSession(true)

    companion object {
        private const val TAG = "GoogleCast"
        private const val SUBTITLE_TRACK = 1L
        private const val TICK_MS = 1_000L
        /** CastStatusCodes.REPLACED: another load took this one's place. */
        private const val REPLACED = 2103

        /** The route, or null on a device without Google Play services. [ready] is called on the main thread. */
        fun create(context: Context, scope: CoroutineScope, ready: (GoogleCastRoute) -> Unit) {
            if (GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) return
            runCatching {
                CastContext.getSharedInstance(context, Runnable::run)
                    .addOnSuccessListener { cast -> ready(GoogleCastRoute(context, scope, cast)) }
                    .addOnFailureListener { Log.w(TAG, "Cast is not available: ${it.javaClass.simpleName}") }
            }.onFailure { Log.w(TAG, "Cast is not available: ${it.javaClass.simpleName}") }
        }
    }
}
