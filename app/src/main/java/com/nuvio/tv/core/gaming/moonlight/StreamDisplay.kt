package com.nuvio.tv.core.gaming.moonlight

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import kotlin.math.abs
import kotlin.math.roundToInt

/** A way the TV can show its picture. */
data class ScreenMode(val id: Int, val width: Int, val height: Int, val rate: Float)

internal object StreamDisplay {
    /**
     * The mode to play a stream of [width] x [height] at [fps] in: the one in use unless another fits it better. The
     * size only changes for 4K, or for more than 60 pictures a second, which some TVs can't do in every size.
     */
    fun mode(now: ScreenMode, all: List<ScreenMode>, width: Int, height: Int, fps: Int): ScreenMode {
        fun fits(mode: ScreenMode) = mode.width >= width && mode.height >= height
        fun even(mode: ScreenMode) = (mode.rate / fps).let { times -> times > 0.95f && abs(times - times.roundToInt()) < 0.02f }
        val mayResize = width >= 3840 || fps > 60
        if (even(now) && (fits(now) || !mayResize)) return now
        return all.filter { mode ->
            val same = mode.width == now.width && mode.height == now.height
            even(mode) && mode.width <= 4096 && (same || mayResize && fits(mode))
        }.minWithOrNull(compareBy({ !fits(it) }, { it.width != now.width }, { it.rate })) ?: now
    }

    /** The graphics chip's name, which tells Moonlight what some decoders can't do. Empty when it can't be read. */
    fun graphicsChip(): String {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)) return ""
        val configs = arrayOfNulls<EGLConfig>(1)
        val wanted = intArrayOf(EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE)
        if (!EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, IntArray(1), 0) || configs[0] == null) return ""
        val surface = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        try {
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return ""
            return GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
        } finally {
            // Only this thread's own context: the display itself is the whole app's.
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglDestroySurface(display, surface)
        }
    }
}
