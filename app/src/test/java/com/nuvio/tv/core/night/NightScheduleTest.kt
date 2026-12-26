package com.nuvio.tv.core.night

import com.nuvio.tv.core.night.NightSchedule.ByHand
import com.nuvio.tv.core.night.NightSchedule.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class NightScheduleTest {

    private val zone = TimeZone.getTimeZone("UTC")
    private val evenings = Settings(scheduled = true, from = 22 * 60, until = 7 * 60)

    @Test
    fun `times over midnight`() {
        assertFalse(on(evenings, at(1, 21, 59)))
        assertTrue(on(evenings, at(1, 22, 0)))
        assertTrue(on(evenings, at(2, 6, 59)))
        assertFalse(on(evenings, at(2, 7, 0)))
    }

    @Test
    fun `times within one day`() {
        val afternoon = evenings.copy(from = 13 * 60, until = 15 * 60)
        assertFalse(on(afternoon, at(1, 12, 59)))
        assertTrue(on(afternoon, at(1, 14, 0)))
        assertFalse(on(afternoon, at(1, 15, 0)))
    }

    @Test
    fun `the same time twice is the whole day`() {
        val always = evenings.copy(from = 480, until = 480)
        assertTrue(on(always, at(1, 7, 0)))
        assertTrue(on(always, at(1, 8, 0)))
    }

    @Test
    fun `without a schedule it stays off`() {
        assertFalse(on(evenings.copy(scheduled = false), at(1, 23, 0)))
    }

    @Test
    fun `switched on early it lasts until the end time`() {
        val byHand = NightSchedule.byHandFor(true, evenings, at(1, 20, 0), zone)
        assertEquals(ByHand(true, at(2, 7, 0)), byHand)
        assertTrue(on(evenings, at(1, 21, 0), byHand))
        assertFalse(on(evenings, at(2, 7, 0), byHand))
    }

    @Test
    fun `switched off at night it stays off until the next evening`() {
        val byHand = NightSchedule.byHandFor(false, evenings, at(1, 23, 0), zone)
        assertEquals(ByHand(false, at(2, 22, 0)), byHand)
        assertFalse(on(evenings, at(2, 1, 0), byHand))
        assertTrue(on(evenings, at(2, 22, 0), byHand))
    }

    @Test
    fun `back to what the times say needs nothing remembered`() {
        assertNull(NightSchedule.byHandFor(true, evenings, at(1, 23, 0), zone))
        assertNull(NightSchedule.byHandFor(false, evenings, at(1, 12, 0), zone))
    }

    private fun on(settings: Settings, now: Long, byHand: ByHand? = null) = NightSchedule.isOn(settings, byHand, now, zone)

    private fun at(day: Int, hour: Int, minute: Int): Long = Calendar.getInstance(zone).apply {
        clear()
        set(2026, Calendar.JANUARY, day, hour, minute)
    }.timeInMillis
}
