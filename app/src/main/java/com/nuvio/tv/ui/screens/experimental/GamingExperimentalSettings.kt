package com.nuvio.tv.ui.screens.experimental

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.gaming.GamingChoices
import com.nuvio.tv.core.gaming.GamingParts
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.gaming.GamingMenu
import com.nuvio.tv.ui.screens.gaming.megabytes
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Experimental › Settings: the Gaming page. What a TV can't download has no settings either. */
val GAMING_EXPERIMENTS = ExperimentalSection(
    R.string.nutube_tab_gaming, if (GamingParts.supported) listOf(GamingChoices.hdr, GamingChoices.surround) else emptyList()
) { GamingRows() }

@Composable
private fun GamingRows() {
    if (GamingParts.supported) {
        ExperimentalChoiceRow(GamingChoices.picture) { it.label }
        ExperimentalChoiceRow(GamingChoices.speed) { if (it == 0) stringResource(R.string.gaming_pc_speed_auto) else stringResource(R.string.gaming_pc_speed_mbps, it) }
        ExperimentalChoiceRow(GamingChoices.retro) { stringResource(it.label) }
    }
    ExperimentalChoiceRow(GamingChoices.puzzles) { stringResource(it.label) }
    if (GamingParts.supported) PartsRow()
}

/** What the page has downloaded, and removes it. */
@Composable
private fun PartsRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val changes by GamingParts.changed.collectAsState()
    val used by produceState(0L, changes) { value = withContext(Dispatchers.IO) { GamingParts.used(context) } }
    var asking by remember { mutableStateOf(false) }
    if (used > 0) SettingsActionRow(title = stringResource(R.string.gaming_parts_remove), subtitle = stringResource(R.string.gaming_parts_remove_sub), value = megabytes(used), onClick = { asking = true })
    if (asking) GamingMenu(stringResource(R.string.gaming_parts_remove), stringResource(R.string.gaming_parts_remove_sub), { asking = false }) { first ->
        NuvioMenuRow(stringResource(R.string.action_cancel), { asking = false }, Modifier.focusRequester(first))
        NuvioMenuRow(stringResource(R.string.action_delete), { asking = false; scope.launch(Dispatchers.IO) { GamingParts.delete(context) } })
    }
}
