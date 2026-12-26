package com.nuvio.tv.ui.screens.today

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.today.Air
import com.nuvio.tv.core.today.AirLevel
import com.nuvio.tv.core.today.Forecast
import com.nuvio.tv.core.today.Pollen
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.screens.ambient.SkyWeather
import com.nuvio.tv.ui.screens.ambient.skyWeather
import com.nuvio.tv.ui.screens.home.weatherIcon
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.format.TextStyle
import java.util.Locale

/** The weather now, over the day and for the week, the air, and the rain on a [map]. */
@Composable
internal fun WeatherTab(state: TodayState, onAgain: () -> Unit, map: @Composable (Modifier) -> Unit) = LookedPage(state.forecast, onAgain) { forecast ->
    val gap = NuvioTheme.spacing.md
    if (rememberIsMobileView()) Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = gap, bottom = NuvioTheme.spacing.xxxl), verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        NowPanel(forecast, Modifier.fillMaxWidth())
        AirPanel(state.air, Modifier.fillMaxWidth())
        HoursPanel(forecast, PHONE_HOURS)
        DaysPanel(forecast)
        Radar(state, Modifier.fillMaxWidth().aspectRatio(1f), map)
        Credit(stringResource(R.string.today_weather_credit))
    } else Row(Modifier.fillMaxSize().padding(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = gap), horizontalArrangement = Arrangement.spacedBy(gap)) {
        Column(Modifier.weight(WIDE).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gap)) {
                NowPanel(forecast, Modifier.weight(1f).fillMaxHeight())
                AirPanel(state.air, Modifier.weight(1f).fillMaxHeight())
            }
            HoursPanel(forecast, TV_HOURS)
            DaysPanel(forecast)
            Credit(stringResource(R.string.today_weather_credit))
        }
        Radar(state, Modifier.weight(1f).fillMaxHeight(), map)
    }
}

@Composable
private fun Radar(state: TodayState, modifier: Modifier, map: @Composable (Modifier) -> Unit) = Column(modifier, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
    Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) {
        if (state.radar.value != null) map(Modifier.fillMaxSize())
        else if (state.radar.failed) SmallLine(stringResource(R.string.today_failed)) else LoadingIndicator()
    }
    Credit(stringResource(R.string.today_radar_credit))
}

@Composable
private fun NowPanel(forecast: Forecast, modifier: Modifier) = TodayPanel(stringResource(R.string.home_top_bar_weather), modifier) {
    WeatherNow(forecast)
    SmallLine(stringResource(R.string.today_feels, forecast.feels) + " · " + stringResource(R.string.today_humidity, forecast.humidity))
    SmallLine(stringResource(R.string.today_wind, forecast.wind, forecast.windUnit))
    forecast.days.firstOrNull()?.let { day -> if (day.sunrise != null && day.sunset != null) SmallLine(stringResource(R.string.today_sun, clock(day.sunrise), clock(day.sunset))) }
}

/** The icon, the temperature and the kind of weather ([sky] false leaves that out, where there is no room). */
@Composable
internal fun WeatherNow(forecast: Forecast, sky: Boolean = true) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
    Icon(weatherIcon(forecast.code, forecast.day), contentDescription = null, tint = NuvioTheme.colors.Secondary, modifier = Modifier.size(NuvioTheme.spacing.xxl))
    Line(stringResource(R.string.today_degrees, forecast.degrees), style = MaterialTheme.typography.headlineMedium)
    if (sky) Line(stringResource(skyName(forecast.code)), Modifier.weight(1f), MaterialTheme.typography.titleMedium)
}

@Composable
private fun AirPanel(looked: Looked<Air>, modifier: Modifier) = TodayPanel(stringResource(R.string.today_air), modifier) {
    val air = looked.value
    if (air == null) {
        if (looked.failed) SmallLine(stringResource(R.string.today_failed)) else LoadingIndicator(size = NuvioTheme.spacing.xl)
        return@TodayPanel
    }
    Line(stringResource(R.string.today_air_index, stringResource(airName(air.level)), air.index), style = MaterialTheme.typography.titleMedium)
    val more = listOfNotNull(air.fineDust?.let { stringResource(R.string.today_fine_dust, it) }, air.uv?.let { stringResource(R.string.today_uv, it) })
    if (more.isNotEmpty()) SmallLine(more.joinToString(" · "))
    PollenLine(air, lines = 2)
}

/** Which pollen is in the air, most first. It is only measured in Europe. */
@Composable
internal fun PollenLine(air: Air, lines: Int = 1) {
    if (air.pollen.isNotEmpty()) SmallLine(stringResource(R.string.today_pollen, air.pollen.map { (kind, grains) -> stringResource(pollenName(kind)) + " " + grains }.joinToString()), lines = lines)
}

@Composable
private fun HoursPanel(forecast: Forecast, count: Int) = TodayPanel(stringResource(R.string.today_next_hours), Modifier.fillMaxWidth()) {
    val step = (forecast.hours.size / count).coerceAtLeast(1)
    Row(Modifier.fillMaxWidth()) {
        forecast.hours.filterIndexed { i, _ -> i % step == 0 }.take(count).forEach { hour ->
            Cell(hourName(hour.at), hour.code, hour.day, stringResource(R.string.today_degrees, hour.degrees), null, hour.rain, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DaysPanel(forecast: Forecast) = TodayPanel(stringResource(R.string.iptv_calendar_view_week), Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth()) {
        forecast.days.forEach { day ->
            Cell(
                day.date.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault()), day.code, day = true,
                stringResource(R.string.today_degrees, day.high), stringResource(R.string.today_degrees, day.low), day.rain, Modifier.weight(1f)
            )
        }
    }
}

/** An hour or a day: its name, the sky, how warm (and how cold at night), and the chance of rain. */
@Composable
private fun Cell(name: String, code: Int, day: Boolean, degrees: String, low: String?, rain: Int, modifier: Modifier) =
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)) {
        Line(name, style = MaterialTheme.typography.labelSmall, color = NuvioTheme.colors.TextSecondary)
        Icon(weatherIcon(code, day), contentDescription = stringResource(skyName(code)), tint = NuvioTheme.colors.TextPrimary, modifier = Modifier.size(NuvioTheme.spacing.xl))
        Line(degrees, style = MaterialTheme.typography.labelMedium)
        if (low != null) Line(low, style = MaterialTheme.typography.labelMedium, color = NuvioTheme.colors.TextSecondary)
        Line(stringResource(R.string.today_percent, rain), style = MaterialTheme.typography.labelSmall, color = if (rain >= WET) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextTertiary)
    }

@StringRes
internal fun skyName(code: Int): Int = if (code >= THUNDER) R.string.today_sky_thunder else when (skyWeather(code)) {
    SkyWeather.CLEAR -> R.string.today_sky_clear
    SkyWeather.PARTLY -> R.string.today_sky_partly
    SkyWeather.OVERCAST -> R.string.today_sky_cloudy
    SkyWeather.FOG -> R.string.today_sky_fog
    SkyWeather.RAIN -> R.string.today_sky_rain
    SkyWeather.SNOW -> R.string.today_sky_snow
}

@StringRes
internal fun airName(level: AirLevel): Int = when (level) {
    AirLevel.GOOD -> R.string.today_air_good
    AirLevel.FAIR -> R.string.today_air_fair
    AirLevel.MODERATE -> R.string.today_air_moderate
    AirLevel.POOR -> R.string.today_air_poor
    AirLevel.VERY_POOR -> R.string.today_air_very_poor
    AirLevel.EXTREMELY_POOR -> R.string.today_air_extremely_poor
}

@StringRes
private fun pollenName(kind: Pollen): Int = when (kind) {
    Pollen.ALDER -> R.string.today_pollen_alder
    Pollen.BIRCH -> R.string.today_pollen_birch
    Pollen.GRASS -> R.string.today_pollen_grass
    Pollen.MUGWORT -> R.string.today_pollen_mugwort
    Pollen.OLIVE -> R.string.today_pollen_olive
    Pollen.RAGWEED -> R.string.today_pollen_ragweed
}

/** How much wider the forecast is than the map beside it. */
private const val WIDE = 1.6f
private const val TV_HOURS = 8
private const val PHONE_HOURS = 6
private const val WET = 50
private const val THUNDER = 95
