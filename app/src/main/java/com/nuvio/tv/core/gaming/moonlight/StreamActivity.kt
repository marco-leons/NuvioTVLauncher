package com.nuvio.tv.core.gaming.moonlight

import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import com.limelight.binding.audio.AndroidAudioRenderer
import com.limelight.binding.input.ControllerHandler
import com.limelight.binding.input.KeyboardTranslator
import com.limelight.binding.video.MediaCodecDecoderRenderer
import com.limelight.binding.video.MediaCodecHelper
import com.limelight.nvstream.NvConnection
import com.limelight.nvstream.NvConnectionListener
import com.limelight.nvstream.StreamConfiguration
import com.limelight.nvstream.http.NvApp
import com.limelight.nvstream.jni.MoonBridge
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.ui.GameGestures
import com.nuvio.tv.R
import com.nuvio.tv.core.gaming.GameActivity
import com.nuvio.tv.core.gaming.GamingChoices
import com.nuvio.tv.core.gaming.GamingParts
import com.nuvio.tv.ui.screens.gaming.GameNotice
import com.nuvio.tv.ui.screens.gaming.GameProblemDialog
import com.nuvio.tv.ui.screens.gaming.StreamMenu
import com.nuvio.tv.ui.screens.gaming.StreamWaiting
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Plays a game that runs on a PC, with Moonlight's streaming code. Back on the remote opens the menu; a controller
 * leaves with Start, Select, L1 and R1 together. Leaving keeps the game on, so it can be picked up again.
 */
@AndroidEntryPoint
class StreamActivity : GameActivity(), SurfaceHolder.Callback, NvConnectionListener, GameGestures {
    private lateinit var pc: GamingPc
    private lateinit var game: PcGame
    private lateinit var connection: NvConnection
    private lateinit var decoder: MediaCodecDecoderRenderer
    private lateinit var controllers: ControllerHandler
    private lateinit var input: StreamInput
    private val keyboard = KeyboardTranslator()
    private val prefs = PreferenceConfiguration()
    private val wifiLocks = ArrayList<WifiManager.WifiLock>()
    private var picture: SurfaceView? = null
    private var ready = false
    private var asked = false

    private var connected by mutableStateOf(false)
    private var menu by mutableStateOf(false)
    private var remoteIsMouse by mutableStateOf(false)
    private var slow by mutableStateOf(false)
    private var notice by mutableStateOf<Int?>(null)
    /** Why it stopped: ours, and what the PC itself said about it. */
    private var problem by mutableStateOf<Pair<Int, String?>?>(null)
    private var said: String? = null
    private var over = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(PC)
        val found = MoonlightBook.pcs(this).value.firstOrNull { it.id == id }
        if (found == null || !GamingParts.has(this, GamingParts.MOONLIGHT)) return finish()
        pc = found
        game = PcGame(intent.getIntExtra(GAME, 0), intent.getStringExtra(NAME).orEmpty(), intent.getBooleanExtra(HDR, false))
        ready = runCatching { prepare() }.onFailure { Log.w(TAG, "Not started", it) }.isSuccess
        if (!ready) problem = R.string.gaming_stream_failed to null
        window.decorView.pointerIcon = PointerIcon.getSystemIcon(this, PointerIcon.TYPE_NULL)
        show {
            Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) { // theme-check: ok, black around a picture
                if (ready) AndroidView({ SurfaceView(it).also { view -> picture = view; view.holder.addCallback(this@StreamActivity) } }, Modifier.aspectRatio(prefs.width.toFloat() / prefs.height))
                if (!connected && problem == null) StreamWaiting(game.name, pc.name)
                val short = notice
                if (short != null) {
                    GameNotice(short, Modifier.align(Alignment.TopCenter))
                    LaunchedEffect(short) { delay(NOTICE_MS); notice = null }
                } else if (slow) GameNotice(R.string.gaming_stream_slow, Modifier.align(Alignment.TopCenter))
            }
            val wrong = problem
            if (wrong != null) GameProblemDialog(game.name, wrong.first, wrong.second) { finish() }
            else if (menu) StreamMenu(
                game.name, remoteIsMouse, onResume = { menu = false },
                onMouse = { remoteIsMouse = !remoteIsMouse; input.remoteIsMouse = remoteIsMouse; menu = false },
                onLeave = ::finish, onQuit = ::quit
            )
        }
    }

    private fun prepare() {
        GamingParts.readyMoonlight(this)
        val wanted = GamingChoices.picture.get(this)
        prefs.width = wanted.width
        prefs.height = wanted.height
        prefs.fps = wanted.fps
        prefs.bitrate = (GamingChoices.speed.get(this).takeIf { it > 0 } ?: wanted.mbps) * 1000
        val rate = chooseScreen()

        val saved = getSharedPreferences(CRASHES, MODE_PRIVATE)
        MediaCodecHelper.initialize(this, StreamDisplay.graphicsChip())
        @Suppress("DEPRECATION") val screenHdr = windowManager.defaultDisplay.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
        val wantsHdr = GamingChoices.hdr.on(this).value && Display.HdrCapabilities.HDR_TYPE_HDR10 in screenHdr
        val metered = getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        decoder = MediaCodecDecoderRenderer(
            this, prefs, { saved.edit().putInt(COUNT, saved.getInt(COUNT, 0) + 1).commit() }, // It crashes right after this
            saved.getInt(COUNT, 0), metered, wantsHdr, StreamDisplay.graphicsChip()
        )
        val config = StreamConfiguration.Builder()
            .setResolution(prefs.width, prefs.height).setLaunchRefreshRate(prefs.fps).setRefreshRate(prefs.fps)
            .setApp(NvApp(game.name, game.id, game.hdr)).setBitrate(prefs.bitrate).setEnableSops(true).enableLocalAudioPlayback(false)
            .setMaxPacketSize(PACKET).setRemoteConfiguration(StreamConfiguration.STREAM_CFG_AUTO)
            .setSupportedVideoFormats(formats(wantsHdr)).setAttachedGamepadMask(ControllerHandler.getAttachedControllerMask(this).toInt())
            .setClientRefreshRateX100((rate * 100).toInt())
            .setAudioConfiguration(if (GamingChoices.surround.on(this).value) MoonBridge.AUDIO_CONFIGURATION_51_SURROUND else MoonBridge.AUDIO_CONFIGURATION_STEREO)
            .setColorSpace(decoder.preferredColorSpace).setColorRange(decoder.preferredColorRange).setPersistGamepadsAfterDisconnect(false)
            .build()
        connection = NvConnection(applicationContext, pc.address, pc.securePort, null, config, MoonlightIdentity.of(this), pc.trusted())
        controllers = ControllerHandler(this, connection, this, prefs)
        input = StreamInput(connection, controllers, keyboard)
        getSystemService(InputManager::class.java).registerInputDeviceListener(keyboard, null)
    }

    private fun formats(hdr: Boolean): Int {
        var all = MoonBridge.VIDEO_FORMAT_H264
        if (decoder.isHevcSupported) all = all or MoonBridge.VIDEO_FORMAT_H265
        if (decoder.isAv1Supported) all = all or MoonBridge.VIDEO_FORMAT_AV1_MAIN8
        if (hdr && decoder.isHevcMain10Hdr10Supported) all = all or MoonBridge.VIDEO_FORMAT_H265_MAIN10
        if (hdr && decoder.isAv1Main10Supported) all = all or MoonBridge.VIDEO_FORMAT_AV1_MAIN10
        return all
    }

    /** Puts the TV in the mode that suits the stream. The pictures a second it then shows. */
    private fun chooseScreen(): Float {
        @Suppress("DEPRECATION") val display = windowManager.defaultDisplay
        fun Display.Mode.known() = ScreenMode(modeId, physicalWidth, physicalHeight, refreshRate)
        val now = display.mode.known()
        val best = StreamDisplay.mode(now, display.supportedModes.map { it.known() }, prefs.width, prefs.height, prefs.fps)
        // Android 12 and later change only the speed through the picture itself (surfaceCreated), which some TVs do better.
        val onlySpeed = best.width == now.width && best.height == now.height && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        if (best.id != now.id && !onlySpeed) window.attributes = window.attributes.apply { preferredDisplayModeId = best.id }
        return best.rate
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val fps = prefs.fps.toFloat()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) holder.surface.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE, Surface.CHANGE_FRAME_RATE_ALWAYS)
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) holder.surface.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (asked || over) return
        asked = true
        lockWifi()
        decoder.setRenderTarget(holder)
        connection.start(AndroidAudioRenderer(this, false), decoder, this)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (asked) { decoder.prepareForStop(); stop() }
    }

    /** Keeps Wi-Fi from saving power, which it pays for with delays. */
    @Suppress("DEPRECATION")
    private fun lockWifi() {
        val wifi = applicationContext.getSystemService(WifiManager::class.java) ?: return
        val kinds = listOfNotNull(WifiManager.WIFI_MODE_FULL_HIGH_PERF, WifiManager.WIFI_MODE_FULL_LOW_LATENCY.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q })
        kinds.forEach { kind -> runCatching { wifi.createWifiLock(kind, "nuvio:gaming").apply { setReferenceCounted(false); acquire() } }.onSuccess(wifiLocks::add) }
    }

    /** [began] false: Moonlight gave up by itself and has cleaned up already. */
    private fun stop(began: Boolean = true) {
        if (over || !asked) return
        over = true
        connected = false
        controllers.stop()
        if (!began) return
        val ending = connection
        // It tells the PC that this TV is gone, which takes a moment.
        endings.launch { ending.stop() }
    }

    private fun quit() {
        val app = applicationContext
        val closing = pc
        finish()
        endings.launch { MoonlightPcs(app).quit(closing) }
    }

    override fun onStop() {
        super.onStop()
        if (!ready) return
        if (connected) getSharedPreferences(CRASHES, MODE_PRIVATE).edit().putInt(COUNT, 0).apply()
        stop()
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        wifiLocks.forEach { runCatching { it.release() } }
        if (!ready) return
        controllers.destroy()
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(keyboard)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!ready || isForTv(event.keyCode)) return super.dispatchKeyEvent(event)
        val gamepad = isGamepad(event.device)
        if (!gamepad && (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_MENU)) {
            if (event.action == KeyEvent.ACTION_UP) if (connected) menu = true else finish()
            return true
        }
        if (!connected) return super.dispatchKeyEvent(event)
        return input.key(event, gamepad) || super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent) = move(event) || super.dispatchGenericMotionEvent(event)
    override fun dispatchTouchEvent(event: MotionEvent) = move(event) || super.dispatchTouchEvent(event)

    private fun move(event: MotionEvent): Boolean {
        val view = picture ?: return false
        if (!connected) return false
        val at = IntArray(2).also { view.getLocationInWindow(it) }
        return input.motion(event, event.x - at[0], event.y - at[1], view.width, view.height)
    }

    // ---- What Moonlight reports, on threads of its own ----

    override fun stageStarting(stage: String) = Unit
    override fun stageComplete(stage: String) = Unit
    override fun stageFailed(stage: String, portFlags: Int, errorCode: Int) = runOnUiThread { fail(R.string.gaming_stream_no_connection, began = false) }

    override fun connectionStarted() = runOnUiThread { if (!over) connected = true }

    override fun connectionTerminated(errorCode: Int) = runOnUiThread {
        if (errorCode == MoonBridge.ML_ERROR_GRACEFUL_TERMINATION) { stop(); finish() } // The game was closed on the PC
        else fail(
            when (errorCode) {
                MoonBridge.ML_ERROR_NO_VIDEO_TRAFFIC, MoonBridge.ML_ERROR_NO_VIDEO_FRAME -> R.string.gaming_stream_no_picture
                MoonBridge.ML_ERROR_PROTECTED_CONTENT, MoonBridge.ML_ERROR_UNEXPECTED_EARLY_TERMINATION -> R.string.gaming_stream_ended_early
                else -> R.string.gaming_stream_lost
            }
        )
    }

    private fun fail(@StringRes why: Int, began: Boolean = true) {
        if (isFinishing || problem != null || over) return
        menu = false
        problem = why to said
        stop(began)
    }

    override fun connectionStatusUpdate(connectionStatus: Int) = runOnUiThread { slow = connectionStatus == MoonBridge.CONN_STATUS_POOR }
    override fun displayMessage(message: String?) = runOnUiThread { said = message }
    override fun displayTransientMessage(message: String?) = Unit
    override fun rumble(controllerNumber: Short, lowFreqMotor: Short, highFreqMotor: Short) = controllers.handleRumble(controllerNumber, lowFreqMotor, highFreqMotor)
    override fun rumbleTriggers(controllerNumber: Short, leftTrigger: Short, rightTrigger: Short) = controllers.handleRumbleTriggers(controllerNumber, leftTrigger, rightTrigger)
    override fun setHdrMode(enabled: Boolean, hdrMetadata: ByteArray?) = decoder.setHdrMode(enabled, hdrMetadata)
    override fun setMotionEventState(controllerNumber: Short, motionType: Byte, reportRateHz: Short) = controllers.handleSetMotionEventState(controllerNumber, motionType, reportRateHz)
    override fun setControllerLED(controllerNumber: Short, r: Byte, g: Byte, b: Byte) = controllers.handleSetControllerLED(controllerNumber, r, g, b)

    override fun toggleKeyboard() = Unit
    override fun mouseModeChanged(on: Boolean) = runOnUiThread { notice = if (on) R.string.gaming_stick_mouse_on else R.string.gaming_stick_mouse_off }

    companion object {
        private const val TAG = "StreamActivity"
        private const val PC = "pc"
        private const val GAME = "game"
        private const val NAME = "name"
        private const val HDR = "hdr"
        private const val CRASHES = "gaming_decoder"
        private const val COUNT = "crashes"
        private const val PACKET = 1392
        private const val NOTICE_MS = 3_000L
        private val endings = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun open(context: Context, pc: GamingPc, game: PcGame) = context.startActivity(
            Intent(context, StreamActivity::class.java).putExtra(PC, pc.id).putExtra(GAME, game.id).putExtra(NAME, game.name).putExtra(HDR, game.hdr)
        )
    }
}
