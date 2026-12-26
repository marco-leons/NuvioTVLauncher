package com.nuvio.tv.core.night

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.inspector.WindowInspector
import com.nuvio.tv.ui.screens.home.GearPanelActivity
import kotlin.math.roundToInt

/**
 * Night Mode's picture: one see-through colour, darker and warmer, over everything. In Nuvio it's drawn as the last
 * thing in each of the app's own windows, so the TV gets no extra layer to combine with the video. Over other apps
 * ("Dim Other Apps Too") the accessibility service shows it as a window of its own. Main thread only.
 */
internal object NightPicture {
    private const val TAG = "NightPicture"
    /** By the clock it comes and goes over a minute, so it doesn't jump in the middle of a film. */
    private const val GENTLE_STEP_MS = 500L
    private const val QUICK_STEP_MS = 50L
    private const val GENTLE_STEPS = 120
    private const val QUICK_STEPS = 8

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var app: Context
    private var target = 0
    private var shown = 0
    private var otherApps = false

    private val activities = LinkedHashSet<Activity>()
    private val tinted = HashMap<View, Tint>()
    private var service: AccessibilityService? = null
    private var cover: View? = null

    fun start(app: Context) {
        this.app = app
        (app as Application).registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { activities += activity; refresh() }
            // Its window is only there after this, the first time.
            override fun onActivityResumed(activity: Activity) { activity.window.decorView.post { refresh() } }
            override fun onActivityStopped(activity: Activity) { activities -= activity; refresh() }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    fun show(on: Boolean, settings: NightSchedule.Settings, gently: Boolean) {
        otherApps = settings.otherApps
        val wanted = if (on) colour(settings.dim, settings.warm) else 0
        if (wanted == target) return refresh()
        target = wanted
        val from = shown
        val steps = if (gently) GENTLE_STEPS else QUICK_STEPS
        handler.removeCallbacksAndMessages(null)
        fun step(n: Int) {
            shown = blend(from, target, n / steps.toFloat())
            refresh()
            if (n < steps) handler.postDelayed({ step(n + 1) }, if (gently) GENTLE_STEP_MS else QUICK_STEP_MS)
        }
        step(1)
    }

    fun attach(service: AccessibilityService) { this.service = service; refresh() }

    fun detach(service: AccessibilityService) {
        if (this.service !== service) return
        removeCover()
        this.service = null
        refresh()
    }

    /** Something came to the front or left it: the colour goes where it's needed now. */
    fun refresh() {
        val nuvioInFront = activities.any { it !is GearPanelActivity && !it.inPictureInPicture() }
        if (shown != 0 && otherApps && !nuvioInFront) showCover() else removeCover()
        if (shown == 0 || activities.isEmpty() || cover != null) {
            tinted.keys.toList().forEach(::clear)
            return
        }
        val roots = windowRoots()
        tinted.keys.filter { it !in roots }.forEach(::clear)
        // Nuvio's screens are covered whole, the video behind them too. In a dialog, or the gear panel over another
        // app, only what it draws itself is: what shows through around it has its own colour already.
        val whole = activities.filter { it !is GearPanelActivity }.map { it.window.decorView }
        roots.forEach { root ->
            (tinted[root] ?: Tint(root).also { tinted[root] = it }).set(shown, onlyDrawn = root !in whole)
        }
    }

    private fun clear(root: View) { tinted.remove(root)?.remove() }

    private fun Activity.inPictureInPicture() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode

    /** Every window of the app that's showing: its screens, dialogs and menus. */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    internal fun windowRoots(): List<View> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) WindowInspector.getGlobalWindowViews()
        else {
            // The same list, before Android had a public way to ask for it.
            val manager = Class.forName("android.view.WindowManagerGlobal")
            val instance = manager.getMethod("getInstance").invoke(null)
            (manager.getDeclaredField("mViews").apply { isAccessible = true }.get(instance) as List<*>).filterIsInstance<View>()
        }
    }.onFailure { Log.w(TAG, "No list of windows; dialogs stay as they are", it) }
        .getOrElse { activities.map { it.window.decorView } }
        .filter { it !== cover && it is ViewGroup }

    private fun showCover() {
        cover?.let { return it.setBackgroundColor(shown) }
        val service = service ?: return
        val view = View(service).apply { setBackgroundColor(shown) }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        runCatching { service.getSystemService(WindowManager::class.java).addView(view, params) }
            .onSuccess { cover = view }
            .onFailure { Log.w(TAG, "Could not dim the other app", it) }
    }

    private fun removeCover() {
        val view = cover ?: return
        cover = null
        runCatching { service?.getSystemService(WindowManager::class.java)?.removeViewImmediate(view) }
    }

    /** The colour on one window. A window gaining or losing focus is how a dialog opening or closing shows. */
    private class Tint(private val root: View) : Drawable(), View.OnLayoutChangeListener, ViewTreeObserver.OnWindowFocusChangeListener {
        private val paint = Paint()
        private var onlyDrawn = false

        init {
            setBounds(0, 0, root.width, root.height)
            (root as ViewGroup).overlay.add(this)
            root.addOnLayoutChangeListener(this)
            root.viewTreeObserver.addOnWindowFocusChangeListener(this)
        }

        fun set(colour: Int, onlyDrawn: Boolean) {
            if (paint.color == colour && this.onlyDrawn == onlyDrawn) return
            this.onlyDrawn = onlyDrawn
            paint.color = colour
            paint.xfermode = if (onlyDrawn) PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) else null
            invalidateSelf()
        }

        fun remove() {
            (root as ViewGroup).overlay.remove(this)
            root.removeOnLayoutChangeListener(this)
            root.viewTreeObserver.removeOnWindowFocusChangeListener(this)
        }

        override fun draw(canvas: Canvas) = canvas.drawRect(bounds, paint)
        override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) = setBounds(0, 0, r - l, b - t)
        // After the window that takes the focus is in the list.
        override fun onWindowFocusChanged(hasFocus: Boolean) { root.post { refresh() } }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** How much of the light [dim] takes away. */
    private fun darkness(dim: NightSchedule.Level) = when (dim) {
        NightSchedule.Level.OFF -> 0f
        NightSchedule.Level.LIGHT -> 0.2f
        NightSchedule.Level.MEDIUM -> 0.4f
        NightSchedule.Level.STRONG -> 0.6f
    }

    /**
     * How much light [warm] takes away, and how much red it gives back. A colour laid over the picture can't take out
     * blue alone, so the red also shows in black: kept low enough that a dark scene stays dark.
     */
    private fun warmth(warm: NightSchedule.Level) = when (warm) {
        NightSchedule.Level.OFF -> 0f to 0f
        NightSchedule.Level.LIGHT -> 0.12f to 0.04f
        NightSchedule.Level.MEDIUM -> 0.22f to 0.08f
        NightSchedule.Level.STRONG -> 0.35f to 0.13f
    }

    private const val GREEN_SHARE = 0.45f

    /** The one colour that does both: the warm one with the dark one over it. */
    internal fun colour(dim: NightSchedule.Level, warm: NightSchedule.Level): Int {
        val light = 1f - darkness(dim)
        val (taken, red) = warmth(warm)
        val alpha = 1f - light * (1f - taken)
        if (alpha <= 0f) return 0
        val r = light * red / alpha
        return argb(alpha * 255f, r * 255f, r * GREEN_SHARE * 255f, 0f)
    }

    /** From one see-through colour to another. With nothing on one side the colour stays and only its strength changes. */
    internal fun blend(from: Int, to: Int, part: Float): Int {
        fun part(shift: Int, a: Int, b: Int): Float { val x = a ushr shift and 0xFF; val y = b ushr shift and 0xFF; return x + (y - x) * part }
        if (part >= 1f) return to
        val a = if (from ushr 24 == 0) to and 0xFFFFFF else from
        val b = if (to ushr 24 == 0) from and 0xFFFFFF else to
        return argb(part(24, a, b), part(16, a, b), part(8, a, b), part(0, a, b))
    }

    private fun argb(a: Float, r: Float, g: Float, b: Float) =
        (a.roundToInt() shl 24) or (r.roundToInt() shl 16) or (g.roundToInt() shl 8) or b.roundToInt()
}
