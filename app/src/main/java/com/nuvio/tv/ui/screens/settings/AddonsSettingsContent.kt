package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Power
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R

/** Settings → Sources → Addons & Plugins: opens the page of each. */
@Composable
internal fun AddonsSettingsContent(
    onNavigateToAddons: () -> Unit,
    onNavigateToPlugins: () -> Unit,
    showPlugins: Boolean,
    initialFocusRequester: FocusRequester?
) {
    // Back from a page returns to the row that opened it.
    var cameFromPlugins by rememberSaveable { mutableStateOf(false) }
    val focusPlugins = showPlugins && cameFromPlugins
    val entry = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_addons_plugins),
            subtitle = stringResource(R.string.settings_addons_plugins_subtitle)
        )
        SettingsGroupCard(modifier = Modifier.fillMaxWidth()) {
            SettingsActionRow(
                title = stringResource(R.string.addon_title),
                subtitle = stringResource(R.string.settings_content_discovery_addons_list_subtitle),
                onClick = {
                    cameFromPlugins = false
                    onNavigateToAddons()
                },
                leadingIcon = Icons.Default.Extension,
                modifier = if (focusPlugins) Modifier else entry
            )
            if (showPlugins) {
                SettingsActionRow(
                    title = stringResource(R.string.plugin_title),
                    subtitle = stringResource(R.string.settings_content_discovery_plugins_subtitle),
                    onClick = {
                        cameFromPlugins = true
                        onNavigateToPlugins()
                    },
                    leadingIcon = Icons.Default.Power,
                    modifier = if (focusPlugins) entry else Modifier
                )
            }
        }
    }
}
