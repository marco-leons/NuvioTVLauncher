package com.nuvio.tv.ui.screens.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.core.view.ViewConfigurationCompat
import kotlin.math.hypot

/** Where the pointer is on a page of [width] by [height] pixels, and how the arrows move it. [unit] is one dp. */
internal class PointerMotion(private val unit: Float) {
    var x = 0f
        private set
    var y = 0f
        private set
    private var width = 0f
    private var height = 0f

    fun resize(width: Int, height: Int) {
        val first = this.width == 0f
        this.width = width.toFloat()
        this.height = height.toFloat()
        x = if (first) width / 2f else x.coerceIn(0f, width - 1f)
        y = if (first) height / 2f else y.coerceIn(0f, height - 1f)
    }

    /**
     * Moves for [frameMs] with arrows ([dx], [dy]: -1, 0 or 1) that have been held for [heldMs]: slowly at first, to aim.
     * Returns what is left over at the page's edge, in pixels: the page scrolls by that.
     */
    fun move(dx: Int, dy: Int, heldMs: Long, frameMs: Long): Pair<Float, Float> {
        val speed = SLOW + (FAST - SLOW) * ((heldMs - AIM_MS).coerceIn(0, SPEED_UP_MS) / SPEED_UP_MS.toFloat())
        val far = speed * unit * frameMs / 1000f / hypot(dx.toFloat(), dy.toFloat()).coerceAtLeast(1f)
        val edge = EDGE * unit
        val toX = x + dx * far
        val toY = y + dy * far
        x = toX.coerceIn(minOf(edge, x), maxOf(width - edge, x))
        y = toY.coerceIn(minOf(edge, y), maxOf(height - edge, y))
        return toX - x to toY - y
    }

    companion object {
        /** In dp a second. */
        private const val SLOW = 180f
        private const val FAST = 900f
        private const val AIM_MS = 250L
        private const val SPEED_UP_MS = 900L
        /** The page scrolls when the pointer is pushed on from here. */
        private const val EDGE = 24f
        /** A short press moves as far as this long a hold. */
        const val PRESS_MS = 70L
    }
}

/**
 * A website with a pointer over it: the arrows move it and scroll the page at the edges, OK presses, holding OK or Menu
 * is [onMenu]. A full-screen video goes on top of the page in here ([over]) and gets the same pointer.
 */
@SuppressLint("ViewConstructor")
internal class PointerFrame(context: Context, private val page: View, private val onMenu: () -> Unit, private val onPlayPause: () -> Unit) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val motion = PointerMotion(density)
    private val wheel = ViewConfigurationCompat.getScaledVerticalScrollFactor(ViewConfiguration.get(context), context)
    private val inside = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE } // theme-check: ok: seen on any website
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK // theme-check: ok: seen on any website
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 3 * density
    }
    /** An arrow whose tip is at 0,0. */
    private val arrow = Path().apply {
        listOf(0f to 0f, 0f to 20f, 5f to 15.5f, 8.5f to 23f, 12f to 21.4f, 8.6f to 14f, 15f to 14f)
            .forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x * density, y * density) }
        close()
    }

    /** False on a phone, where a finger does it all. */
    var pointer = true

    private val held = LinkedHashSet<Int>()
    private var heldSince = 0L
    private var lastFrame = 0L
    private var pressed = false
    private var shown = true
    private val hide = Runnable { shown = false; invalidate() }

    /** What is over the page: a video in full screen. */
    var over: View? = null
        set(value) {
            if (field === value) return
            field?.let(::removeView)
            field = value
            value?.let { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
        }

    init {
        addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        show()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) motion.resize(w, h)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        letGo()
        removeCallbacks(hide)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) letGo() // A pop-up gets the release
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!pointer) return super.dispatchKeyEvent(event)
        val down = event.action == KeyEvent.ACTION_DOWN
        when (event.keyCode) {
            in ARROWS -> if (down) arrow(event.keyCode, event.repeatCount) else held -= event.keyCode
            in OK -> when {
                down && event.repeatCount == 0 -> { pressed = true; show() }
                down && pressed && event.eventTime - event.downTime >= HOLD_MS -> { pressed = false; onMenu() }
                !down && pressed -> { pressed = false; tap() }
            }
            KeyEvent.KEYCODE_MENU -> if (!down) onMenu()
            in PLAY -> if (down && event.repeatCount == 0) onPlayPause()
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    private fun arrow(key: Int, repeat: Int) {
        if (repeat > 0 || !held.add(key)) return
        show()
        val now = SystemClock.uptimeMillis()
        // The first step comes at once, so a short press always moves it.
        if (held.size == 1) { heldSince = now; lastFrame = now - PointerMotion.PRESS_MS; frame.run() }
    }

    private fun letGo() {
        held.clear()
        pressed = false
        removeCallbacks(frame)
    }

    private val frame: Runnable = object : Runnable {
        override fun run() {
            if (held.isEmpty()) return
            val now = SystemClock.uptimeMillis()
            val (dx, dy) = held.map(ARROWS::getValue).let { all -> all.sumOf { it.first } to all.sumOf { it.second } }
            val (left, top) = motion.move(dx, dy, now - heldSince, (now - lastFrame).coerceAtMost(PointerMotion.PRESS_MS))
            lastFrame = now
            if (left != 0f || top != 0f) mouse(MotionEvent.ACTION_SCROLL, left, top)
            // Sites open menus for a mouse that is over them.
            mouse(MotionEvent.ACTION_HOVER_MOVE)
            show()
            postOnAnimation(this)
        }
    }

    private fun show() {
        shown = true
        removeCallbacks(hide)
        postDelayed(hide, HIDE_MS)
        invalidate()
    }

    private fun mouse(action: Int, right: Float = 0f, down: Float = 0f) {
        val now = SystemClock.uptimeMillis()
        val pointer = MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_MOUSE }
        val at = MotionEvent.PointerCoords().apply {
            x = motion.x
            y = motion.y
            setAxisValue(MotionEvent.AXIS_HSCROLL, right / wheel)
            setAxisValue(MotionEvent.AXIS_VSCROLL, -down / wheel)
        }
        val event = MotionEvent.obtain(now, now, action, 1, arrayOf(pointer), arrayOf(at), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
        (over ?: page).dispatchGenericMotionEvent(event)
        event.recycle()
    }

    /** Presses as a finger does, which also brings up the TV's keyboard on a text box. */
    private fun tap() {
        val target = over ?: page
        target.requestFocus()
        val now = SystemClock.uptimeMillis()
        for ((action, at) in listOf(MotionEvent.ACTION_DOWN to now, MotionEvent.ACTION_UP to now + TAP_MS)) {
            val event = MotionEvent.obtain(now, at, action, motion.x, motion.y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            target.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!shown || !pointer) return
        canvas.save()
        canvas.translate(motion.x, motion.y)
        canvas.drawPath(arrow, outline)
        canvas.drawPath(arrow, inside)
        canvas.restore()
    }

    private companion object {
        const val HOLD_MS = 450L
        const val TAP_MS = 60L
        const val HIDE_MS = 5_000L
        val ARROWS = mapOf(
            KeyEvent.KEYCODE_DPAD_LEFT to (-1 to 0), KeyEvent.KEYCODE_DPAD_RIGHT to (1 to 0),
            KeyEvent.KEYCODE_DPAD_UP to (0 to -1), KeyEvent.KEYCODE_DPAD_DOWN to (0 to 1)
        )
        val OK = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
        val PLAY = setOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE)
    }
}
