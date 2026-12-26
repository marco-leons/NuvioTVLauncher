package com.nuvio.tv.core.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorHelpTest {
    private fun FloatArray.times(r: Float, g: Float, b: Float) = (0..2).map { this[it * 3] * r + this[it * 3 + 1] * g + this[it * 3 + 2] * b }
    private val filters = listOf(ColorSight.RED, ColorSight.GREEN, ColorSight.BLUE)

    @Test
    fun `white, grays and black stay as they are`() {
        assertNull(ColorHelp.matrixFor(ColorSight.OFF))
        for (sight in filters) for (gray in listOf(0f, 0.5f, 1f))
            ColorHelp.matrixFor(sight)!!.times(gray, gray, gray).forEach { assertEquals("$sight", gray, it, 0.001f) }
    }

    @Test
    fun `red against green gets a difference in blue for those who can't see it`() {
        for (sight in listOf(ColorSight.RED, ColorSight.GREEN)) {
            val m = ColorHelp.matrixFor(sight)!!
            assertTrue("$sight", m.times(1f, 0f, 0f)[2] - m.times(0f, 1f, 0f)[2] > 0.4f)
        }
        // Blue against black, for those who miss blue: more red or green in it than before.
        assertTrue(ColorHelp.matrixFor(ColorSight.BLUE)!!.times(0f, 0f, 1f).take(2).any { it > 0.3f })
    }

    @Test
    fun `mpv and the windows get the same filter`() {
        val m = ColorHelp.matrixFor(ColorSight.GREEN)!!
        val window = ColorHelp.windowMatrix(m)
        assertEquals(20, window.size)
        assertEquals(m[5], window[7], 0f)
        val shader = ColorHelp.mpvShaderText(m)
        assertTrue(shader.startsWith("//!HOOK OUTPUT\n//!BIND HOOKED\n"))
        assertTrue(String.format(java.util.Locale.US, "%.6f", m[8]) in shader)
    }
}
