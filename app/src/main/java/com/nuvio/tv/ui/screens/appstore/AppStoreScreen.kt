package com.nuvio.tv.ui.screens.appstore

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppGate
import com.nuvio.tv.core.apps.AppPin
import com.nuvio.tv.core.appstore.StoreApp
import com.nuvio.tv.core.appstore.StoreFile
import com.nuvio.tv.core.appstore.StoreWork
import com.nuvio.tv.livetv.ui.rememberHomeWideCardSize
import com.nuvio.tv.mobile.MobileTopLine
import com.nuvio.tv.mobile.besideMenuPill
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.AppPinDialog
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.TabLine
import com.nuvio.tv.ui.components.fittedCardWidth
import com.nuvio.tv.ui.components.menuReturn
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady

/** What the page's buttons do. */
internal class AppStoreActions(
    val onQuery: (String) -> Unit = {},
    val onFilter: (StoreFilter) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onShow: (StoreApp) -> Unit = {},
    val onClose: () -> Unit = {},
    /** These are about the app whose pop-up is open. */
    val onInstall: (StoreFile) -> Unit = {},
    val onLaunch: () -> Unit = {},
    val onPlay: () -> Unit = {},
    val onUpdate: (StoreApp, StoreFile) -> Unit = { _, _ -> },
    val onUpdateAll: () -> Unit = {},
    val onOpenPlay: (StoreApp) -> Unit = {},
    val onSearchPlay: () -> Unit = {}
)

/**
 * The App Store: TV apps to install from GitHub, F-Droid and IzzyOnDroid, or to open in Google Play, and their updates.
 * With a PIN on this TV that locks apps or watches a child's time, it asks for that PIN first; [onCancel] leaves the page.
 */
@Composable
internal fun AppStoreScreen(onCancel: () -> Unit, viewModel: AppStoreViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val locked by produceState<Boolean?>(null) { value = AppGate.watches(context) && AppPin.awaitSet(context) }
    var unlocked by remember { mutableStateOf(false) }
    if (locked == null) return
    if (locked == true && !unlocked) {
        Box(Modifier.fillMaxSize().pageBackground())
        AppPinDialog(stringResource(R.string.app_store_pin_title), stringResource(R.string.app_store_pin_sub), onUnlocked = { unlocked = true }, onDismiss = onCancel)
        return
    }

    val state by viewModel.state.collectAsStateWithLifecycle()
    var askToAllow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.open() }
    LifecycleResumeEffect(Unit) {
        viewModel.lookAgain()
        onPauseOrDispose { }
    }
    val noPlay = stringResource(R.string.app_store_no_play)
    fun play(opened: Boolean) { if (!opened) Toast.makeText(context, noPlay, Toast.LENGTH_SHORT).show() }
    fun ifAllowed(install: () -> Unit) = if (viewModel.mayInstall()) install() else askToAllow = true

    AppStoreContent(
        state, tileWidth = rememberHomeWideCardSize().width / WIDE_TO_SQUARE,
        actions = AppStoreActions(
            onQuery = viewModel::search, onFilter = viewModel::pick, onRefresh = viewModel::refresh,
            onShow = viewModel::show, onClose = viewModel::close,
            onInstall = { file -> state.details?.let { ifAllowed { viewModel.install(it.app, file) } } },
            onLaunch = { state.details?.let { state.installed[it.app.id] }?.let(viewModel::launch) },
            onPlay = { state.details?.let { play(viewModel.openInPlay(it.app)) } },
            onUpdate = { app, file -> ifAllowed { viewModel.install(app, file) } },
            onUpdateAll = { ifAllowed(viewModel::updateAll) },
            onOpenPlay = { play(viewModel.openInPlay(it)) },
            onSearchPlay = { play(viewModel.searchInPlay()) }
        )
    )
    if (askToAllow) AllowDialog(onOpen = { askToAllow = false; viewModel.askToInstall() }, onDismiss = { askToAllow = false })
}

/** Android's own permission to install apps, asked for before the first one. */
@Composable
internal fun AllowDialog(onOpen: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(first) }
    NuvioDialog(onDismiss, stringResource(R.string.app_store_allow_title), stringResource(R.string.app_store_allow_sub)) {
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            NuvioActionButton(stringResource(R.string.app_store_allow_open), onOpen, Modifier.focusRequester(first), primary = true)
            NuvioActionButton(stringResource(R.string.action_cancel), onDismiss)
        }
    }
}

@Composable
internal fun AppStoreContent(state: AppStoreState, tileWidth: Dp, actions: AppStoreActions) {
    val upright = rememberIsMobileView()
    var updates by rememberSaveable { mutableStateOf(false) }
    val edge = if (upright) NuvioTheme.spacing.lg else NuvioTheme.spacing.xl
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(start) }
    Column(Modifier.fillMaxSize().menuReturn().padding(start = edge, end = edge, top = edge)) {
        val tabs: @Composable () -> Unit = {
            NuvioTab(stringResource(R.string.nav_discover), !updates, { updates = false })
            NuvioTab(
                if (state.updates.isEmpty()) stringResource(R.string.iptv_settings_updates) else stringResource(R.string.app_store_updates_count, state.updates.size),
                updates, { updates = true }
            )
        }
        val again: @Composable () -> Unit = {
            if (state.refreshing) LoadingIndicator(size = NuvioTheme.spacing.xl)
            else NuvioRoundButton(Icons.Filled.Refresh, stringResource(R.string.cd_refresh), actions.onRefresh)
        }
        val search: (String) -> Unit = { updates = false; actions.onQuery(it) }
        if (upright) {
            MobileTopLine(buttons = again, tabs = tabs)
            StoreSearch(state.query, search, Modifier.fillMaxWidth().padding(top = NuvioTheme.spacing.md))
        } else TabLine(selectedTab = start) {
            Row(
                Modifier.fillMaxWidth().besideMenuPill(edge).padding(horizontal = NUVIO_TAB_LIFT_ROOM),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                tabs()
                StoreSearch(state.query, search, Modifier.weight(1f))
                again()
            }
        }
        if (state.unreachable.isNotEmpty() && !state.refreshing) Text(
            stringResource(R.string.app_store_unreachable, state.unreachable.joinToString()), Modifier.padding(start = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.md),
            style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary
        )
        if (updates) Updates(state, actions) else Discover(state, tileWidth, actions)
    }
    state.details?.let { StoreDetailsDialog(it, state.installed[it.app.id], state.work[it.app.id], actions) }
}

@Composable
private fun Discover(state: AppStoreState, tileWidth: Dp, actions: AppStoreActions) {
    val searching = state.query.isNotBlank()
    if (!searching) TabLine {
        LazyRow(
            Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = NuvioTheme.spacing.md),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            items(StoreFilter.entries) { NuvioSubTab(stringResource(filterName(it)), it == state.filter, { actions.onFilter(it) }) }
        }
    }
    val apps = state.apps
    when {
        apps == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
        apps.isEmpty() && searching -> NuvioMessage(
            stringResource(R.string.app_store_nothing_found, state.query.trim()), stringResource(R.string.app_store_nothing_found_sub), Modifier.fillMaxSize(),
            icon = Icons.Filled.Shop, action = stringResource(R.string.app_store_search_play), onAction = actions.onSearchPlay
        )
        apps.isEmpty() -> NuvioMessage(stringResource(R.string.app_store_empty), null, Modifier.fillMaxSize(), icon = Icons.Filled.Shop)
        else -> Grid(state, apps, tileWidth, actions)
    }
}

@Composable
private fun Grid(state: AppStoreState, apps: List<StoreApp>, tileWidth: Dp, actions: AppStoreActions) = BoxWithConstraints {
    val gap = NuvioTheme.spacing.lg
    val side = NUVIO_TAB_LIFT_ROOM
    val width = fittedCardWidth(maxWidth - side * 2, tileWidth, gap)
    val grid = rememberLazyGridState()
    LaunchedEffect(state.query, state.filter) { grid.scrollToItem(0) }
    val updates = remember(state.updates) { state.updates.map { it.app.id }.toSet() }
    LazyVerticalGrid(
        GridCells.FixedSize(width), Modifier.fillMaxSize(), grid,
        contentPadding = PaddingValues(start = side, end = side, top = NuvioTheme.spacing.md, bottom = NuvioTheme.spacing.xxxl),
        horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        items(apps, key = { it.id }) { app ->
            StoreCard(app, width, app.id in state.installed, app.id in updates, state.work[app.id], { actions.onShow(app) })
        }
    }
}

@Composable
private fun Updates(state: AppStoreState, actions: AppStoreActions) {
    if (state.updates.isEmpty() && state.fromPlay.isEmpty()) {
        if (state.refreshing) Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
        else NuvioMessage(stringResource(R.string.app_store_all_up_to_date), stringResource(R.string.app_store_all_up_to_date_sub), Modifier.fillMaxSize(), icon = Icons.Filled.Shop)
        return
    }
    val gap = NuvioTheme.spacing.md
    LazyColumn(
        Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap),
        contentPadding = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.xxxl)
    ) {
        if (state.updates.isEmpty()) item {
            NuvioSectionHeading(stringResource(R.string.app_store_all_up_to_date), subtitle = stringResource(R.string.app_store_all_up_to_date_sub), small = true)
        } else {
            item { NuvioActionButton(stringResource(R.string.app_store_update_all), actions.onUpdateAll, primary = true) }
            items(state.updates, key = { it.app.id }) { update ->
                val work = state.work[update.app.id]
                StoreRow(
                    update.app, work?.let { workText(it) } ?: fileText(update.file, update.installed),
                    // Under way: there is nothing to press for.
                    if (work == null || work is StoreWork.Failed) stringResource(R.string.app_store_update) else "",
                    { actions.onUpdate(update.app, update.file) }
                )
            }
        }
        if (state.fromPlay.isNotEmpty()) {
            item { NuvioSectionHeading(stringResource(R.string.app_store_play_updates), Modifier.padding(top = gap), small = true) }
            items(state.fromPlay, key = { "play " + it.id }) { app ->
                StoreRow(app, state.installed[app.id]?.versionName.orEmpty(), stringResource(R.string.app_store_open_play), { actions.onOpenPlay(app) })
            }
        }
    }
}

@StringRes
private fun filterName(filter: StoreFilter): Int = when (filter) {
    StoreFilter.ALL -> R.string.library_type_all
    StoreFilter.OPEN -> R.string.app_store_open_source
    StoreFilter.VIDEO -> R.string.app_store_video
    StoreFilter.MUSIC -> R.string.discover_topic_music
    StoreFilter.SPORT -> R.string.home_rows_type_sports
    StoreFilter.NEWS -> R.string.genre_news
    StoreFilter.GAME -> R.string.iptv_player_games
    StoreFilter.VPN -> R.string.app_store_vpn
    StoreFilter.TOOL -> R.string.mui_tools
    StoreFilter.OTHER -> R.string.launcher_settings_other
    StoreFilter.PHONE -> R.string.app_store_phone_apps
}

/** Home's wide card is this much wider than a square tile as wide as its poster, as Music's covers are. */
private const val WIDE_TO_SQUARE = 1.34f
