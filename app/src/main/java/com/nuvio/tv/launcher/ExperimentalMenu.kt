package com.nuvio.tv.launcher

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shop
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.R
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.experimental.EXPERIMENTAL_SECTIONS

/** The side menu's Experimental entry. Not a page: it opens a menu of its own. The start of its pages' routes. */
internal const val EXPERIMENTAL_ROUTE = "experimental"

/**
 * The pages in Experimental's menu, in its order. What is on each is in ui/navigation/ExperimentalNavGraph.kt: draw a
 * page there and set [isBuilt] here to put it in the menu. Until then it shows nowhere.
 */
enum class ExperimentalPage(val route: String, @param:StringRes val label: Int, val icon: ImageVector, private val isBuilt: Boolean = false) {
    TODAY("$EXPERIMENTAL_ROUTE/today", R.string.calendar_today, Icons.Default.WbSunny, isBuilt = true),
    SMART_HOME("$EXPERIMENTAL_ROUTE/smart_home", R.string.experimental_smart_home, Icons.Default.Lightbulb, isBuilt = true),
    WEB("$EXPERIMENTAL_ROUTE/web", R.string.cloud_library_type_web, Icons.Default.Language, isBuilt = true),
    GAMING("$EXPERIMENTAL_ROUTE/gaming", R.string.nutube_tab_gaming, Icons.Default.SportsEsports, isBuilt = true),
    APP_STORE("$EXPERIMENTAL_ROUTE/app_store", R.string.experimental_app_store, Icons.Default.Shop, isBuilt = AppFeaturePolicy.inAppUpdatesEnabled),
    /** In the menu once a feature has a section in [EXPERIMENTAL_SECTIONS]. */
    SETTINGS("$EXPERIMENTAL_ROUTE/settings", R.string.nav_settings, Icons.Default.Settings, isBuilt = EXPERIMENTAL_SECTIONS.isNotEmpty());

    companion object {
        val built: List<ExperimentalPage> = entries.filter { it.isBuilt }
        val routes: Set<String> = built.map { it.route }.toSet()
    }
}

/**
 * Experimental's menu as the side menu draws it: the row that goes back, then its pages. Empty while there are none.
 * That row has the entry's own route, so it stays the same button: the classic menu closes when the highlight is lost.
 */
@Composable
internal fun rememberExperimentalMenu(): List<DrawerItem> {
    val title = stringResource(R.string.experimental_nav_label)
    val names = ExperimentalPage.built.map { stringResource(it.label) }
    return remember(title, names) { experimentalMenu(title, ExperimentalPage.built.zip(names)) }
}

internal fun experimentalMenu(title: String, pages: List<Pair<ExperimentalPage, String>>): List<DrawerItem> =
    if (pages.isEmpty()) emptyList()
    else listOf(DrawerItem(EXPERIMENTAL_ROUTE, title, icon = Icons.AutoMirrored.Filled.ArrowBack, isGroup = true, groupOpen = true)) +
        pages.map { (page, name) -> DrawerItem(page.route, name, icon = page.icon, isChild = true) }

/**
 * Keeps the highlight in the side menu when an entry's own menu takes its place: on that menu's page that is open
 * ([selectedRoute]) or its first one, and back on the entry when it goes. Returns the entry the highlight belongs on.
 */
@Composable
internal fun sidebarGroupFocus(items: List<DrawerItem>, selectedRoute: String?, requesters: Map<String, FocusRequester>, menuOpen: Boolean): String? {
    val showing = items.any { it.isGroup && it.groupOpen }
    val wasShowing = remember { booleanArrayOf(false) } // Since the side menu opened
    if (showing) wasShowing[0] = true else if (!menuOpen) wasShowing[0] = false
    val changed = wasShowing[0]
    val target = when {
        showing -> items.firstOrNull { it.route == selectedRoute } ?: items.firstOrNull { it.isChild }
        changed -> items.firstOrNull { it.isGroup }
        else -> null
    }?.route ?: selectedRoute
    LaunchedEffect(showing, changed) {
        if (!changed) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        runCatching { requesters[target]?.requestFocus() }
    }
    return target
}

/** Leaves an entry's own menu: the highlight goes to its top row first, which becomes the entry again ([rememberExperimentalMenu]). */
internal fun leaveSidebarGroup(items: List<DrawerItem>, requesters: Map<String, FocusRequester>, toggle: () -> Unit) {
    runCatching { requesters[items.firstOrNull { it.groupOpen }?.route]?.requestFocus() }
    toggle()
}

/** Whether Discover has its entry in the side menu, also while Experimental's menu is in its place. */
@Composable
internal fun rememberDiscoverInMenu(items: List<DrawerItem>): Boolean {
    val last = remember { booleanArrayOf(false) }
    if (items.none { it.groupOpen }) last[0] = items.any { it.route == Screen.Discover.route }
    return last[0]
}
