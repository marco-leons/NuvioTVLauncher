package com.nuvio.tv.mobile.alerts

import com.nuvio.tv.youtube.twitch.TwitchStream
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which Twitch channels are news. */
class TwitchAlertsTest {
    private val minute = 60_000L

    private fun stream(login: String, id: String) = TwitchStream(id, login, login, "Title", "Chess", "", 1, "")

    private fun news(seen: Map<String, TwitchAlerts.Seen>, now: Long, vararg live: TwitchStream) =
        TwitchAlerts.wentLive(seen, live.toList(), now).map { it.login }

    @Test fun `a channel is news once per stream`() {
        val seen = TwitchAlerts.seen(emptyMap(), listOf(stream("ann", "1")), 0)
        assertEquals(listOf("bob"), news(seen, 15 * minute, stream("ann", "1"), stream("bob", "2")))
        // The phone slept for hours: the same stream is still no news, the next one is.
        assertEquals(emptyList<String>(), news(seen, 600 * minute, stream("ann", "1")))
        assertEquals(listOf("ann"), news(seen, 600 * minute, stream("ann", "3")))
    }

    @Test fun `a stream that dropped for a moment is not news`() {
        val seen = TwitchAlerts.seen(emptyMap(), listOf(stream("ann", "1")), 0)
        assertEquals(emptyList<String>(), news(seen, 15 * minute, stream("ann", "2")))
    }

    @Test fun `who was live is kept for a while`() {
        val seen = TwitchAlerts.seen(emptyMap(), listOf(stream("ann", "1")), 0)
        val later = TwitchAlerts.seen(seen, listOf(stream("bob", "2")), 30 * minute)
        assertEquals(setOf("ann", "bob"), later.keys)
        assertEquals(setOf("bob"), TwitchAlerts.seen(later, emptyList(), 3 * 24 * 60 * minute + 1).keys)
    }
}
