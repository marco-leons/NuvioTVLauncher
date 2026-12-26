package com.nuvio.tv.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.nuvio.tv.launcher.ExperimentalPage
import com.nuvio.tv.ui.screens.appstore.AppStoreScreen
import com.nuvio.tv.ui.screens.experimental.ExperimentalSettingsScreen
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import com.nuvio.tv.ui.theme.SettingsTheme

/** Experimental's pages ([ExperimentalPage]) that are built. They sit beside the side menu, and Back opens it. */
internal fun NavGraphBuilder.experimentalPages(navController: NavHostController) {
    ExperimentalPage.built.forEach { page ->
        rootComposable(page.route, PAGE_START_MARGIN) { ExperimentalPageContent(page, navController) }
    }
}

/** What is on [page]. */
@Composable
private fun ExperimentalPageContent(page: ExperimentalPage, navController: NavHostController) {
    when (page) {
        ExperimentalPage.SETTINGS -> SettingsTheme {
            SettingsLockGate(onCancel = { navController.popBackStack() }) { ExperimentalSettingsScreen() }
        }
        ExperimentalPage.APP_STORE -> SettingsLockGate(onCancel = { navController.popBackStack() }) { AppStoreScreen(onCancel = { navController.popBackStack() }) }
        // Not built yet, so never opened.
        ExperimentalPage.TODAY, ExperimentalPage.SMART_HOME, ExperimentalPage.WEB, ExperimentalPage.GAMING -> Unit
    }
}
