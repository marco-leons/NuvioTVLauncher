package com.nuvio.tv.core.today

import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** A stop, or an address. [id] is a stop's in the timetables. [area]: the town, to tell two of the same name apart. */
@Serializable
data class Spot(val name: String, val lat: Double, val lon: Double, val id: String? = null, val area: String? = null)

/** How long the drive is on a quiet road, and when that was looked up. */
@Serializable
data class Drive(val minutes: Int, val km: Int, val at: Long)

enum class Vehicle { TRAIN, METRO, TRAM, BUS, FERRY, OTHER }

/** [at] is when it really leaves, [late] by how many minutes. [live]: that is known, not only the timetable. */
data class Departure(val line: String, val to: String, val vehicle: Vehicle, val at: Instant, val late: Int, val live: Boolean, val platform: String?, val cancelled: Boolean)

/**
 * Stops, addresses and departures from Transitous, which volunteers run for open source apps: ask it only while someone is
 * looking. The drive comes from OpenStreetMap Germany's route planner, once for each place, as it knows no traffic.
 */
@Singleton
class Travel @Inject constructor(private val http: TodayHttp) {
    /** What is called [text], nearest to [near] first. */
    suspend fun find(text: String, stops: Boolean, near: Pair<Double, Double>?): List<Spot> {
        val bias = near?.let { "&place=${it.first},${it.second}" }.orEmpty()
        val kind = if (stops) "&type=STOP" else ""
        return spots(JSONArray(http.text("$TRANSITOUS/v1/geocode?text=${text.trim().forUrl()}&language=${Locale.getDefault().language}$bias$kind")))
    }

    suspend fun departures(stop: Spot, count: Int): List<Departure> =
        departures(JSONObject(http.text("$TRANSITOUS/v5/stoptimes?stopId=${stop.id.orEmpty().forUrl()}&center=${stop.lat},${stop.lon}&radius=$STOP_METRES&n=$count&language=${Locale.getDefault().language}")))

    suspend fun drive(from: Spot, to: Spot, now: Long): Drive? =
        drive(JSONObject(http.text("https://routing.openstreetmap.de/routed-car/route/v1/driving/${from.lon},${from.lat};${to.lon},${to.lat}?overview=false")), now)

    companion object {
        private const val TRANSITOUS = "https://api.transitous.org/api"
        /** Finds the stop by its place when the timetables gave it another id. */
        private const val STOP_METRES = 100

        internal fun spots(answer: JSONArray): List<Spot> = (0 until answer.length()).map { answer.getJSONObject(it) }.map { match ->
            val areas = match.optJSONArray("areas")
            val town = (0 until (areas?.length() ?: 0)).map { areas!!.getJSONObject(it) }.firstOrNull { it.optBoolean("default") }?.optString("name")
            val stop = match.optString("type") == "STOP"
            val house = if (stop) null else match.text("houseNumber")
            val name = match.getString("name").let { if (house == null || house in it) it else "$it $house" }
            Spot(name, match.getDouble("lat"), match.getDouble("lon"), if (stop) match.text("id") else null, town?.takeIf { it.isNotBlank() && it != name })
        }.distinctBy { it.name to it.area }

        internal fun departures(answer: JSONObject): List<Departure> {
            val times = answer.getJSONArray("stopTimes")
            return (0 until times.length()).map { times.getJSONObject(it) }.mapNotNull { one ->
                val place = one.getJSONObject("place")
                val at = place.time("departure") ?: return@mapNotNull null
                if (one.optString("pickupDropoffType") == "NOT_ALLOWED" && !one.optBoolean("cancelled")) return@mapNotNull null
                val planned = place.time("scheduledDeparture") ?: at
                Departure(
                    line = one.text("displayName") ?: one.text("routeShortName").orEmpty(), to = one.optString("headsign"),
                    vehicle = when (one.optString("mode")) {
                        "HIGHSPEED_RAIL", "LONG_DISTANCE", "NIGHT_RAIL", "REGIONAL_FAST_RAIL", "REGIONAL_RAIL", "SUBURBAN", "RAIL", "METRO" -> Vehicle.TRAIN
                        "SUBWAY" -> Vehicle.METRO
                        "TRAM" -> Vehicle.TRAM
                        "BUS", "COACH" -> Vehicle.BUS
                        "FERRY" -> Vehicle.FERRY
                        else -> Vehicle.OTHER
                    },
                    at = at, late = ((at.epochSecond - planned.epochSecond) / 60).toInt().coerceAtLeast(0), live = one.optBoolean("realTime"),
                    platform = place.text("track") ?: place.text("scheduledTrack"), cancelled = one.optBoolean("cancelled") || one.optBoolean("tripCancelled")
                )
            }.sortedBy { it.at }
        }

        internal fun drive(answer: JSONObject, now: Long): Drive? {
            val route = answer.optJSONArray("routes")?.optJSONObject(0) ?: return null
            return Drive(Math.round(route.getDouble("duration") / 60).toInt().coerceAtLeast(1), Math.round(route.getDouble("distance") / 1000).toInt(), now)
        }

        private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).ifBlank { null }
        private fun JSONObject.time(key: String): Instant? = text(key)?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
    }
}
