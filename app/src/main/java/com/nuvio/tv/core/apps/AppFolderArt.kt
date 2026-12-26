package com.nuvio.tv.core.apps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Pictures of a folder: the icons of its first four apps together, and a plain folder for the menus. */
internal object AppFolderArt {
    private const val SIZE = 192
    const val SHOWN = 4
    private const val GAP = 10f
    /** Light enough to see on a dark page, dark enough on a light picture. */
    private val BACK = Color.argb(0xE6, 0x3A, 0x3A, 0x42)

    /** [icons] two by two. [round]: they stay inside the circle the tile is cut to. */
    fun tile(icons: List<Bitmap>, round: Boolean): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(BACK)
        val inset = SIZE * if (round) 0.19f else 0.12f
        val cell = (SIZE - inset * 2 - GAP) / 2
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        icons.take(SHOWN).forEachIndexed { i, icon ->
            val left = inset + (i % 2) * (cell + GAP)
            val top = inset + (i / 2) * (cell + GAP)
            val box = RectF(left, top, left + cell, top + cell)
            canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(box, cell * 0.24f, cell * 0.24f, Path.Direction.CW) })
            canvas.drawBitmap(icon, null, box, paint)
            canvas.restore()
        }
        return out
    }

    /** A folder in one colour, tinted like the menu's own icons. */
    val glyph: Bitmap by lazy {
        val px = MenuIcons.SIZE_PX
        val unit = px / 24f
        Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { out ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            Canvas(out).apply {
                drawRoundRect(RectF(2 * unit, 4 * unit, 12 * unit, 12 * unit), 2 * unit, 2 * unit, paint)
                drawRoundRect(RectF(2 * unit, 6 * unit, 22 * unit, 20 * unit), 2 * unit, 2 * unit, paint)
            }
        }
    }
}
