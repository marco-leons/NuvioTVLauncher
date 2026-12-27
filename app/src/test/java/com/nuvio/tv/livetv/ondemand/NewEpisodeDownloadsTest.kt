package com.nuvio.tv.livetv.ondemand

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.player.LowQualityGroups
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.livetv.calendar.CalendarEntry
import com.nuvio.tv.livetv.calendar.CalendarKind
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class NewEpisodeDownloadsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val today = LocalDate.of(2026, 3, 10)
    private val now = 1_000_000_000L

    private fun episode(number: Int, day: LocalDate = today, show: String = "tt1", airMs: Long? = null, last: Int? = null, watched: Boolean = false) = CalendarEntry(
        key = "$show$number", kind = CalendarKind.EPISODE, contentId = show, type = "series", title = "Show", poster = null, background = null,
        season = 2, episode = number, lastEpisode = last, airMs = airMs, day = day, watched = watched
    )

    private fun due(vararg entries: CalendarEntry, since: LocalDate = today.minusDays(3)) =
        NewEpisodeDownloads.dueEpisodes(entries.toList(), mapOf("tt1" to since), now, today).map { it.videoId }

    @Test
    fun `only episodes of picked shows that are out and not seen, from the day of picking`() {
        assertEquals(listOf("tt1:2:3", "tt1:2:4"), due(episode(4), episode(3, today.minusDays(2)), episode(2, today.minusDays(5)), episode(5, today.plusDays(1))))
        assertEquals(emptyList<String>(), due(episode(1, show = "tt2"), episode(1, watched = true), episode(1, airMs = now + 1)))
        assertEquals(listOf("tt1:2:1"), due(episode(1, airMs = now)))
        // A link nobody has after a week is let go.
        assertEquals(emptyList<String>(), due(episode(1, today.minusDays(8)), since = today.minusDays(60)))
    }

    @Test
    fun `a season that comes out at once is downloaded whole`() {
        assertEquals(listOf("tt1:2:1", "tt1:2:2", "tt1:2:3"), due(episode(1, last = 3)))
    }

    @Test
    fun `asking again takes longer each time`() {
        assertEquals(listOf(1L, 2L, 4L, 8L, 12L, 12L), (1..6).map { NewEpisodeDownloads.waitAfter(it) / 3_600_000 })
    }

    @Test
    fun `the best link that fits on the drive`() {
        fun link(name: String, gb: Int) = Stream(
            name = "Addon", title = name, description = null, url = "https://example.com/$name", ytId = null, infoHash = null, fileIdx = null, externalUrl = null,
            behaviorHints = StreamBehaviorHints(null, null, null, null, filename = name, videoSize = gb * 1_000_000_000L), addonName = "Addon", addonLogo = null
        )
        val big = link("Show.S02E03.2160p.WEB-DL.HEVC-FLUX.mkv", 9)
        val small = link("Show.S02E03.1080p.WEB-DL.H.264-FLUX.mkv", 3)
        fun pick(free: Long?) = NewEpisodeDownloads.bestToSave(listOf(small, big), null, LowQualityGroups.PUSH_DOWN, free)
        assertEquals(small, pick(6_000_000_000))
        assertNull(pick(4_000_000_000))
        assertEquals(small, NewEpisodeDownloads.bestToSave(listOf(small), null, LowQualityGroups.PUSH_DOWN, null))
    }

    @Test
    fun `each profile picks its own, and what was done isn't done again`() {
        NewEpisodeShows.set(context, 1, "tt1", true, today)
        assertEquals(mapOf("tt1" to today), NewEpisodeShows.picked(context, 1).value)
        assertEquals(emptyMap<String, LocalDate>(), NewEpisodeShows.picked(context, 2).value)
        NewEpisodeShows.markDone(context, 1, "tt1:2:3", emptySet())
        NewEpisodeShows.markDone(context, 1, "tt1:2:4", setOf("tt1:2:4"))
        assertEquals(setOf("tt1:2:4"), NewEpisodeShows.done(context, 1))
        NewEpisodeShows.set(context, 1, "tt1", false)
        assertEquals(emptyMap<String, LocalDate>(), NewEpisodeShows.picked(context, 1).value)
    }

    @Test
    fun `a removed profile takes its shows with it`() {
        NewEpisodeShows.set(context, 3, "tt1", true, today)
        NewEpisodeShows.markDone(context, 3, "tt1:2:3", emptySet())
        NewEpisodeShows.forget(context, 3)
        assertEquals(emptyMap<String, LocalDate>(), NewEpisodeShows.picked(context, 3).value)
        assertEquals(emptySet<String>(), NewEpisodeShows.done(context, 3))
    }
}
