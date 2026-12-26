package com.nuvio.tv.core.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.ui.screens.home.inputLabel
import com.nuvio.tv.ui.screens.home.loadPassthroughInputs

/** The TV's HDMI inputs stand among the apps. */
val TV_INPUTS_AMONG_APPS = ExperimentalSwitch("tv_inputs_among_apps", R.string.tv_inputs_among_apps, R.string.tv_inputs_among_apps_sub)

/** The TV's inputs as tiles among the apps. Each has an id where a package name goes ("input:<the TV's own id>"). */
internal object TvInputTiles {
    private const val PREFIX = "input:"
    private const val SIZE = 192
    /** The same back as a folder's tile. */
    private val BACK = Color.argb(0xE6, 0x3A, 0x3A, 0x42)

    fun isInput(id: String): Boolean = id.startsWith(PREFIX)
    fun inputId(id: String): String = id.removePrefix(PREFIX)

    fun all(context: Context): List<InstalledApp> {
        val inputs = loadPassthroughInputs(context)
        // A device on an HDMI port can be an input of its own as well: the port is there also while it is off.
        return inputs.filter { it.parentId == null }.ifEmpty { inputs }.map { InstalledApp(PREFIX + it.id, inputLabel(context, it), isTvApp = false) }
    }

    val picture: Bitmap by lazy {
        Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).also { out ->
            val canvas = Canvas(out)
            canvas.drawColor(BACK)
            plug(canvas, SIZE.toFloat())
        }
    }

    /** The plug in one colour, tinted like the menu's own icons. */
    val glyph: Bitmap by lazy {
        Bitmap.createBitmap(MenuIcons.SIZE_PX, MenuIcons.SIZE_PX, Bitmap.Config.ARGB_8888).also { plug(Canvas(it), MenuIcons.SIZE_PX * 1.5f, -MenuIcons.SIZE_PX * 0.25f) }
    }

    /** An HDMI port seen from the front, in the middle of a square [size] wide. */
    private fun plug(canvas: Canvas, size: Float, offset: Float = 0f) {
        val unit = size / 24f
        fun x(at: Float) = offset + at * unit
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.3f * unit; strokeJoin = Paint.Join.ROUND }
        canvas.drawPath(Path().apply {
            moveTo(x(5f), x(8.5f)); lineTo(x(19f), x(8.5f)); lineTo(x(19f), x(12.5f)); lineTo(x(16.5f), x(15.5f)); lineTo(x(7.5f), x(15.5f)); lineTo(x(5f), x(12.5f)); close()
        }, paint)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(RectF(x(8f), x(11f), x(16f), x(12.4f)), 0.5f * unit, 0.5f * unit, paint)
    }
}
