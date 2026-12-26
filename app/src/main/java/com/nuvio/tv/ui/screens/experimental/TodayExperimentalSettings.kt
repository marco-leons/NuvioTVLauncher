package com.nuvio.tv.ui.screens.experimental

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.today.TodaySetup
import com.nuvio.tv.ui.screens.today.TodaySetupDialog
import com.nuvio.tv.ui.screens.today.rememberTodaySetup
import com.nuvio.tv.ui.screens.today.todaySetupValues

/** Experimental › Settings: what the Today page shows. */
val TODAY_EXPERIMENTS = ExperimentalSection(R.string.calendar_today, emptyList()) { TodayRows() }

@Composable
private fun TodayRows() {
    var open by remember { mutableStateOf<TodaySetup?>(null) }
    val values = todaySetupValues(rememberTodaySetup().settings())
    TodaySetup.entries.forEach { SettingsActionRow(title = stringResource(it.title), subtitle = stringResource(it.about), value = values[it], onClick = { open = it }) }
    open?.let { TodaySetupDialog(it) { open = null } }
}
