package com.nuvio.tv.core.today

import android.content.Context
import com.nuvio.tv.ui.screens.home.HomeWeather
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/** The weather at one hour. [code] as Open-Meteo numbers it (WMO), [rain] the chance of it in percent. */
data class WeatherHour(val at: LocalDateTime, val degrees: Int, val code: Int, val rain: Int, val day: Boolean)

data class WeatherDay(val date: LocalDate, val code: Int, val high: Int, val low: Int, val rain: Int, val sunrise: LocalDateTime?, val sunset: LocalDateTime?)

/** [wind] is in [windUnit]. [hours] start now and run for a day. */
data class Forecast(
    val degrees: Int, val feels: Int, val code: Int, val day: Boolean, val humidity: Int, val wind: Int, val windUnit: String,
    val hours: List<WeatherHour>, val days: List<WeatherDay>
)

enum class Pollen(val key: String) { ALDER("alder_pollen"), BIRCH("birch_pollen"), GRASS("grass_pollen"), MUGWORT("mugwort_pollen"), OLIVE("olive_pollen"), RAGWEED("ragweed_pollen") }

/** How clean the air is, best first, on Europe's scale or the one of the United States. */
enum class AirLevel { GOOD, FAIR, MODERATE, POOR, VERY_POOR, EXTREMELY_POOR }

/** [pollen] in grains per cubic metre, most first: only what is in the air, and only measured in Europe. */
data class Air(val index: Int, val level: AirLevel, val fineDust: Int?, val uv: Int?, val pollen: List<Pair<Pollen, Int>>)

/** The forecast and the air where the TV is ([HomeWeather.place]), from Open-Meteo. */
@Singleton
class TodayWeather @Inject constructor(@ApplicationContext private val context: Context, private val http: TodayHttp) {
    suspend fun forecast(): Forecast {
        val place = HomeWeather.place(context)
        val units = if (place.fahrenheit) "&temperature_unit=fahrenheit&wind_speed_unit=mph" else ""
        return forecast(
            JSONObject(
                http.text(
                    "https://api.open-meteo.com/v1/forecast?latitude=${place.lat}&longitude=${place.lon}&timezone=auto&forecast_days=7$units" +
                        "&current=temperature_2m,apparent_temperature,relative_humidity_2m,is_day,weather_code,wind_speed_10m" +
                        "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
                        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset"
                )
            )
        )
    }

    suspend fun air(): Air? {
        val place = HomeWeather.place(context)
        val answer = http.text(
            "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=${place.lat}&longitude=${place.lon}&timezone=auto" +
                "&current=european_aqi,us_aqi,pm2_5,uv_index," + Pollen.entries.joinToString(",") { it.key }
        )
        return air(JSONObject(answer), american = place.country == "US")
    }

    companion object {
        private const val HOURS = 24

        internal fun forecast(answer: JSONObject): Forecast {
            val now = answer.getJSONObject("current")
            val hourly = answer.getJSONObject("hourly")
            val daily = answer.getJSONObject("daily")
            val from = LocalDateTime.parse(now.getString("time")).withMinute(0)
            val times = hourly.getJSONArray("time")
            val hours = (0 until times.length()).mapNotNull { i ->
                val at = LocalDateTime.parse(times.getString(i))
                if (at < from) null else WeatherHour(
                    at, hourly.whole("temperature_2m", i) ?: return@mapNotNull null, hourly.whole("weather_code", i) ?: 0,
                    hourly.whole("precipitation_probability", i) ?: 0, hourly.whole("is_day", i) != 0
                )
            }.take(HOURS)
            val dates = daily.getJSONArray("time")
            val days = (0 until dates.length()).mapNotNull { i ->
                WeatherDay(
                    LocalDate.parse(dates.getString(i)), daily.whole("weather_code", i) ?: 0,
                    daily.whole("temperature_2m_max", i) ?: return@mapNotNull null, daily.whole("temperature_2m_min", i) ?: return@mapNotNull null,
                    daily.whole("precipitation_probability_max", i) ?: 0, daily.time("sunrise", i), daily.time("sunset", i)
                )
            }
            return Forecast(
                now.whole("temperature_2m") ?: 0, now.whole("apparent_temperature") ?: 0, now.optInt("weather_code"), now.optInt("is_day", 1) == 1,
                now.optInt("relative_humidity_2m"), now.whole("wind_speed_10m") ?: 0,
                answer.optJSONObject("current_units")?.optString("wind_speed_10m").orEmpty().let { if (it == "mp/h") "mph" else it.ifBlank { "km/h" } }, hours, days
            )
        }

        /** Null where nobody measures the air. */
        internal fun air(answer: JSONObject, american: Boolean): Air? {
            val now = answer.optJSONObject("current") ?: return null
            val index = now.whole(if (american) "us_aqi" else "european_aqi") ?: return null
            val steps = if (american) listOf(50, 100, 150, 200, 300) else listOf(20, 40, 60, 80, 100)
            val level = AirLevel.entries[steps.indexOfFirst { index <= it }.let { if (it < 0) steps.size else it }]
            val pollen = Pollen.entries.mapNotNull { kind -> now.whole(kind.key)?.takeIf { it > 0 }?.let { kind to it } }.sortedByDescending { it.second }
            return Air(index, level, now.whole("pm2_5"), now.whole("uv_index"), pollen)
        }

        private fun JSONObject.whole(key: String): Int? = optDouble(key).takeIf { it.isFinite() }?.let { Math.round(it).toInt() }
        private fun JSONObject.whole(key: String, at: Int): Int? = optJSONArray(key)?.optDouble(at)?.takeIf { it.isFinite() }?.let { Math.round(it).toInt() }
        private fun JSONObject.time(key: String, at: Int): LocalDateTime? = (opt(key) as? JSONArray)?.optString(at)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
    }
}
