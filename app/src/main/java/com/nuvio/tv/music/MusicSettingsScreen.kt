package com.nuvio.tv.music

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.media.SleepTimer
import com.nuvio.tv.core.media.rememberSleepTimerMinutesLeft
import com.nuvio.tv.core.audio.SevenBandPreset
import com.nuvio.tv.radio.RadioBrowserApi
import com.nuvio.tv.radio.RadioCategory
import com.nuvio.tv.radio.RadioCountryPicker
import com.nuvio.tv.radio.RadioLibrary
import com.nuvio.tv.radio.RadioScrobble
import com.nuvio.tv.ui.components.SevenBandEqualizerFaders
import com.nuvio.tv.ui.screens.settings.PageChoice
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.screens.settings.SettingsSectionLabel
import com.nuvio.tv.ui.screens.settings.SettingsStandaloneScaffold
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.theme.NuvioTheme

/** The music player's shortcut to the settings that are also at Settings → nuTube & Music → Music. */
@Composable
internal fun MusicSettingsScreen(onClose: () -> Unit) {
    val firstFocus = remember { FocusRequester() }
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(windowInfo) {
        snapshotFlow { windowInfo.isWindowFocused }.collect { focused ->
            if (focused) {
                kotlinx.coroutines.delay(120)
                runCatching { firstFocus.requestFocus() }
            }
        }
    }
    BackHandler(onBack = onClose)

    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
        SettingsStandaloneScaffold(
            title = stringResource(R.string.music_settings_screen_title),
            subtitle = stringResource(R.string.settings_music_subtitle)
        ) {
            SettingsGroupCard(modifier = Modifier.fillMaxWidth().weight(1f)) {
                MusicSettingsList(firstFocus)
            }
        }
    }
}

/** Every Music setting, in sections: playback, sound, radio, downloads, the Music page's rows and the sleep timer. */
@Composable
internal fun ColumnScope.MusicSettingsList(initialFocusRequester: FocusRequester?) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        MusicSettings.init(context)
        MusicHomeRows.init(context)
        RadioLibrary.init(context)
    }
    Column(
        modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)
    ) {
        PlaybackRows(initialFocusRequester)
        SoundRows()
        RadioRows()
        DownloadRows()
        MusicPageRows()
        SleepTimerRow()
    }
}

@Composable
private fun PlaybackRows(initialFocusRequester: FocusRequester?) {
    val audioQuality by MusicSettings.audioQuality.collectAsState()
    val autoplay by MusicSettings.autoplay.collectAsState()
    val keepPlaying by MusicSettings.keepPlayingWhileBrowsing.collectAsState()
    val hideExplicit by MusicSettings.hideExplicit.collectAsState()
    val fadeSeconds by MusicSettings.fadeSeconds.collectAsState()
    val skipSilence by MusicSettings.skipSilence.collectAsState()

    SettingsSectionLabel(stringResource(R.string.music_mx_h_playback))
    PageChoice(
        label = stringResource(R.string.music_settings_audio_quality),
        description = audioQuality.detail,
        options = MusicAudioQuality.entries,
        selected = audioQuality,
        optionLabel = { it.label },
        onSelect = MusicPlayer::setAudioQuality,
        modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
    )
    SettingsToggleRow(
        title = stringResource(R.string.music_settings_autoplay),
        subtitle = stringResource(R.string.music_settings_detail_radio),
        checked = autoplay,
        onToggle = { MusicPlayer.setAutoplay(!autoplay) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.music_settings_keep_playing),
        subtitle = stringResource(R.string.music_settings_detail_keep_playing),
        checked = keepPlaying,
        onToggle = { MusicSettings.setKeepPlayingWhileBrowsing(!keepPlaying) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.music_settings_hide_explicit),
        subtitle = stringResource(R.string.music_settings_detail_hide_explicit),
        checked = hideExplicit,
        onToggle = { MusicPlayer.setHideExplicit(!hideExplicit) }
    )
    PageChoice(
        label = stringResource(R.string.music_settings_track_transition),
        description = stringResource(R.string.music_settings_detail_gapless),
        options = listOf(0, 2, 4),
        selected = fadeSeconds,
        optionLabel = { if (it == 0) stringResource(R.string.music_mx_gapless) else stringResource(R.string.music_mx_fade, it) },
        onSelect = MusicPlayer::setFadeSeconds
    )
    SettingsToggleRow(
        title = stringResource(R.string.music_settings_skip_silence),
        subtitle = stringResource(R.string.music_settings_detail_skip_silence),
        checked = skipSilence,
        onToggle = { MusicPlayer.setSkipSilence(!skipSilence) }
    )
}

@Composable
private fun SoundRows() {
    val playbackSpeed by MusicSettings.playbackSpeed.collectAsState()
    val equalizer by MusicSettings.equalizerProfile.collectAsState()
    val equalizerAvailable by MusicEqualizer.available.collectAsState()

    SettingsSectionLabel(stringResource(R.string.music_mx_h_sound))
    PageChoice(
        label = stringResource(R.string.music_settings_playback_speed),
        description = stringResource(R.string.music_settings_detail_lyrics_speed),
        options = listOf(0.75f, 1f, 1.25f, 1.5f, 2f),
        selected = playbackSpeed,
        optionLabel = { speedLabel(it) },
        onSelect = MusicPlayer::setPlaybackSpeed
    )
    PageChoice(
        label = stringResource(R.string.music_settings_equalizer),
        description = stringResource(if (equalizerAvailable) R.string.music_mx_eq_detail else R.string.music_settings_unsupported),
        options = SevenBandPreset.selectable,
        selected = equalizer.preset,
        optionLabel = { it.label },
        onSelect = MusicPlayer::setEqualizerPreset
    )
    if (equalizer.preset != SevenBandPreset.OFF) {
        SevenBandEqualizerFaders(
            gainsDb = equalizer.gainsDb,
            onBandChange = MusicPlayer::setEqualizerBand,
            accent = NuvioTheme.colors.Secondary,
            text = NuvioTheme.colors.TextPrimary,
            muted = NuvioTheme.colors.TextSecondary,
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md)
        )
        Text(
            text = stringResource(R.string.music_mx_eq_hint),
            color = NuvioTheme.colors.TextSecondary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.lg)
        )
    }
}

@Composable
private fun RadioRows() {
    val standard by RadioLibrary.standardCountry.collectAsState()
    val context = LocalContext.current
    val scrobbling by remember(context) { RadioScrobble.init(context); RadioScrobble.enabled }.collectAsState()
    var picking by remember { mutableStateOf(false) }

    SettingsSectionLabel(stringResource(R.string.settings_music_radio))
    SettingsToggleRow(
        title = stringResource(R.string.settings_radio_lastfm),
        subtitle = stringResource(R.string.settings_radio_lastfm_desc),
        checked = scrobbling,
        onToggle = { RadioScrobble.setEnabled(!scrobbling) }
    )
    SettingsActionRow(
        title = stringResource(R.string.settings_radio_country),
        subtitle = stringResource(R.string.settings_radio_country_desc),
        value = standard?.let(RadioLibrary::countryName) ?: stringResource(R.string.settings_radio_country_last),
        onClick = { picking = true }
    )
    if (standard != null) {
        SettingsActionRow(
            title = stringResource(R.string.settings_radio_country_clear),
            subtitle = stringResource(R.string.settings_radio_country_clear_desc),
            onClick = { RadioLibrary.setStandardCountry(null) }
        )
    }
    if (picking) {
        val countries by produceState(emptyList<RadioCategory>()) {
            value = runCatching { RadioBrowserApi.topCountries(limit = 250) }.getOrDefault(emptyList())
        }
        RadioCountryPicker(
            countries = countries,
            current = standard.orEmpty(),
            onPick = {
                RadioLibrary.setStandardCountry(it)
                picking = false
            },
            onDismiss = { picking = false }
        )
    }
}

@Composable
private fun DownloadRows() {
    val context = LocalContext.current
    val quality by MusicSettings.downloadQuality.collectAsState()
    val wifiOnly by MusicSettings.wifiOnlyDownloads.collectAsState()
    val folderUri by MusicSettings.downloadFolderUri.collectAsState()
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            // Keep access across restarts; the picker only grants it for this one pick.
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            MusicSettings.setDownloadFolderUri(uri.toString())
        }
    }

    SettingsSectionLabel(stringResource(R.string.music_mx_h_downloads))
    PageChoice(
        label = stringResource(R.string.music_settings_download_quality),
        description = stringResource(R.string.music_mx_quality_detail, quality.detail),
        options = MusicAudioQuality.entries,
        selected = quality,
        optionLabel = { it.label },
        onSelect = MusicSettings::setDownloadQuality
    )
    SettingsToggleRow(
        title = stringResource(R.string.music_settings_wifi_only),
        subtitle = stringResource(if (wifiOnly) R.string.music_settings_downloads_wait else R.string.music_settings_downloads_mobile),
        checked = wifiOnly,
        onToggle = { MusicSettings.setWifiOnlyDownloads(!wifiOnly) }
    )
    SettingsActionRow(
        title = stringResource(R.string.music_mx_folder_title),
        subtitle = stringResource(if (folderUri != null) R.string.music_mx_folder_on else R.string.music_mx_folder_off),
        onClick = { folderPicker.launch(null) }
    )
    if (folderUri != null) {
        SettingsActionRow(
            title = stringResource(R.string.music_mx_folder_stop),
            subtitle = stringResource(R.string.music_mx_folder_stop_detail),
            onClick = { MusicSettings.setDownloadFolderUri(null) }
        )
    }
}

/** Which rows the Music page shows, and in what order. */
@Composable
private fun MusicPageRows() {
    val rows by MusicHomeRows.config.collectAsState()

    SettingsSectionLabel(stringResource(R.string.settings_music_page_rows))
    SettingsToggleRow(
        title = stringResource(R.string.music_settings_pin_library),
        subtitle = stringResource(R.string.settings_music_pin_library_desc),
        checked = rows.pinLibrary,
        onToggle = { MusicHomeRows.setPinLibrary(!rows.pinLibrary) }
    )
    rows.order.forEachIndexed { index, row ->
        // Keyed, so the highlight goes along with a row that moves. Left and Right move it, OK hides or shows it.
        key(row) { SettingsActionRow(
            title = stringResource(row.labelRes),
            subtitle = stringResource(R.string.music_settings_home_rows_detail),
            value = if (row in rows.hidden) stringResource(R.string.music_settings_row_hidden)
            else stringResource(R.string.music_settings_row_position, index + 1, rows.order.size),
            onClick = { MusicHomeRows.toggleHidden(row) },
            modifier = Modifier.onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> { if (index > 0) MusicHomeRows.move(row, -1); index > 0 }
                    Key.DirectionRight -> { if (index < rows.order.lastIndex) MusicHomeRows.move(row, 1); true }
                    else -> false
                }
            }
        ) }
    }
    SettingsActionRow(
        title = stringResource(R.string.settings_music_reset_rows),
        subtitle = stringResource(R.string.music_settings_reset_rows_detail),
        onClick = MusicHomeRows::reset
    )
}

@Composable
private fun SleepTimerRow() {
    val context = LocalContext.current
    val timer by SleepTimer.running(context).collectAsState()

    SettingsSectionLabel(stringResource(R.string.music_mx_h_timer))
    PageChoice(
        label = stringResource(R.string.music_settings_sleep_timer),
        description = rememberSleepTimerMinutesLeft()
            ?.let { stringResource(R.string.music_settings_pauses_in, stringResource(R.string.music_mx_timer_minutes, it)) }
            ?: stringResource(R.string.music_settings_pauses_after),
        options = listOf(null) + SleepTimer.OPTIONS,
        selected = timer?.minutes,
        optionLabel = { if (it == null) stringResource(R.string.music_mx_off) else stringResource(R.string.music_mx_timer_minutes, it) },
        onSelect = { SleepTimer.set(context, it) }
    )
}

private fun speedLabel(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"
