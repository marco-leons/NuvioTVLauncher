package com.nuvio.tv.launcher

import androidx.navigation.NavHostController
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.ui.screens.settings.SettingsSearchJump
import com.nuvio.tv.ui.screens.settings.SettingsSearchResult
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A page asking Settings to open on one of its own sections (the OneTube page's gear goes to Settings → OneTube).
 * SettingsScreen takes the request when it composes and clears it.
 */
internal object SettingsCategoryLaunch {
    val pending = MutableStateFlow<SettingsCategory?>(null)

    /** The setting on the [pending] page to land on, when one was asked for. */
    var pendingJump: SettingsSearchJump? = null
        private set

    /** Asks for the page [result] is on, and the setting itself when it isn't the whole page. */
    fun request(result: SettingsSearchResult) {
        pendingJump = result.destination?.let { SettingsSearchJump(it, result.title) }
        pending.value = result.category
    }

    fun clear() { pendingJump = null; pending.value = null }

    private const val OPENED_OVER = "settings_opened_over_page"

    /**
     * Opens Settings on top of the page you're on (OneTube's gear, Home's Launcher settings), so Back returns to it.
     * Marked, so leaving for another section takes it off that page again: see [leaveSettingsOpenedOverPage].
     */
    fun openOver(navController: NavHostController, category: SettingsCategory?) {
        if (category != null) pending.value = category
        navController.navigate(Screen.Settings.route) { launchSingleTop = true }
        navController.currentBackStackEntry?.savedStateHandle?.set(OPENED_OVER, true)
    }

    /**
     * Before the side menu switches section: Settings opened over a page is closed first, so the page keeps its own
     * place. Otherwise coming back to OneTube (or Home) later reopened Settings, as part of where you'd left it.
     */
    fun leaveSettingsOpenedOverPage(navController: NavHostController) {
        val entry = navController.currentBackStackEntry ?: return
        if (entry.destination.route == Screen.Settings.route && entry.savedStateHandle.get<Boolean>(OPENED_OVER) == true) {
            navController.popBackStack()
        }
    }
}
