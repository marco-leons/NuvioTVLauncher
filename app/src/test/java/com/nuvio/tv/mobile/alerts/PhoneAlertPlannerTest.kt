package com.nuvio.tv.mobile.alerts

import com.nuvio.tv.livetv.calendar.CalendarEntry
import com.nuvio.tv.livetv.calendar.CalendarFollow
import com.nuvio.tv.livetv.calendar.CalendarGuideHit
import com.nuvio.tv.livetv.calendar.CalendarKind
import com.nuvio.tv.livetv.calendar.CalendarReason
import com.nuvio.tv.livetv.model.Reminder
import com.nuvio.tv.livetv.sports.FollowedTeam
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.Side
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.SportsReminder
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.TeamInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Which shows and games a phone is notified about, and when. */
class PhoneAlertPlannerTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val minute = 60_000L
    private val follows = SportsFollows(teams = listOf(FollowedTeam("football/nfl", "8", "Lions", "DET", null, null)))

    private fun game(id: String, team: String, start: Long, state: GameState = GameState.PRE) = SportsEvent(
        id, "football/nfl", start, true, state, "Game $id", null, null,
        side(team), side("other")
    )

    private fun side(id: String) = Side(TeamInfo("football/nfl", id, id, id, id, null, null, null, null), null, null, winner = false, home = false)

    private fun games(events: List<SportsEvent>, saved: List<PhoneAlert> = emptyList(), f: SportsFollows = follows, s: SportsSettings = SportsSettings()) =
        PhoneAlertPlanner.games(events, saved, f, s, now)

    @Test fun `a reminder is said five minutes before, or at the start when that is past`() {
        val planned = PhoneAlertPlanner.reminders(
            listOf(Reminder("a", "One", "Later", now + hour), Reminder("b", "Two", "Soon", now + 2 * minute), Reminder("c", "Three", "Past", now - minute)), now
        )
        assertEquals(listOf(now + hour - 5 * minute, now + 2 * minute), planned.map { it.notifyAt })
    }

    @Test fun `an episode with its bell on and a reminder for it are one notification`() {
        val hit = CalendarGuideHit("ch 1", "One", null, now + hour, now + 2 * hour, "Show")
        fun entry(key: String, reason: CalendarReason) = CalendarEntry(
            key, CalendarKind.EPISODE, key, "series", "Show", null, null, day = LocalDate.now(), reasons = setOf(reason), guide = hit
        )
        val bells = PhoneAlertPlanner.bells(listOf(entry("bell", CalendarReason.BELL), entry("watching", CalendarReason.WATCHING)), emptyList(), now) { it.guide }
        assertEquals(1, bells.size)
        assertEquals("nuvio://livetv/channel/ch%201", bells[0].link)
        assertEquals(PhoneAlertPlanner.reminders(listOf(Reminder("ch 1", "One", "Show", now + hour)), now)[0].id, bells[0].id)
    }

    @Test fun `a movie airing with its bell on is planned`() {
        val movie = CalendarFollow("tt1", CalendarFollow.TYPE_AIRING, "Movie", channelKey = "m", channelName = "Films", startMs = now + hour)
        assertEquals(listOf("Movie"), PhoneAlertPlanner.bells(emptyList(), listOf(movie), now) { null }.map { it.title })
    }

    @Test fun `only followed teams' games are planned, as early as Sports settings say`() {
        val planned = games(listOf(game("1", "8", now + hour), game("2", "9", now + hour)), s = SportsSettings(remindMinutes = 30))
        assertEquals(listOf("Game 1"), planned.map { it.title })
        assertEquals(now + hour - 30 * minute, planned[0].notifyAt)
    }

    @Test fun `a picked game is planned with the reminders for teams off, also when it isn't in the feed`() {
        val f = follows.copy(reminders = listOf(SportsReminder("2", "Picked", now + hour), SportsReminder("3", "Not in the feed", now + 2 * hour)))
        val planned = games(listOf(game("1", "8", now + hour), game("2", "9", now + hour)), f = f, s = SportsSettings(remindMyTeams = false))
        assertEquals(listOf("Game 2", "Not in the feed"), planned.map { it.title })
    }

    @Test fun `a game that moved gets its new time, and one that is off goes`() {
        val saved = games(listOf(game("1", "8", now + hour), game("2", "8", now + hour)))
        val planned = games(listOf(game("1", "8", now + 3 * hour), game("2", "8", now + hour, GameState.OFF)), saved)
        assertEquals(listOf(now + 3 * hour), planned.map { it.startMs })
    }

    @Test fun `a saved game stays while its league isn't read, until the team is unfollowed`() {
        val saved = games(listOf(game("1", "8", now + hour)))
        assertEquals(saved, games(emptyList(), saved))
        assertTrue(games(emptyList(), saved, SportsFollows()).isEmpty())
    }

    @Test fun `nothing for sports that are off, or more than eight days ahead`() {
        assertTrue(games(listOf(game("1", "8", now + hour)), s = SportsSettings(showInSidebar = false)).isEmpty())
        assertTrue(games(listOf(game("1", "8", now + 9 * 24 * hour))).isEmpty())
    }

    @Test fun `the plan reads back the way it was saved`() {
        val plan = games(listOf(game("1", "8", now + hour))) + PhoneAlertPlanner.reminders(listOf(Reminder("a", "One", "Show", now + hour)), now)
        assertEquals(plan, PhoneAlert.decode(PhoneAlert.encode(plan)))
        assertTrue(PhoneAlert.decode("broken").isEmpty())
    }
}
