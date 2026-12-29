package com.nuvio.tv.ui.screens.home

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GearPanelFocusTest {
    // A song with one button beside it, six apps, two tiles and one tile left alone on its line.
    private val song = "song" to Rect(0f, 0f, 400f, 50f)
    private val play = "play" to Rect(504f, 10f, 544f, 40f)
    private val apps = (0..5).map { "app$it" to Rect(10f + it * 99f, 60f, 100f + it * 99f, 110f) }
    private val left = "left" to Rect(0f, 120f, 295f, 180f)
    private val right = "right" to Rect(305f, 120f, 600f, 180f)
    private val alone = "alone" to Rect(0f, 190f, 295f, 250f)
    private val stops = listOf(song, play) + apps + left + right + alone

    private fun walk(start: Pair<String, Rect>, vararg down: Boolean): List<String?> {
        var at = start.second
        return down.map { d -> nextStop(at, start.second.left, stops, d)?.also { next -> at = stops.toMap().getValue(next) } }
    }

    @Test
    fun `down and up again comes back to the same app`() {
        apps.forEachIndexed { i, app ->
            assertEquals(listOf(if (i < 3) "left" else "right", app.first), walk(app, true, false))
        }
        assertEquals(listOf("right", "alone", "right", "app4"), walk(apps[4], true, true, false, false))
    }

    @Test
    fun `no line is skipped, also above a gap`() {
        assertEquals("play", walk(apps[5], false).single())
        assertEquals("song", walk(apps[4], false).single())
        assertEquals("app0", walk(song, true).single())
        assertEquals("app5", walk(play, true).single())
        assertNull(walk(alone, true).single())
        assertNull(walk(song, false).single())
    }

    @Test
    fun `left and right stay on their line`() {
        assertEquals("play", nextOnLine(song.second, stops, right = true))
        assertEquals("app2", nextOnLine(apps[3].second, stops, right = false))
        assertNull(nextOnLine(apps[5].second, stops, right = true))
        assertNull(nextOnLine(alone.second, stops, right = true))
    }
}
