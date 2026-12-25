package com.nuvio.tv.mobile.alerts

import org.json.JSONArray
import org.json.JSONObject

/** Where a [PhoneAlert] comes from. Each is planned on its own, so one that isn't loaded yet keeps its saved alerts. */
internal enum class AlertSource {
    /** "Remind me" on a show. */
    REMINDER,
    /** A new episode of a show with its bell on, found in the guide. */
    BELL,
    /** A followed team's game, or one with a reminder. */
    GAME
}

/** One notification to come: a show or a game about to start. */
internal data class PhoneAlert(
    /** The same show or game from two sources has the same id, and is notified once. */
    val id: String,
    val source: AlertSource,
    val title: String,
    val startMs: Long,
    val notifyAt: Long,
    /** What a tap opens (docs/LINKS.md). */
    val link: String,
    val channelName: String? = null,
    /** Games: the league and the teams in it, to tell whether it is still followed. */
    val leagueId: String = "",
    val teamIds: List<String> = emptyList()
) {
    companion object {
        fun encode(alerts: List<PhoneAlert>): String = JSONArray().apply {
            alerts.forEach { a ->
                put(JSONObject().put("id", a.id).put("src", a.source.name).put("t", a.title).put("s", a.startMs).put("n", a.notifyAt)
                    .put("l", a.link).put("c", a.channelName ?: "").put("lg", a.leagueId).put("tm", JSONArray(a.teamIds)))
            }
        }.toString()

        fun decode(raw: String?): List<PhoneAlert> = runCatching {
            val list = JSONArray(raw ?: return emptyList())
            (0 until list.length()).map { i ->
                val o = list.getJSONObject(i)
                val teams = o.getJSONArray("tm")
                PhoneAlert(
                    o.getString("id"), AlertSource.valueOf(o.getString("src")), o.getString("t"), o.getLong("s"), o.getLong("n"),
                    o.getString("l"), o.getString("c").ifEmpty { null }, o.getString("lg"), (0 until teams.length()).map { teams.getString(it) }
                )
            }
        }.getOrDefault(emptyList())
    }
}
