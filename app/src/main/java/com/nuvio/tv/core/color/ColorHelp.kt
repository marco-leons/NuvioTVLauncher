package com.nuvio.tv.core.color

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.RgbMatrix
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.AccessibilityWatchdog
import com.nuvio.tv.core.night.NightPicture
import com.nuvio.tv.launcher.ExperimentalChoice
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** The kinds of color blindness there is a filter for. The names are saved. [system] is Android's own number for it. */
enum class ColorSight(@param:StringRes val label: Int, val system: Int) {
    OFF(R.string.color_help_off, 0),
    RED(R.string.color_help_red, 11),
    GREEN(R.string.color_help_green, 12),
    BLUE(R.string.color_help_blue, 13)
}

/** Moves the colors someone can't tell apart to ones they can. */
val COLOR_HELP = ExperimentalChoice("color_help", R.string.color_help, R.string.color_help_sub, ColorSight.entries)

/**
 * What [COLOR_HELP] does. With the permission the phone setup gives, Android's own color correction does it, in every
 * app. Without it Nuvio does its own screens and videos itself: a filter over each window, and one in the players,
 * because video isn't drawn in the window. Never both at once.
 */
object ColorHelp {
    private const val TAG = "ColorHelp"
    private const val PREFS = "color_help"
    /** We switched Android's correction on, so we are the ones to switch it off. */
    private const val KEY_OURS = "system_is_ours"
    private const val SYSTEM_ON = "accessibility_display_daltonizer_enabled"
    private const val SYSTEM_KIND = "accessibility_display_daltonizer"

    /** What Nuvio corrects itself; OFF when Android does it. */
    @Volatile private var own = ColorSight.OFF
    /** Whether the players filter the picture, which they can't do with tunneled playback. */
    val inPlayers: Boolean get() = own != ColorSight.OFF

    private val filtered = HashSet<View>()
    /** A dialog or menu that opens or closes takes the focus from another window. */
    private val focusMoved = ViewTreeObserver.OnWindowFocusChangeListener { filtered.firstOrNull()?.post(::draw) }

    /** Call once at app start. */
    fun start(app: Application) {
        own = if (systemDoesIt(app)) ColorSight.OFF else COLOR_HELP.get(app)
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            // Its window is only there after this, the first time.
            override fun onActivityResumed(activity: Activity) { activity.window.decorView.post(::draw) }
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) { clear(activity.window.decorView) }
        })
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            COLOR_HELP.saved(app).collect { saved ->
                val sight = COLOR_HELP.of(saved)
                correctSystem(app, sight)
                own = if (systemDoesIt(app)) ColorSight.OFF else sight
                draw()
            }
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun systemDoesIt(context: Context) = Settings.Secure.getInt(context.contentResolver, SYSTEM_ON, 0) == 1

    private fun correctSystem(context: Context, sight: ColorSight) {
        val ours = prefs(context).getBoolean(KEY_OURS, false)
        if (sight == ColorSight.OFF && !ours || !AccessibilityWatchdog.canWriteSecureSettings(context)) return
        // Someone's own choice in Android's settings stays.
        if (!ours && systemDoesIt(context)) return
        runCatching {
            if (sight != ColorSight.OFF) Settings.Secure.putInt(context.contentResolver, SYSTEM_KIND, sight.system)
            Settings.Secure.putInt(context.contentResolver, SYSTEM_ON, if (sight == ColorSight.OFF) 0 else 1)
            prefs(context).edit().putBoolean(KEY_OURS, sight != ColorSight.OFF).apply()
        }.onFailure { Log.w(TAG, "Android's color correction can't be set: ${it.javaClass.simpleName}") }
    }

    private fun draw() {
        val matrix = matrixFor(own)
        if (matrix == null) return filtered.toList().forEach(::clear)
        val roots = NightPicture.windowRoots()
        filtered.filter { it !in roots }.forEach(::clear)
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(windowMatrix(matrix))) }
        roots.forEach { root ->
            root.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
            if (filtered.add(root)) root.viewTreeObserver.addOnWindowFocusChangeListener(focusMoved)
        }
    }

    private fun clear(root: View) {
        if (!filtered.remove(root)) return
        root.setLayerType(View.LAYER_TYPE_NONE, null)
        root.viewTreeObserver.removeOnWindowFocusChangeListener(focusMoved)
    }

    /** Before the player prepares: its picture through the filter, after [other], an effect it already has. */
    @OptIn(UnstableApi::class)
    fun applyTo(player: ExoPlayer, other: Effect? = null) {
        val filter = matrixFor(own)?.let { m ->
            // By column, the way OpenGL reads it.
            val columns = FloatArray(16).also { out -> for (row in 0..2) for (col in 0..2) out[col * 4 + row] = m[row * 3 + col]; out[15] = 1f }
            RgbMatrix { _, _ -> columns }
        }
        val effects = listOfNotNull(other, filter)
        if (effects.isNotEmpty()) player.setVideoEffects(effects)
    }

    /** The file mpv reads the same filter from; null when there is nothing to correct. */
    fun mpvShader(context: Context): String? {
        val shader = matrixFor(own)?.let(::mpvShaderText) ?: return null
        return runCatching { File(context.filesDir, "color_help.glsl").apply { writeText(shader) }.path }.getOrNull()
    }

    internal fun mpvShaderText(m: FloatArray): String {
        fun row(r: Int) = "dot(c.rgb, vec3(${(0..2).joinToString { String.format(Locale.US, "%.6f", m[r * 3 + it]) }}))"
        return "//!HOOK OUTPUT\n//!BIND HOOKED\n//!DESC colors for color blindness\n" +
            "vec4 hook() {\n    vec4 c = HOOKED_texOff(0);\n" +
            "    c.rgb = clamp(vec3(${row(0)}, ${row(1)}, ${row(2)}), 0.0, 1.0);\n    return c;\n}\n"
    }

    /** Android's 4 by 5 matrix from our 3 by 3. */
    internal fun windowMatrix(m: FloatArray) = floatArrayOf(
        m[0], m[1], m[2], 0f, 0f,
        m[3], m[4], m[5], 0f, 0f,
        m[6], m[7], m[8], 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )

    /**
     * Red, green and blue out of red, green and blue, by row: what is lost to someone with [sight] (the color less how
     * they see it, by Machado, Oliveira and Fernandes, 2009) is added to the colors they do see. White, grays and black
     * stay as they are.
     */
    internal fun matrixFor(sight: ColorSight): FloatArray? {
        val (seen, share) = when (sight) {
            ColorSight.OFF -> return null
            ColorSight.RED -> RED_SEEN to TO_GREEN_AND_BLUE
            ColorSight.GREEN -> GREEN_SEEN to TO_GREEN_AND_BLUE
            ColorSight.BLUE -> BLUE_SEEN to TO_RED_AND_GREEN
        }
        return FloatArray(9) { at ->
            val row = at / 3
            val col = at % 3
            (if (row == col) 1f else 0f) + (0..2).sumOf { k ->
                (share[row * 3 + k] * ((if (k == col) 1f else 0f) - seen[k * 3 + col])).toDouble()
            }.toFloat()
        }
    }

    private val TO_GREEN_AND_BLUE = floatArrayOf(0f, 0f, 0f, 0.7f, 1f, 0f, 0.7f, 0f, 1f)
    private val TO_RED_AND_GREEN = floatArrayOf(1f, 0f, 0.7f, 0f, 1f, 0.7f, 0f, 0f, 0f)
    private val RED_SEEN = floatArrayOf(0.152286f, 1.052583f, -0.204868f, 0.114503f, 0.786281f, 0.099216f, -0.003882f, -0.048116f, 1.051998f)
    private val GREEN_SEEN = floatArrayOf(0.367322f, 0.860646f, -0.227968f, 0.280085f, 0.672501f, 0.047413f, -0.011820f, 0.042940f, 0.968881f)
    private val BLUE_SEEN = floatArrayOf(1.255528f, -0.076749f, -0.178779f, -0.078411f, 0.930809f, 0.147602f, 0.004733f, 0.691367f, 0.303900f)
}
