package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.launcher.launcherApps
import com.nuvio.tv.livetv.ui.TextInputDialog
import com.nuvio.tv.ui.components.NuvioMenuHeading
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.ui.screens.settings.SettingsNote
import com.nuvio.tv.ui.screens.settings.SettingsSearchResult
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.screens.settings.findSettings
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus

/** Where Edit Panel is: its list of pages, one page's settings, or what a search found. */
@Stable
internal class GearPanelEditorState {
    var page by mutableStateOf<SettingsCategory?>(null)
    var query by mutableStateOf("")
    /** Picking the panel's pinned apps. */
    var choosingApps by mutableStateOf(false)
    /** Picking the apps whose notifications the panel lists. */
    var choosingNotifications by mutableStateOf(false)
    /** The key of the row that opened something, which gets the highlight back. */
    var lastOpened: String? = null

    /** Back: up one level, or false when it's already at the top. */
    fun back(): Boolean = when {
        choosingApps -> { choosingApps = false; true }
        choosingNotifications -> { choosingNotifications = false; true }
        page != null -> { page = null; true }
        query.isNotEmpty() -> { query = ""; true }
        else -> false
    }
}

/** The gear panel's Edit Panel: switch on any of its own tiles, a whole settings page or a single setting. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun GearPanelEditor(
    state: GearPanelEditorState,
    modifier: Modifier = Modifier,
    shortcuts: List<GearShortcut> = rememberGearShortcuts(),
    settings: GearPanelSettings? = rememberGearPanelSettings()
) {
    val context = LocalContext.current
    val tiles = GearPanelTiles.tiles(context).collectAsState().value.orEmpty()
    // The bell on Home and the list in the panel stand in for each other (Settings has the same switch).
    val listsNotifications = LauncherClockVisibility.Spot.NOTIFICATIONS_BUTTON in rememberHiddenClockSpots()
    val topList = rememberLazyListState()
    val focus = remember { FocusRequester() }
    var typing by remember { mutableStateOf(false) }

    val page = settings?.pages?.firstOrNull { it.category == state.page }
    // Settings that arrive late only matter for the page to go back to; otherwise they'd pull the focus up to Search.
    val listReady = settings != null || state.lastOpened == null
    LaunchedEffect(page?.category, state.query, listReady, state.choosingApps, state.choosingNotifications) {
        // A page opens on its first row; back in the list, on the page that was open.
        repeat(20) {
            withFrameNanos { }
            if (focus.tryRequestFocus()) return@LaunchedEffect
        }
    }

    fun LazyListScope.settingRows(results: List<SettingsSearchResult>, focusFirst: Boolean, subtitle: (SettingsSearchResult) -> String) {
        items(results, key = { it.gearTileId }) { result ->
            SettingsToggleRow(
                title = result.title,
                subtitle = subtitle(result),
                checked = result.gearTileId in tiles,
                onToggle = { GearPanelTiles.toggle(context, result.gearTileId) },
                modifier = if (focusFirst && result == results.first()) Modifier.focusRequester(focus) else Modifier
            )
        }
    }

    Column(modifier.fillMaxSize().padding(NuvioTheme.spacing.lg), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        Text(
            when {
                state.choosingApps -> stringResource(R.string.gear_panel_choose_apps)
                state.choosingNotifications -> stringResource(R.string.gear_panel_choose_notifications)
                else -> page?.title ?: stringResource(R.string.gear_panel_edit)
            },
            style = MaterialTheme.typography.headlineSmall,
            color = NuvioTheme.colors.TextPrimary
        )
        Text(
            stringResource(
                when {
                    state.choosingApps -> R.string.gear_panel_choose_apps_hint
                    state.choosingNotifications -> R.string.gear_panel_choose_notifications_hint
                    page != null -> R.string.gear_panel_edit_page_hint
                    else -> R.string.gear_panel_edit_hint
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = NuvioTheme.colors.TextSecondary
        )
        val wholePage = stringResource(R.string.gear_panel_whole_page)
        val spacing = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        val padding = PaddingValues(vertical = NuvioTheme.spacing.sm)
        if (state.choosingApps) {
            GearPinsPicker(focus)
        } else if (state.choosingNotifications) {
            GearNotificationsPicker(focus)
        } else if (page != null) {
            // The page itself comes first in the catalogue, then its settings.
            val rows = remember(settings, page.category) { settings.all.filter { it.category == page.category }.distinctBy { it.gearTileId } }
            LazyColumn(contentPadding = padding, verticalArrangement = spacing) {
                settingRows(rows, focusFirst = true) { if (it.destination == null) wholePage else it.description }
            }
        } else {
            // What's on the panel besides its own tiles, in its order. Read when the list opens, so one switched off
            // stays where it is and can go back on.
            val added = remember(settings) { tiles.mapNotNull { settings?.byId?.get(it) } }
            val found = remember(settings, state.query) { findSettings(settings?.all.orEmpty(), state.query).distinctBy { it.gearTileId } }
            LazyColumn(state = topList, contentPadding = padding, verticalArrangement = spacing) {
                item(key = "search") {
                    SettingsActionRow(
                        title = stringResource(R.string.main_settings_search_title),
                        subtitle = state.query.ifEmpty { null },
                        leadingIcon = Icons.Default.Search,
                        onClick = { typing = true },
                        modifier = if (state.lastOpened == null || state.query.isNotEmpty()) Modifier.focusRequester(focus) else Modifier
                    )
                }
                if (state.query.isNotEmpty()) {
                    if (found.isEmpty()) item(key = "empty") { SettingsNote(stringResource(R.string.main_settings_search_empty)) }
                    settingRows(found, focusFirst = false) { it.breadcrumb }
                    return@LazyColumn
                }
                if (added.isNotEmpty()) item(key = "added") { NuvioMenuHeading(stringResource(R.string.gear_panel_added)) }
                settingRows(added, focusFirst = false) { if (it.destination == null) wholePage else it.breadcrumb }
                item(key = "shortcuts") { NuvioMenuHeading(stringResource(R.string.gear_panel_shortcuts)) }
                shortcuts.forEach { shortcut ->
                    item(key = shortcut.id) {
                        SettingsToggleRow(
                            title = stringResource(shortcut.label),
                            subtitle = when (shortcut) {
                                GearShortcut.NOW_PLAYING -> stringResource(R.string.gear_panel_now_playing_desc)
                                GearShortcut.PINNED_APPS -> stringResource(R.string.gear_panel_pinned_apps_desc)
                                GearShortcut.RECENT_APPS -> stringResource(R.string.gear_panel_recent_apps_desc)
                                else -> null
                            },
                            checked = shortcut.id in tiles,
                            onToggle = { GearPanelTiles.toggle(context, shortcut.id) }
                        )
                    }
                    if (shortcut == GearShortcut.PINNED_APPS && shortcut.id in tiles) item(key = "choose_apps") {
                        SettingsActionRow(
                            title = stringResource(R.string.gear_panel_choose_apps),
                            subtitle = null,
                            leadingIcon = Icons.Default.PushPin,
                            onClick = { state.lastOpened = "choose_apps"; state.choosingApps = true },
                            modifier = if (state.lastOpened == "choose_apps") Modifier.focusRequester(focus) else Modifier
                        )
                    }
                }
                item(key = "notifications") { NuvioMenuHeading(stringResource(R.string.notifications_title)) }
                item(key = "show_notifications") {
                    SettingsToggleRow(
                        title = stringResource(R.string.gear_panel_show_notifications),
                        subtitle = stringResource(R.string.launcher_settings_notifications_in_gear_desc),
                        checked = listsNotifications,
                        onToggle = { LauncherClockVisibility.setShown(context, LauncherClockVisibility.Spot.NOTIFICATIONS_BUTTON, listsNotifications) }
                    )
                }
                if (listsNotifications) item(key = "choose_notifications") {
                    SettingsActionRow(
                        title = stringResource(R.string.gear_panel_choose_notifications),
                        subtitle = null,
                        leadingIcon = Icons.Default.Notifications,
                        onClick = { state.lastOpened = "choose_notifications"; state.choosingNotifications = true },
                        modifier = if (state.lastOpened == "choose_notifications") Modifier.focusRequester(focus) else Modifier
                    )
                }
                settings?.pages.orEmpty().groupBy { it.category.group }.forEach { (group, pages) ->
                    group.title?.let { title -> item(key = group.name) { NuvioMenuHeading(stringResource(title)) } }
                    items(pages, key = { "page_" + it.category.name }) { spec ->
                        SettingsActionRow(
                            title = spec.title,
                            subtitle = null,
                            leadingIcon = spec.icon,
                            onClick = { state.lastOpened = spec.category.name; state.page = spec.category },
                            modifier = if (state.lastOpened == spec.category.name) Modifier.focusRequester(focus) else Modifier
                        )
                    }
                }
                item(key = "reset") {
                    SettingsActionRow(
                        title = stringResource(R.string.gear_panel_reset),
                        subtitle = stringResource(R.string.gear_panel_reset_desc),
                        leadingIcon = Icons.Default.Restore,
                        onClick = { GearPanelTiles.set(context, GearPanelTiles.standard) }
                    )
                }
            }
        }
    }
    if (typing) {
        TextInputDialog(
            title = stringResource(R.string.main_settings_search_title),
            initial = state.query,
            hint = stringResource(R.string.main_settings_search_hint),
            confirmLabel = stringResource(R.string.main_settings_search_submit),
            onDismiss = { typing = false },
            onConfirm = { typing = false; state.query = it.trim() }
        )
    }
}

/** What the panel pins. */
@Composable
private fun GearPinsPicker(focus: FocusRequester) {
    val context = LocalContext.current
    val apps = remember { launcherApps(context).apps }.collectAsState(initial = emptyList()).value.filterNot { it.hiddenOnPage }
    val pins by remember { GearPanelPins.pins(context) }.collectAsState()
    // The highlight starts on the first page, so the list waits for them.
    val pages = rememberGearPages().ifEmpty { return }
    val sections = listOf(
        R.string.button_mapper_x_sec_pages to pages,
        R.string.radio_row_favorites to rememberGearStations(),
        R.string.home_rows_favorites_title to rememberGearChannels(wanted = true),
        R.string.apps_title to apps.map { GearPin(it.packageName, it.label) }
    ).filter { (_, rows) -> rows.isNotEmpty() }
    LazyColumn(
        contentPadding = PaddingValues(vertical = NuvioTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        sections.forEach { (title, rows) ->
            item(key = title) { NuvioMenuHeading(stringResource(title)) }
            items(rows, key = { it.id }) { pin ->
                SettingsToggleRow(
                    title = pin.label,
                    subtitle = null,
                    checked = pin.id in pins,
                    onToggle = { GearPanelPins.toggle(context, pin.id) },
                    modifier = if (pin === pages.first()) Modifier.focusRequester(focus) else Modifier
                )
            }
        }
    }
}
