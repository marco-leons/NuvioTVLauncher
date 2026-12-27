package com.nuvio.tv.ui.screens.experimental

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ExperimentalChoice
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsDetailHeader
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.screens.settings.SettingsPickerOption
import com.nuvio.tv.ui.screens.settings.SettingsSingleChoiceDialog
import com.nuvio.tv.ui.screens.settings.SettingsStandaloneScaffold
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.screens.settings.SettingsVerticalScrollIndicators
import com.nuvio.tv.ui.screens.settings.settingsArrowRoom
import com.nuvio.tv.ui.theme.NuvioTheme

/** One part of the app's new features in Experimental › Settings: its [switches], then any other [rows] they need. */
class ExperimentalSection(
    @param:StringRes val title: Int,
    val switches: List<ExperimentalSwitch>,
    val rows: @Composable () -> Unit = {}
)

/** Every section of Experimental › Settings, in its order. Each part of the app keeps its own in a file beside its code. */
val EXPERIMENTAL_SECTIONS: List<ExperimentalSection> = listOf(HOME_EXPERIMENTS, HOME_ROW_EXPERIMENTS, APPS_EXPERIMENTS, PLAYER_EXPERIMENTS, NOTIFICATION_EXPERIMENTS, SCREENSAVER_EXPERIMENTS, PROFILE_EXPERIMENTS, TODAY_EXPERIMENTS, MUSIC_EXPERIMENTS, SMART_HOME_EXPERIMENTS, GAMING_EXPERIMENTS, WEB_EXPERIMENTS, VIDEO_EXPERIMENTS, LIBRARY_EXPERIMENTS, COMPUTER_EXPERIMENTS)

/** Experimental › Settings: every setting of the new features, by the part of the app they work in. */
@Composable
internal fun ExperimentalSettingsScreen(sections: List<ExperimentalSection> = EXPERIMENTAL_SECTIONS) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(150)
        runCatching { first.requestFocus() }
    }
    SettingsStandaloneScaffold(title = stringResource(R.string.experimental_nav_label), subtitle = stringResource(R.string.experimental_sub)) {
        SettingsDetailHeader(title = stringResource(R.string.experimental_nav_label), subtitle = stringResource(R.string.experimental_sub))
        Box(Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().settingsArrowRoom(listState),
                contentPadding = PaddingValues(bottom = NuvioTheme.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                itemsIndexed(sections) { at, section ->
                    SettingsGroupCard(title = stringResource(section.title)) {
                        section.switches.forEachIndexed { i, switch ->
                            val on by remember(switch) { switch.on(context) }.collectAsState()
                            SettingsToggleRow(
                                title = stringResource(switch.title),
                                subtitle = stringResource(switch.about),
                                checked = on,
                                onToggle = { switch.set(context, !on) },
                                modifier = if (at == 0 && i == 0) Modifier.focusRequester(first) else Modifier
                            )
                        }
                        section.rows()
                    }
                }
            }
            SettingsVerticalScrollIndicators(state = listState)
        }
    }
}

/** A row for [choice] that shows what is picked and opens the list to pick from. */
@Composable
internal fun <T> ExperimentalChoiceRow(choice: ExperimentalChoice<T>, label: @Composable (T) -> String) {
    val context = LocalContext.current
    val picked = choice.of(remember(choice) { choice.saved(context) }.collectAsState().value)
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(title = stringResource(choice.title), subtitle = stringResource(choice.about), value = label(picked), onClick = { open = true })
    if (open) SettingsSingleChoiceDialog(
        title = stringResource(choice.title),
        options = choice.options.map { SettingsPickerOption(it, label(it)) },
        selectedValue = picked,
        onOptionSelected = { choice.set(context, it); open = false },
        onDismiss = { open = false }
    )
}
