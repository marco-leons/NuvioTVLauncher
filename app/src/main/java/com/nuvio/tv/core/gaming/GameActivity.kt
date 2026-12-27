package com.nuvio.tv.core.gaming

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nuvio.tv.core.launcher.setLauncherContent
import com.nuvio.tv.core.profile.KidsTime
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.data.local.ThemeDataStore
import com.nuvio.tv.data.repository.MemberAccessRepository
import com.nuvio.tv.ui.theme.LauncherOverlayTheme
import javax.inject.Inject

/**
 * A game that fills the screen, in a screen of its own: its buttons go to the game, not to the launcher's pages. It
 * keeps the TV awake, asks other sound to stop, and closes when a child's time is up.
 */
abstract class GameActivity : ComponentActivity() {
    @Inject lateinit var themeDataStore: ThemeDataStore
    @Inject lateinit var memberAccessRepository: MemberAccessRepository

    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val focus by lazy {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) null
        else AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
        ).build()
    }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.withAppLocale())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
    }

    /** Draws the game and what comes over it, in the launcher's theme. */
    protected fun show(content: @Composable () -> Unit) = setLauncherContent(this) {
        LauncherOverlayTheme(themeDataStore, memberAccessRepository, content)
    }

    override fun onResume() {
        super.onResume()
        if (KidsTime.timeUpNow(this) != null) {
            KidsTime.show(this)
            finish()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) focus?.let { audio.requestAudioFocus(it) }
        else @Suppress("DEPRECATION") audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
    }

    override fun onPause() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) focus?.let { audio.abandonAudioFocusRequest(it) }
        else @Suppress("DEPRECATION") audio.abandonAudioFocus(null)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    protected companion object {
        /** A game controller, not a TV remote or a keyboard. */
        fun isGamepad(device: InputDevice?): Boolean = device != null &&
            (device.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD || device.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK)

        /** Buttons that belong to the TV: volume and the like. */
        fun isForTv(keyCode: Int): Boolean = keyCode in listOf(
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MUTE, KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_TV_INPUT, KeyEvent.KEYCODE_APP_SWITCH
        )
    }
}
