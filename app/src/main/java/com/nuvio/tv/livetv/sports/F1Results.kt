package com.nuvio.tv.livetv.sports

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.today.TodayHttp
import com.nuvio.tv.core.today.forUrl
import com.nuvio.tv.launcher.ExperimentalSwitch
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

val F1_RESULTS = ExperimentalSwitch("video_f1_results", R.string.video_f1, R.string.video_f1_sub)

/** One driver's race. [time]: the winner's own time, the gap to it for the others, or why there is none ("DNF"). */
data class F1Finish(val position: Int?, val driver: String, val team: String, val time: String, val grid: Int?, val stops: Int, val tyres: List<String>)
data class F1Lap(val driver: String, val lap: Int, val seconds: Double)
data class F1Stop(val driver: String, val lap: Int, val seconds: Double)

/** A finished race, or a sprint ([name]) of the same weekend. */
data class F1Race(val name: String, val finishes: List<F1Finish>, val laps: List<F1Lap>, val stops: List<F1Stop>)

/** Results of past Formula 1 races from OpenF1: free for sessions that are over, from 2023 on. Its live data is paid, so it isn't asked for. */
internal class F1Results(private val pauseMs: Long = PAUSE_MS, private val ask: suspend (String) -> String) {
    /** The race of the weekend around [startMs], and its sprint. Throws when OpenF1 doesn't answer. */
    suspend fun of(startMs: Long): List<F1Race> {
        val from = Instant.ofEpochMilli(startMs - WEEKEND_MS)
        val to = Instant.ofEpochMilli(startMs + DAY_MS)
        val sessions = list("sessions?session_type=Race&date_start>=$from&date_start<=$to")
        return sessions.sortedByDescending { it.optString("date_start") }.mapNotNull { race(it) }
    }

    private suspend fun race(session: JSONObject): F1Race? {
        val at = "session_key=${session.getInt("session_key")}"
        val results = list("session_result?$at").ifEmpty { return null }
        return race(
            session.optString("session_name"), results, list("drivers?$at"), list("starting_grid?meeting_key=${session.getInt("meeting_key")}"),
            list("stints?$at"), list("pit?$at"), list("laps?$at"), session.getInt("session_key")
        )
    }

    /** One question at a time, with a pause: OpenF1 takes only a few in a second. An empty answer comes as "not found". */
    private suspend fun list(question: String): List<JSONObject> {
        delay(pauseMs)
        val (what, filter) = question.split('?', limit = 2)
        val safe = filter.split('&').joinToString("&") { part -> part.replace(Regex("(>=|<=|=)(.*)")) { it.groupValues[1].replace("<", "%3C").replace(">", "%3E") + it.groupValues[2].forUrl() } }
        val answer = try {
            ask("https://api.openf1.org/v1/$what?$safe")
        } catch (e: TodayHttp.Refused) {
            if (e.code == 404) return emptyList() else throw e
        }
        return JSONArray(answer).let { all -> (0 until all.length()).map { all.getJSONObject(it) } }
    }

    companion object {
        private const val PAUSE_MS = 400L
        private const val DAY_MS = 24 * 3_600_000L
        private const val WEEKEND_MS = 4 * DAY_MS
        private const val SHOWN = 5

        internal fun race(
            name: String, results: List<JSONObject>, drivers: List<JSONObject>, grid: List<JSONObject>, stints: List<JSONObject>, pits: List<JSONObject>, laps: List<JSONObject>, sessionKey: Int
        ): F1Race {
            val people = drivers.associateBy { it.optInt("driver_number") }
            fun driver(one: JSONObject) = one.optInt("driver_number").let { number -> people[number]?.optString("full_name")?.let(::nameCase)?.ifBlank { null } ?: "#$number" }
            // A sprint weekend has two grids. One of a race is kept under its own session or under the qualifying before it.
            val grids = grid.groupBy { it.optInt("session_key") }
            val places = (grids[sessionKey] ?: grids.filterKeys { it < sessionKey }.maxByOrNull { it.key }?.value).orEmpty().associate { it.optInt("driver_number") to it.optInt("position") }
            val finishes = results.map { one ->
                val number = one.optInt("driver_number")
                F1Finish(
                    position = one.optInt("position").takeIf { it > 0 }, driver = driver(one), team = people[number]?.optString("team_name").orEmpty(), time = time(one),
                    grid = places[number], stops = pits.count { it.optInt("driver_number") == number },
                    tyres = stints.filter { it.optInt("driver_number") == number }.sortedBy { it.optInt("stint_number") }.map { it.optString("compound").take(1) }.filter { it.isNotBlank() }
                )
            }.sortedBy { it.position ?: Int.MAX_VALUE }
            return F1Race(
                name = name, finishes = finishes,
                laps = laps.filter { it.seconds("lap_duration") != null }.groupBy { it.optInt("driver_number") }.values.map { own -> own.minBy { it.seconds("lap_duration")!! } }
                    .map { F1Lap(driver(it), it.optInt("lap_number"), it.seconds("lap_duration")!!) }.sortedBy { it.seconds }.take(SHOWN),
                stops = pits.mapNotNull { pit -> pit.seconds("stop_duration")?.let { F1Stop(driver(pit), pit.optInt("lap_number"), it) } }.sortedBy { it.seconds }.take(SHOWN)
            )
        }

        private fun time(one: JSONObject): String = when {
            one.optBoolean("dsq") -> "DSQ"
            one.optBoolean("dns") -> "DNS"
            one.optBoolean("dnf") -> "DNF"
            one.optInt("position") == 1 -> one.seconds("duration")?.let(::lapTime).orEmpty()
            else -> one.seconds("gap_to_leader")?.let { String.format(Locale.ROOT, "+%.3f", it) } ?: one.opt("gap_to_leader")?.takeIf { it is String }?.toString().orEmpty()
        }

        private fun JSONObject.seconds(key: String): Double? = (opt(key) as? Number)?.toDouble()?.takeIf { it > 0 }

        /** "Max VERSTAPPEN" as "Max Verstappen". */
        internal fun nameCase(name: String): String =
            name.split(' ').joinToString(" ") { word -> if (word.length > 1 && word == word.uppercase()) word.lowercase().replaceFirstChar { it.uppercase() } else word }

        /** 81.327 as "1:21.327", 5400.5 as "1:30:00.500". */
        internal fun lapTime(seconds: Double): String {
            val ms = Math.round(seconds * 1000)
            val (h, m, s) = Triple(ms / 3_600_000, ms / 60_000 % 60, ms % 60_000 / 1000.0)
            return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%06.3f", h, m, s) else String.format(Locale.ROOT, "%d:%06.3f", m, s)
        }

        private val known = ConcurrentHashMap<Long, List<F1Race>>()

        /** The results for [ev]'s weekend, kept while the app runs once there are any. Null when there is no answer. */
        suspend fun of(context: Context, ev: SportsEvent): List<F1Race>? = known[ev.startMs] ?: runCatching {
            val http = EntryPointAccessors.fromApplication(context.applicationContext, F1EntryPoint::class.java).http()
            F1Results { http.text(it) }.of(ev.startMs)
        }.getOrNull()?.also { if (it.isNotEmpty()) known[ev.startMs] = it }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface F1EntryPoint {
    fun http(): TodayHttp
}
