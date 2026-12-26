package com.nuvio.tv.ui.screens.experimental

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.R
import com.nuvio.tv.core.smarthome.ALERTS_OVER_APPS

/** Experimental › Settings: the Smart Home page's alerts. Their topics are set up on the page itself. */
val SMART_HOME_EXPERIMENTS = ExperimentalSection(R.string.experimental_smart_home, listOf(ALERTS_OVER_APPS)) {
    val context = LocalContext.current
    val on by remember { ALERTS_OVER_APPS.on(context) }.collectAsState()
    AccessibilityServiceRow(on)
}
