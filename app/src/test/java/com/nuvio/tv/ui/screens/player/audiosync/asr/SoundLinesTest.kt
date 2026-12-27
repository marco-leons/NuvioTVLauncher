package com.nuvio.tv.ui.screens.player.audiosync.asr

import com.nuvio.tv.ui.screens.player.SubtitleSyncCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundLinesTest {
    private fun words(text: String, from: Double = 0.0, step: Double = 0.4) = text.split(' ').mapIndexed { i, word -> from + i * step to word }

    @Test
    fun `what is said becomes a line, in ordinary letters`() {
        val cue = soundCues(10_000, 12_500, words("WELL I THINK I'M IN ITALY")).single()
        assertEquals("Well I think I'm in italy", cue.text)
        assertEquals(10_000L to 12_700L, cue.startTimeMs to cue.endTimeMs)
        assertTrue(soundCues(0, 100, emptyList()).isEmpty())
    }

    @Test
    fun `long speech is cut into pairs of lines that don't overlap`() {
        val cues = soundCues(0, 12_000, words(List(40) { "WORD" }.joinToString(" "), step = 0.3))
        assertTrue(cues.size > 1)
        cues.forEach { cue ->
            assertTrue(cue.text.lines().size <= 2)
            assertTrue(cue.text.lines().all { it.length <= 46 })
            assertTrue(cue.endTimeMs > cue.startTimeMs)
        }
        cues.zipWithNext { one, next -> assertTrue(one.endTimeMs <= next.startTimeMs) }
        assertEquals(40, cues.sumOf { it.text.split(' ', '\n').size })
    }

    @Test
    fun `a pause starts a new line`() {
        val cues = soundCues(0, 6_000, words("COME HERE") + words("NOW THEN", from = 4.0))
        assertEquals(listOf("Come here", "now then"), cues.map { it.text })
        assertEquals(4_000L, cues[1].startTimeMs)
    }

    @Test
    fun `a stretch heard again takes the place of what was there`() {
        val lines = listOf(SubtitleSyncCue(0, 900, "a"), SubtitleSyncCue(1_000, 1_900, "b"), SubtitleSyncCue(3_000, 3_900, "c"))
        assertEquals(listOf("a", "new", "c"), withSoundCues(lines, 1_000, 2_000, listOf(SubtitleSyncCue(1_100, 1_900, "new"))).map { it.text })
    }

    @Test
    fun `what is spoken soonest is written down first`() {
        assertEquals(2, nextStretch(listOf(90_000, 5_000, 40_000), positionMs = 30_000))
        assertEquals(1, nextStretch(listOf(2_000, 9_000), positionMs = 60_000))
        assertEquals(0, nextStretch(listOf(25_000, 40_000), positionMs = 30_000))
        assertNull(nextStretch(emptyList(), 0))
    }

    @Test
    fun `a TV is only called slow after half a minute of speech`() {
        val slow = SpeechPace()
        assertFalse(slow.tooSlow(20_000, 40_000))
        assertTrue(slow.tooSlow(10_000, 10_000))
        val fine = SpeechPace()
        repeat(20) { assertFalse(fine.tooSlow(10_000, 5_000)) }
    }
}
