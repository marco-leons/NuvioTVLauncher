package com.nuvio.tv.core.phonesound

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.PowerManager
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.TvLink
import com.nuvio.tv.core.phonelink.TvLinkState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** How listening to the TV goes. */
enum class ListenState {
    OFF, CONNECTING,
    /** Connected, but the TV plays nothing whose sound can come here. */
    WAITING,
    PLAYING,
    /** The TV plays with tunneled playback, which keeps its sound. */
    OUT_OF_REACH,
    /** Listening ended: the TV doesn't allow it (any more), or can't be reached. */
    SWITCHED_OFF, FAILED;

    val listening: Boolean get() = this == CONNECTING || this == WAITING || this == PLAYING || this == OUT_OF_REACH
}

/** The phone's side of listening to the TV: asks for the sound and plays it, also with the app in the background. */
@Singleton
class PhoneSoundPlayer @Inject constructor(@param:ApplicationContext private val context: Context, private val link: TvLink) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val prefs = context.getSharedPreferences("phone_sound", Context.MODE_PRIVATE)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var job: Job? = null

    private val _state = MutableStateFlow(ListenState.OFF)
    val state: StateFlow<ListenState> = _state.asStateFlow()

    private val _laterMs = MutableStateFlow(prefs.getInt(LATER, 0))
    /** How much later than worked out the sound plays, for headphones that don't say how slow they are. Below zero: earlier. */
    val laterMs: StateFlow<Int> = _laterMs.asStateFlow()

    fun setLater(ms: Int) {
        _laterMs.value = ms.coerceIn(-MOST_LATER_MS, MOST_LATER_MS)
        prefs.edit().putInt(LATER, _laterMs.value).apply()
    }

    /** Whether the connected TV lets phones listen. */
    suspend fun offered(): Boolean =
        runCatching { link.request("sound.state")["on"]?.jsonPrimitive?.booleanOrNull }.getOrNull() == true

    @Synchronized
    fun start() {
        if (_state.value.listening) return
        _state.value = ListenState.CONNECTING
        val before = job
        job = scope.launch {
            before?.cancelAndJoin()
            var end = ListenState.OFF
            try {
                listen()
            } catch (e: PhoneLinkException) {
                end = if (e.code == PhoneSoundFeature.SWITCHED_OFF) ListenState.SWITCHED_OFF else ListenState.FAILED
            } finally {
                link.send("sound.stop")
                _state.value = end
            }
        }
    }

    @Synchronized
    fun stop() { job?.cancel() }

    private suspend fun listen() = coroutineScope {
        val tv = TvClock()
        val track = PhoneSoundTrack(tv) { _laterMs.value * 1_000L }
        val hold = link.hold("sound")
        val awake = awake()
        val focus = AudioManager.OnAudioFocusChangeListener { change -> if (change == AudioManager.AUDIOFOCUS_LOSS) stop() }
        // Pulled out headphones: the sound goes back to the TV, not to the phone's speaker.
        val unplugged = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = stop()
        }
        try {
            androidx.core.content.ContextCompat.registerReceiver(
                context, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
            @Suppress("DEPRECATION")
            audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            val receiving = launch(start = CoroutineStart.UNDISPATCHED) {
                link.messages(PhoneSoundFeature.PREFIX).collect { message ->
                    when (message.type) {
                        SoundPiece.TYPE -> SoundPiece.from(message.body)?.let(track::take)
                        SoundClock.TYPE -> SoundClock.from(message.body)?.let(track::take)
                    }
                }
            }
            link.request("sound.start")
            PhoneSoundService.start(context)
            track.start()
            try { keepUp(tv, track) } finally { receiving.cancel() }
        } finally {
            track.close()
            runCatching { context.unregisterReceiver(unplugged) }
            @Suppress("DEPRECATION")
            audio.abandonAudioFocus(focus)
            awake.forEach { runCatching { it() } }
            hold.close()
        }
    }

    /** Asks the TV's time over and over, which also tells it that this phone still listens. */
    private suspend fun keepUp(tv: TvClock, track: PhoneSoundTrack) {
        var asked = 0
        var failures = 0
        while (true) {
            try {
                val from = PhoneSound.nowUs()
                val answer = link.request("sound.time", timeoutMs = 3_000)
                answer["now"]?.jsonPrimitive?.longOrNull?.let { tv.take(from, PhoneSound.nowUs(), it) }
                asked++
                failures = 0
                if (answer["listening"]?.jsonPrimitive?.booleanOrNull != true) {
                    // The TV lost this phone for a while, or restarted
                    track.forget()
                    link.request("sound.start")
                }
                val playing = track.clock?.playing == false || PhoneSound.nowUs() - track.lastPieceUs < QUIET_US
                _state.value = when {
                    answer["outOfReach"]?.jsonPrimitive?.booleanOrNull == true -> ListenState.OUT_OF_REACH
                    track.clock != null && playing -> ListenState.PLAYING
                    else -> ListenState.WAITING
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: PhoneLinkException) {
                if (e.code == PhoneSoundFeature.SWITCHED_OFF || link.state.value is TvLinkState.NotPaired || ++failures > MOST_FAILURES) throw e
                _state.value = ListenState.CONNECTING
            }
            delay(if (asked < 8) 150 else ASK_MS)
        }
    }

    /** The phone's processor and Wi-Fi stay quick while its screen is off; the results let go again. */
    private fun awake(): List<() -> Unit> = buildList {
        runCatching {
            val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nuvio:phone-sound")
            lock.acquire(MOST_AWAKE_MS)
            add { if (lock.isHeld) lock.release() }
        }
        runCatching {
            @Suppress("DEPRECATION")
            val lock = (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "nuvio:phone-sound")
            lock.acquire()
            add { if (lock.isHeld) lock.release() }
        }
    }

    companion object {
        const val LATER_STEP_MS = 25
        private const val MOST_LATER_MS = 500
        private const val LATER = "later_ms"
        private const val ASK_MS = 3_000L
        private const val QUIET_US = 3_000_000L
        private const val MOST_FAILURES = 5
        private const val MOST_AWAKE_MS = 6L * 60 * 60 * 1000
    }
}
