package com.nuvio.tv.core.launcher

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DataUsedTest {
    private val zone = ZoneId.of("Europe/Amsterdam")
    private fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 5, day, hour, 0).atZone(zone).toInstant().toEpochMilli()
    private fun next(last: DataUsed.Count?, total: Long, now: Long, boot: Long) = DataUsed.next(last, total, now, boot, zone)

    @Test
    fun `turned on today, everything so far counts, and otherwise only what comes next`() {
        assertEquals(500, next(null, 500, at(2, 12), at(2, 8)).bytes)
        val began = next(null, 500, at(2, 12), at(1, 8))
        assertEquals(0, began.bytes)
        assertEquals(200, next(began, 700, at(2, 13), at(1, 8)).bytes)
    }

    @Test
    fun `a restart begins Android's own count again, not the day's`() {
        val before = next(null, 500, at(2, 12), at(2, 8))
        assertEquals(560, next(before, 60, at(2, 14), at(2, 13)).bytes)
        // Also when more was used since the restart than before it.
        assertEquals(1400, next(before, 900, at(2, 14), at(2, 13)).bytes)
    }

    @Test
    fun `a new day starts at nothing, with only its own part of the time in between`() {
        val evening = next(null, 1000, at(2, 20), at(2, 8))
        assertEquals(400, next(evening, 1800, at(3, 4), at(2, 8)).bytes)
        assertEquals(300, next(evening, 300, at(3, 9), at(3, 8)).bytes)
    }
}
