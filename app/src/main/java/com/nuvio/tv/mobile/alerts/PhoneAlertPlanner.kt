package com.nuvio.tv.mobile.alerts

import com.nuvio.tv.livetv.calendar.CalendarEntry
import com.nuvio.tv.livetv.calendar.CalendarFollow
import com.nuvio.tv.livetv.calendar.CalendarGuideHit
import com.nuvio.tv.livetv.calendar.CalendarKind
import com.nuvio.tv.livetv.calendar.CalendarReason
import com.nuvio.tv.livetv.model.ChannelPlacement
import com.nuvio.tv.livetv.model.Reminder
import com.nuvio.tv.livetv.sports.EventSource
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.remindsOf
import java.net.URLEncoder

/** Works out which notifications are to come. Only what starts within [AHEAD_MS]. */
internal object PhoneAlertPlanner {
    const val AHEAD_MS = 8 * 24 * 3_600_000L
    /** Shows are announced this long before they start (games: Sports settings' own time). */
    const val SHOW_LEAD_MS = 5 * 60_000L

    fun reminders(list: List<Reminder>, now: Long): List<PhoneAlert> =
        list.mapNotNull { show(AlertSource.REMINDER, it.title, it.channelKey, it.channelName, it.startMs, now) }

    /** [hit]: the channel to use for an episode, the way the Calendar picks it. */
    fun bells(entries: List<CalendarEntry>, follows: List<CalendarFollow>, now: Long, hit: (CalendarEntry) -> CalendarGuideHit?): List<PhoneAlert> {
        val episodes = entries.filter { it.kind == CalendarKind.EPISODE && CalendarReason.BELL in it.reasons && !it.watched }
            .mapNotNull { e -> hit(e)?.let { show(AlertSource.BELL, e.title, it.channelKey, it.channelName, it.startMs, now) } }
        val movies = follows.filter { it.isAiring }
            .mapNotNull { f -> show(AlertSource.BELL, f.name, f.channelKey.orEmpty(), f.channelName.orEmpty(), f.startMs, now) }
        return episodes + movies
    }

    /**
     * The games to announce, from [events] and from [saved] (games planned earlier whose league hasn't been read this time:
     * kept as long as they are still followed). A game that moved gets its new time; one that is off is dropped.
     */
    fun games(events: List<SportsEvent>, saved: List<PhoneAlert>, follows: SportsFollows, settings: SportsSettings, now: Long): List<PhoneAlert> {
        if (!settings.showInSidebar) return emptyList()
        val lead = settings.remindMinutes.coerceAtLeast(0) * 60_000L
        val picked = follows.reminders.associateBy { it.eventId }
        fun followed(leagueId: String, teamIds: List<String>) = settings.remindMyTeams && follows.remindsOf(leagueId, teamIds)
        val seen = HashSet<String>()
        val out = ArrayList<PhoneAlert>()
        for (ev in events) {
            if (!seen.add(ev.id) || ev.state != GameState.PRE || !ev.hasTime) continue
            val teams = ev.sides.map { it.team.id }
            if (ev.id in picked || (ev.source != EventSource.GUIDE && followed(ev.leagueId, teams))) {
                game(ev.id, ev.title, ev.startMs, ev.leagueId, teams, lead, now)?.let(out::add)
            }
        }
        for (old in saved) {
            val id = old.id.removePrefix(GAME)
            if (old.source == AlertSource.GAME && id !in seen && (id in picked || followed(old.leagueId, old.teamIds))) {
                seen += id
                game(id, old.title, old.startMs, old.leagueId, old.teamIds, lead, now)?.let(out::add)
            }
        }
        picked.values.filter { it.eventId !in seen }.forEach { r -> game(r.eventId, r.title, r.startMs, "", emptyList(), lead, now)?.let(out::add) }
        return out
    }

    private fun show(source: AlertSource, title: String, channelKey: String, channelName: String, startMs: Long, now: Long): PhoneAlert? {
        if (channelKey.isEmpty() || startMs !in now..(now + AHEAD_MS)) return null
        // A copy of a channel in another group is the same show.
        return PhoneAlert("show|${ChannelPlacement.baseKeyOf(channelKey)}|$startMs", source, title, startMs, notifyAt(startMs, SHOW_LEAD_MS, now),
            "nuvio://livetv/channel/" + encode(channelKey), channelName.ifBlank { null })
    }

    private fun game(eventId: String, title: String, startMs: Long, leagueId: String, teamIds: List<String>, lead: Long, now: Long): PhoneAlert? {
        if (startMs !in now..(now + AHEAD_MS)) return null
        return PhoneAlert(GAME + eventId, AlertSource.GAME, title, startMs, notifyAt(startMs, lead, now),
            "nuvio://livetv/game/" + encode(eventId), leagueId = leagueId, teamIds = teamIds)
    }

    /** Set when it is already nearly time: said at the start, not the moment the reminder is set. */
    private fun notifyAt(startMs: Long, lead: Long, now: Long): Long = (startMs - lead).takeIf { it > now } ?: startMs

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    private const val GAME = "game|"
}
