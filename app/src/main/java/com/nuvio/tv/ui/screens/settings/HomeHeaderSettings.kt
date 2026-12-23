package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.media.NowPlayingPin
import com.nuvio.tv.launcher.LauncherNowPlayingSettings
import com.nuvio.tv.ui.screens.home.HomeSize
import com.nuvio.tv.ui.screens.home.HomeWeather
import com.nuvio.tv.ui.screens.home.LauncherClockFormat
import com.nuvio.tv.ui.screens.home.LauncherClockVisibility
import com.nuvio.tv.ui.screens.home.rememberHiddenClockSpots
import kotlinx.coroutines.launch

/** Settings → Home → Header → Home Size: how big Home and its text are. */
@Composable
internal fun HomeSizeSection() {
    val context = LocalContext.current
    val size = HomeSize.remembered()
    SliderSettingsItem(
        title = stringResource(R.string.launcher_settings_interface_size),
        subtitle = stringResource(R.string.launcher_settings_interface_size_desc),
        values = HomeSize.INTERFACE_OPTIONS,
        selected = size.interfacePercent,
        valueText = stringResource(R.string.launcher_settings_percent, size.interfacePercent),
        onValueChange = { HomeSize.set(context, size.copy(interfacePercent = it)) }
    )
    SliderSettingsItem(
        title = stringResource(R.string.launcher_settings_text_size),
        subtitle = stringResource(R.string.launcher_settings_text_size_desc),
        values = HomeSize.TEXT_OPTIONS,
        selected = size.textPercent,
        valueText = stringResource(R.string.launcher_settings_percent, size.textPercent),
        onValueChange = { HomeSize.set(context, size.copy(textPercent = it)) }
    )
}

/** Settings → Home → Header → Clock & Weather: what shows on Home, 12/24-hour, °C/°F and where the weather is for. */
@Composable
internal fun HomeClockWeatherSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clockMode by LauncherClockFormat.mode.collectAsState()
    var units by remember { mutableStateOf(HomeWeather.units(context)) }
    var city by remember { mutableStateOf(HomeWeather.city(context)) }
    var typingCity by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var notFound by remember { mutableStateOf(false) }

    ClockSpotToggles(
        Triple(LauncherClockVisibility.Spot.HOME_CLOCK, R.string.launcher_settings_show_home_clock, R.string.launcher_settings_show_home_clock_desc),
        Triple(LauncherClockVisibility.Spot.HOME_WEATHER, R.string.launcher_settings_show_home_weather, R.string.launcher_settings_show_home_weather_desc)
    )
    PageChoice(
        label = stringResource(R.string.launcher_settings_clock_format),
        icon = Icons.Default.Schedule,
        description = stringResource(R.string.launcher_settings_clock_format_desc),
        options = LauncherClockFormat.Mode.entries,
        selected = clockMode ?: LauncherClockFormat.get(context),
        optionLabel = {
            stringResource(
                when (it) {
                    LauncherClockFormat.Mode.AUTO -> R.string.launcher_settings_clock_auto
                    LauncherClockFormat.Mode.H12 -> R.string.launcher_settings_clock_12
                    LauncherClockFormat.Mode.H24 -> R.string.launcher_settings_clock_24
                }
            )
        },
        onSelect = { LauncherClockFormat.set(context, it) }
    )
    PageChoice(
        label = stringResource(R.string.launcher_settings_weather_units),
        icon = Icons.Default.Cloud,
        description = stringResource(R.string.launcher_settings_weather_units_desc),
        options = listOf("auto", "c", "f"),
        selected = units,
        optionLabel = {
            stringResource(
                when (it) {
                    "c" -> R.string.launcher_settings_weather_celsius
                    "f" -> R.string.launcher_settings_weather_fahrenheit
                    else -> R.string.launcher_settings_clock_auto
                }
            )
        },
        onSelect = {
            units = it
            HomeWeather.setUnits(context, it)
            scope.launch { HomeWeather.refresh(context) }
        }
    )
    if (!typingCity) {
        PageRow(
            label = stringResource(R.string.launcher_settings_weather_location),
            icon = Icons.Default.LocationOn,
            description = if (notFound) stringResource(R.string.launcher_settings_weather_city_not_found)
            else stringResource(R.string.launcher_settings_weather_location_desc),
            value = city ?: stringResource(R.string.launcher_settings_clock_auto),
            onClick = {
                typed = city.orEmpty()
                typingCity = true
            }
        )
    } else {
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            runCatching { focus.requestFocus() }
            keyboard?.show()
        }
        // Back puts the box away without changing anything.
        BackHandler { typingCity = false }
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            singleLine = true,
            label = { Text(stringResource(R.string.launcher_settings_weather_city_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                keyboard?.hide()
                typingCity = false
                scope.launch {
                    notFound = !HomeWeather.setCity(context, typed)
                    city = HomeWeather.city(context)
                }
            }),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedTextColor = NuvioTheme.colors.TextPrimary,
                unfocusedTextColor = NuvioTheme.colors.TextPrimary,
                cursorColor = NuvioTheme.colors.TextPrimary,
                focusedBorderColor = NuvioTheme.colors.TextPrimary,
                unfocusedBorderColor = NuvioTheme.colors.TextSecondary,
                focusedLabelColor = NuvioTheme.colors.TextPrimary,
                unfocusedLabelColor = NuvioTheme.colors.TextSecondary
            ),
            modifier = Modifier.fillMaxWidth().focusRequester(focus)
        )
    }
}

/** The clock and weather in Ambient Mode, on its page. */
@Composable
internal fun AmbientClockSection() = ClockSpotToggles(
    Triple(LauncherClockVisibility.Spot.AMBIENT_CLOCK, R.string.launcher_settings_show_ambient_clock, R.string.launcher_settings_show_ambient_clock_desc),
    Triple(LauncherClockVisibility.Spot.AMBIENT_WEATHER, R.string.launcher_settings_show_ambient_weather, R.string.launcher_settings_show_ambient_weather_desc)
)

@Composable
private fun ClockSpotToggles(vararg spots: Triple<LauncherClockVisibility.Spot, Int, Int>) {
    val hidden = rememberHiddenClockSpots()
    val context = LocalContext.current
    spots.forEach { (spot, label, description) ->
        SettingsToggleRow(
            title = stringResource(label),
            subtitle = stringResource(description),
            checked = spot !in hidden,
            onToggle = { LauncherClockVisibility.setShown(context, spot, spot in hidden) }
        )
    }
}

/** Settings → Home → Header → Now Playing: the cards in Home's top bar. */
@Composable
internal fun HomeNowPlayingSection() {
    val context = LocalContext.current
    val nowPlayingCard by remember { LauncherNowPlayingSettings.cardOnHome(context) }.collectAsState()
    val resumeAfterVideo by remember { LauncherNowPlayingSettings.resumeAfterVideo(context) }.collectAsState()
    val pinHours by remember { LauncherNowPlayingSettings.pinHours(context) }.collectAsState()
    val sportsScores by remember { com.nuvio.tv.ui.screens.home.HomeSportsScores.enabled(context) }.collectAsState()

    SettingsToggleRow(
        title = stringResource(R.string.launcher_settings_now_playing_card),
        subtitle = stringResource(R.string.launcher_settings_now_playing_card_desc),
        checked = nowPlayingCard,
        onToggle = { LauncherNowPlayingSettings.setCardOnHome(context, !nowPlayingCard) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.launcher_settings_resume_after_video),
        subtitle = stringResource(R.string.launcher_settings_resume_after_video_desc),
        checked = resumeAfterVideo,
        onToggle = { LauncherNowPlayingSettings.setResumeAfterVideo(context, !resumeAfterVideo) }
    )
    PageChoice(
        label = stringResource(R.string.launcher_settings_pin_hours),
        icon = Icons.Default.PushPin,
        description = stringResource(R.string.launcher_settings_pin_hours_desc),
        options = NowPlayingPin.HOURS,
        selected = pinHours,
        optionLabel = {
            if (it == NowPlayingPin.UNTIL_UNPINNED) stringResource(R.string.launcher_settings_pin_until_unpinned)
            else pluralStringResource(R.plurals.launcher_settings_pin_hours_value, it, it)
        },
        onSelect = { LauncherNowPlayingSettings.setPinHours(context, it) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.launcher_settings_sports_scores),
        subtitle = stringResource(R.string.launcher_settings_sports_scores_desc),
        checked = sportsScores,
        onToggle = { com.nuvio.tv.ui.screens.home.HomeSportsScores.setEnabled(context, !sportsScores) }
    )
}
