package com.nuvio.tv.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.nuvio.tv.launcher.ExperimentalPage
import com.nuvio.tv.livetv.calendar.hasPage
import com.nuvio.tv.livetv.sports.SportsLaunch
import com.nuvio.tv.ui.screens.appstore.AppStoreScreen
import com.nuvio.tv.ui.screens.experimental.ExperimentalSettingsScreen
import com.nuvio.tv.ui.screens.gaming.GamingScreen
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import com.nuvio.tv.ui.screens.smarthome.SmartHomeScreen
import com.nuvio.tv.ui.screens.today.TodayScreen
import com.nuvio.tv.ui.screens.web.WebScreen
import com.nuvio.tv.ui.screens.web.webSite
import com.nuvio.tv.ui.screens.web.webSiteRoute
import com.nuvio.tv.ui.theme.SettingsTheme

/** Experimental's pages ([ExperimentalPage]) that are built. They sit beside the side menu, and Back opens it. */
internal fun NavGraphBuilder.experimentalPages(navController: NavHostController) {
    ExperimentalPage.built.forEach { page ->
        rootComposable(page.route, PAGE_START_MARGIN) { ExperimentalPageContent(page, navController) }
    }
    webSite(navController)
}

/** What is on [page]. */
@Composable
private fun ExperimentalPageContent(page: ExperimentalPage, navController: NavHostController) {
    val today = stringResource(ExperimentalPage.TODAY.label)
    when (page) {
        ExperimentalPage.SETTINGS -> SettingsTheme {
            SettingsLockGate(onCancel = { navController.popBackStack() }) { ExperimentalSettingsScreen() }
        }
        ExperimentalPage.APP_STORE -> SettingsLockGate(onCancel = { navController.popBackStack() }) { AppStoreScreen(onCancel = { navController.popBackStack() }) }
        ExperimentalPage.TODAY -> TodayScreen(
            onShow = { entry ->
                val game = entry.eventId
                when {
                    game != null -> {
                        SportsLaunch.openEvent(game, SportsLaunch.Origin(page.route, today))
                        navController.navigate(Screen.Sports.route) {
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                    hasPage(entry) -> navController.navigate(
                        Screen.Detail.createRoute(
                            entry.contentId, entry.type, entry.addonBaseUrl,
                            entryEpisodeFocus = DetailEntryEpisodeFocus.fromRouteArgs(null, entry.season?.toString(), entry.episode?.toString())
                        )
                    )
                }
            },
            onTitle = { navController.navigate(Screen.Detail.createRoute(it.id, it.apiType)) },
            onAllSettings = { navController.navigate(ExperimentalPage.SETTINGS.route) { launchSingleTop = true } }
        )
        ExperimentalPage.SMART_HOME -> SmartHomeScreen()
        ExperimentalPage.WEB -> WebScreen(onOpen = { navController.navigate(webSiteRoute(it)) }, onLeave = { navController.popBackStack() })
        ExperimentalPage.GAMING -> GamingScreen(onAllSettings = { navController.navigate(ExperimentalPage.SETTINGS.route) { launchSingleTop = true } })
    }
}
