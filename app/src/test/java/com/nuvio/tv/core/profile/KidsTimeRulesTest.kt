package com.nuvio.tv.core.profile

import com.nuvio.tv.core.profile.KidsTimeRules.MINUTE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KidsTimeRulesTest {
    private val hour = 60
    private val both = KidsLimits(dailyMinutes = 60, bedFrom = 20 * hour, bedUntil = 7 * hour)

    @Test
    fun `bedtime runs past midnight until the morning`() {
        assertEquals(KidsTimeUp.BEDTIME, KidsTimeRules.timeUp(both, 0, 0, 20 * hour))
        assertEquals(KidsTimeUp.BEDTIME, KidsTimeRules.timeUp(both, 0, 0, 2 * hour))
        assertNull(KidsTimeRules.timeUp(both, 0, 0, 7 * hour))
        assertNull(KidsTimeRules.timeUp(both, 0, 0, 20 * hour - 1))
    }

    @Test
    fun `the daily limit ends it, and extra time opens it again`() {
        assertNull(KidsTimeRules.timeUp(both, 60 * MINUTE - 1, 0, 12 * hour))
        assertEquals(KidsTimeUp.LIMIT, KidsTimeRules.timeUp(both, 60 * MINUTE, 0, 12 * hour))
        assertNull(KidsTimeRules.timeUp(both, 60 * MINUTE, 1, 12 * hour))
        assertNull(KidsTimeRules.timeUp(both, 0, 1, 22 * hour))
    }

    @Test
    fun `what is left is the nearest end, or the extra time when that is longer`() {
        assertEquals(20 * MINUTE, KidsTimeRules.left(both, 40 * MINUTE, 0, 12 * hour))
        assertEquals(5 * MINUTE, KidsTimeRules.left(both, 0, 0, 20 * hour - 5))
        assertEquals(15 * MINUTE, KidsTimeRules.left(both, 60 * MINUTE, 15 * MINUTE, 12 * hour))
        assertNull(KidsTimeRules.left(KidsLimits(), 0, 0, 12 * hour))
    }

    @Test
    fun `notices come at ten minutes and at one`() {
        assertNull(KidsTimeRules.notice(10 * MINUTE + 1))
        assertEquals(10, KidsTimeRules.notice(10 * MINUTE))
        assertEquals(1, KidsTimeRules.notice(MINUTE))
    }
}
