@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.addon

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.INSTALLED_APPS_CATALOG_KEY
import com.nuvio.tv.core.homerows.HomeListKind
import com.nuvio.tv.core.homerows.HomeListRow
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.home.HomeRowOptionsDialog
import com.nuvio.tv.livetv.home.HomeRowsSetupViewModel
import com.nuvio.tv.mobile.MobileInnerPage
import com.nuvio.tv.mobile.keyHintsShown
import com.nuvio.tv.mobile.rememberIsCompact
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioPageTop
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.TvReorderList
import com.nuvio.tv.ui.components.listEdgeFade
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.screens.addrow.AddRowPage
import com.nuvio.tv.ui.screens.addrow.AddRowPanel
import com.nuvio.tv.ui.screens.settings.LiveTvHomeRowDialog
import com.nuvio.tv.ui.screens.settings.RowNamesDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import kotlin.math.abs
import kotlinx.coroutines.delay

/** A new row goes above the first one. Any other place is the key of the row it goes under. */
private const val TOP = ""

/** What a collection's key on Home starts with, before its id. */
private const val COLLECTION_KEY = "collection_"

/** Home's order arrives a moment after a new row does. */
private const val SETTLE_MS = 150L

/**
 * Home itself, a bit smaller, to change it where you see it: move a row, put a new one under it, take it off, or change
 * what is in it. [startAt] is the row it opens on.
 */
@Composable
fun EditHomeScreen(
    onBack: () -> Unit,
    onNavigateToCollections: () -> Unit,
    onEditCollection: (id: String) -> Unit,
    startAt: String? = null,
    order: CatalogOrderViewModel = hiltViewModel(),
    edit: EditHomeViewModel = hiltViewModel(),
    setup: HomeRowsSetupViewModel = hiltViewModel(),
    picker: @Composable (page: Boolean, onClose: () -> Unit) -> Unit = { page, onClose ->
        if (page) AddRowPage(order, edit, onClose) else AddRowPanel(order, edit, onClose)
    }
) {
    val home by order.uiState.collectAsState()
    val rows = remember(home.items) { home.items.filterNot { it.isDisabled } }
    val moving = home.movingKey
    val pictures by edit.pictures.collectAsState()
    val lists by edit.lists.collectAsState()
    val apps by edit.apps.collectAsState()
    val ownCollections by edit.ownCollections.collectAsState()
    val removed by edit.undo.collectAsState()
    val offered by edit.offered.collectAsState()
    val offeredPictures by edit.offeredPictures.collectAsState()
    val emptyRows by setup.emptyRowIds.collectAsState()
    val touch = rememberIsPhoneDevice()
    val compact = rememberIsCompact()

    // Where a new row is being picked for, and where one would go with the button that has the highlight now.
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var gap by remember { mutableStateOf<String?>(null) }
    var moreOf by remember { mutableStateOf<String?>(null) }
    var goTo by remember { mutableStateOf<String?>(null) }
    var last by rememberSaveable { mutableStateOf(startAt) } // Where the highlight was, for the way back from a collection
    var sortingApps by rememberSaveable { mutableStateOf(false) }
    val addButton = remember { FocusRequester() }
    val dialogs = remember { EditHomeDialogs() }
    dialogs.Show(rows, lists, order, edit, setup, onNavigateToCollections)

    fun pick(under: String) { moreOf = null; gap = null; picking = under }
    LaunchedEffect(picking, home.isLoading) {
        val under = picking ?: return@LaunchedEffect
        if (!home.isLoading) edit.aim(under.takeIf { it != TOP }, home.items)
    }
    LaunchedEffect(home.items) { edit.follow(home.items) }
    val landed by edit.landed.collectAsState()
    LaunchedEffect(landed) {
        val key = landed ?: return@LaunchedEffect
        if (!compact) { // There the picker is a page of its own, where several can be added.
            delay(SETTLE_MS)
            picking = null
            edit.aimNowhere()
            goTo = key
        }
        edit.landedSeen()
    }
    DisposableEffect(Unit) { onDispose { edit.aimNowhere() } }
    val closePicker: () -> Unit = {
        val under = picking
        picking = null
        edit.aimNowhere()
        goTo = under
    }
    LaunchedEffect(home.isLoading) {
        if (!home.isLoading && !touch && picking == null) goTo = last?.takeIf { key -> rows.any { it.key == key } } ?: rows.firstOrNull()?.key ?: TOP
    }
    LaunchedEffect(goTo) { if (goTo == TOP) { addButton.requestFocusAfterFrames(); goTo = null } }

    BackHandler(enabled = moving == null && picking == null, onBack = onBack)
    if (sortingApps) return Box(Modifier.fillMaxSize().pageBackground()) {
        MobileInnerPage()
        SortAppsPage(edit, onBack = { sortingApps = false })
    }
    val scroll = rememberScrollState()
    val arrival = rememberRowsArrival(ready = !home.isLoading)
    val opensOn = remember(home.isLoading) { rows.indexOfFirst { it.key == last }.coerceAtLeast(0) }
    if (picking != null && compact) return Box(Modifier.fillMaxSize().pageBackground()) {
        MobileInnerPage()
        BackHandler(onBack = closePicker)
        picker(true, closePicker)
    }

    val side = if (compact) NuvioTheme.spacing.sm else NuvioTheme.spacing.xxl
    val inner = NuvioTheme.spacing.md // A row's own room, so names line up with the title
    fun remove(item: CatalogOrderItem) {
        val at = rows.indexOf(item)
        moreOf = null
        if (!touch) goTo = (rows.getOrNull(at + 1) ?: rows.getOrNull(at - 1))?.key ?: TOP
        edit.remove(item, home.items.map { it.key }) { order.toggleCatalogEnabled(item.disableKey) }
    }
    val spot = picking ?: gap
    val newRow: @Composable () -> Unit = {
        NewRowSpot(picking != null, scrollTo = picking != null || spot == TOP, offered, offered?.let { offeredPictures[it.name] ?: it.pictures }.orEmpty(), offered?.add.takeIf { touch })
    }

    Column(Modifier.fillMaxSize().pageBackground()) {
        Box(Modifier.padding(start = side + inner, end = side + inner, top = NuvioTheme.spacing.xl, bottom = NuvioTheme.spacing.sm)) {
            NuvioPageTop(
                stringResource(R.string.edit_home_title),
                subtitle = when {
                    moving != null -> stringResource(R.string.edit_home_moving, rows.nameOf(moving))
                    picking == TOP -> stringResource(R.string.edit_home_adding_top)
                    picking != null && picking == rows.lastOrNull()?.key -> stringResource(R.string.edit_home_adding_end)
                    picking != null -> stringResource(R.string.edit_home_adding_below, rows.nameOf(picking))
                    removed != null -> stringResource(R.string.edit_home_removed, removed?.name.orEmpty())
                    home.isLoading -> null
                    else -> pluralStringResource(R.plurals.edit_home_rows, rows.size, rows.size)
                },
                actions = {
                    if (moving != null || picking != null) return@NuvioPageTop
                    if (removed != null) NuvioActionButton(stringResource(R.string.edit_home_undo), edit::undo, icon = Icons.AutoMirrored.Filled.Undo, primary = touch)
                    if (!compact) NuvioActionButton(
                        stringResource(R.string.edit_home_add), { pick(TOP) },
                        Modifier.focusRequester(addButton).onFocusChanged { gap = if (it.isFocused) TOP else gap.takeIf { at -> at != TOP } }, icon = Icons.Default.Add
                    )
                    NuvioRoundButton(Icons.Default.MoreVert, stringResource(R.string.arrange_home_more), { dialogs.more = true })
                    NuvioActionButton(stringResource(R.string.collections_editor_done), onBack, icon = Icons.Default.Check)
                }
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                home.isLoading -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
                rows.isEmpty() && spot == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { NuvioMessage(null, stringResource(R.string.edit_home_empty)) }
                else -> TvReorderList(
                    items = rows,
                    key = { it.key },
                    canMove = { !it.isPinnedToTop && moving == null && picking == null },
                    movingKey = moving,
                    onStartMove = { gap = null; moreOf = null; edit.forgetUndo(); order.enterMoveMode(it) },
                    onMoveBy = order::moveDuringDrag,
                    onConfirmMove = { order.confirmMove() },
                    onCancelMove = { order.cancelMove() },
                    modifier = Modifier.fillMaxSize().listEdgeFade(scroll),
                    scrollState = scroll,
                    rowSpacing = NuvioTheme.spacing.xs,
                    contentPadding = PaddingValues(start = side, end = side, top = NuvioTheme.spacing.xs, bottom = NuvioTheme.spacing.xl),
                    header = { if (spot == TOP) newRow() },
                    footer = {
                        if (!compact && moving == null && picking == null && rows.isNotEmpty()) Box(Modifier.padding(start = inner, top = NuvioTheme.spacing.md)) {
                            val last = rows.last().key
                            NuvioActionButton(
                                stringResource(R.string.edit_home_add_end), { pick(last) },
                                Modifier.onFocusChanged { gap = if (it.isFocused) last else gap.takeIf { at -> at != last } }, icon = Icons.Default.Add
                            )
                        }
                    },
                    useHeaderAwareBringIntoView = true,
                    scrollToTopOnEdgeItem = true,
                    ensureComposedKey = goTo ?: picking
                ) { item, isMoving, onStartMove, onConfirmMove ->
                    val move = remember { FocusRequester() }
                    LaunchedEffect(item.key) { edit.wantPictures(item) }
                    LaunchedEffect(goTo) { if (goTo == item.key) { if (!touch) move.requestFocusAfterFrames(); goTo = null } }
                    val actions = dialogs.actionsOf(item, lists, edit, onAdd = { pick(item.key) }, onRemove = { remove(item) }, onSortApps = { sortingApps = true },
                        onEdit = item.key.removePrefix(COLLECTION_KEY).takeIf { it in ownCollections && item.key.startsWith(COLLECTION_KEY) }?.let { id -> { onEditCollection(id) } })
                    Column(arrival.modifier(abs(rows.indexOf(item) - opensOn))) {
                        EditHomeRow(
                            item = item,
                            source = rowSource(item, lists[item.key]),
                            pictures = pictures[item.key].orEmpty(),
                            names = if (item.key == INSTALLED_APPS_CATALOG_KEY) apps.map { it.label } else emptyList(),
                            state = EditRowState(
                                moving = isMoving,
                                dimmed = (moving != null && !isMoving) || picking != null,
                                showsMore = moreOf == item.key,
                                place = stringResource(R.string.edit_home_place, rows.indexOf(item) + 1, rows.size),
                                note = when {
                                    item.isPinnedToTop -> stringResource(R.string.catalog_order_pinned_to_top)
                                    item.liveRow?.id?.let { it in emptyRows } == true -> stringResource(R.string.home_rows_hidden_empty)
                                    else -> null
                                }
                            ),
                            actions = actions,
                            move = move,
                            onMove = if (isMoving) onConfirmMove else onStartMove,
                            onMore = { moreOf = item.key.takeIf { _ -> it } },
                            onMenu = { dialogs.menu = item to actions },
                            onFocused = { last = item.key; if (moreOf != item.key) moreOf = null },
                            onAddLit = { gap = if (it) item.key else gap.takeIf { at -> at != item.key } }
                        )
                        if (spot == item.key) newRow()
                    }
                }
            }
        }
        if (compact) NuvioActionButton(
            stringResource(R.string.edit_home_add), { pick(rows.lastOrNull()?.key ?: TOP) },
            Modifier.padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md).fillMaxWidth(),
            icon = Icons.Default.Add, primary = true, enabled = moving == null
        )
        if (picking != null) picker(false, closePicker)
        else if (keyHintsShown) KeyHints(moving != null, Modifier.padding(horizontal = side + inner, vertical = NuvioTheme.spacing.sm))
    }
}

private fun List<CatalogOrderItem>.nameOf(key: String?): String = firstOrNull { it.key == key }?.catalogName.orEmpty()

/** Where a row's titles come from. */
@Composable
private fun rowSource(item: CatalogOrderItem, list: HomeListRow?): String = when (item.liveRow?.kind) {
    null -> when (list?.kind) {
        null -> item.addonName
        HomeListKind.MDBLIST -> "MDBList"
        HomeListKind.TRAKT -> "Trakt"
        HomeListKind.TMDB_LIST, HomeListKind.TMDB_COLLECTION -> "TMDB"
        HomeListKind.FILTER, HomeListKind.COMBINED -> stringResource(R.string.add_row_own_rows)
    }
    HomeLiveRow.KIND_SPORTS -> stringResource(R.string.home_rows_type_sports)
    HomeLiveRow.KIND_CHANNELS -> stringResource(R.string.home_rows_type_live)
    HomeLiveRow.KIND_VOD -> stringResource(R.string.home_rows_type_vod)
    HomeLiveRow.KIND_DOWNLOADS, HomeLiveRow.KIND_RECORDINGS -> stringResource(R.string.home_rows_section_saved)
    else -> stringResource(R.string.home_rows_section_nutube_music)
}

/** What the remote's keys do on this page now. */
@Composable
internal fun KeyHints(moving: Boolean, modifier: Modifier) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl)) {
    val hints = if (moving) listOf(
        R.string.edit_home_key_up_down to R.string.edit_home_hint_move,
        R.string.edit_home_key_hold_up to R.string.edit_home_hint_top,
        R.string.edit_home_key_ok to R.string.edit_home_hint_drop,
        R.string.edit_home_key_back to R.string.edit_home_hint_put_back
    ) else listOf(
        R.string.edit_home_key_ok to R.string.edit_home_hint_pick,
        R.string.edit_home_key_sides to R.string.edit_home_hint_buttons,
        R.string.edit_home_key_up_down to R.string.edit_home_hint_rows
    )
    hints.forEach { (key, does) ->
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            Text(stringResource(key), style = MaterialTheme.typography.labelMedium, color = NuvioTheme.colors.TextPrimary)
            Text(stringResource(does), style = MaterialTheme.typography.labelMedium, color = NuvioTheme.colors.TextSecondary)
        }
    }
}

/** The menus and dialogs of Edit Home, one open at a time. */
private class EditHomeDialogs {
    var menu by mutableStateOf<Pair<CatalogOrderItem, RowActions>?>(null)
    var more by mutableStateOf(false)
    private var renaming by mutableStateOf<String?>(null)
    private var shuffling by mutableStateOf<String?>(null)
    private var combining by mutableStateOf<String?>(null)
    private var options by mutableStateOf<String?>(null)
    private var liveRow by mutableStateOf(false)
    private var names by mutableStateOf(false)

    fun actionsOf(
        item: CatalogOrderItem, lists: Map<String, HomeListRow>, edit: EditHomeViewModel, onAdd: () -> Unit, onRemove: () -> Unit, onSortApps: () -> Unit,
        onEdit: (() -> Unit)?
    ): RowActions {
        val list = lists[item.key]
        return RowActions(
            add = onAdd,
            remove = onRemove,
            edit = onEdit,
            rename = if (item.canRename) ({ renaming = item.key }) else null,
            shuffle = list?.let { { shuffling = item.key } },
            combine = if (list != null && lists.size > 1) ({ combining = item.key }) else null,
            takeApart = list?.takeIf { it.kind == HomeListKind.COMBINED }?.let { row -> { edit.takeApart(row) } },
            options = item.liveRow?.let { row -> { options = row.id } },
            sortApps = if (item.key == INSTALLED_APPS_CATALOG_KEY) onSortApps else null
        )
    }

    @Composable
    fun Show(
        rows: List<CatalogOrderItem>, lists: Map<String, HomeListRow>, order: CatalogOrderViewModel, edit: EditHomeViewModel, setup: HomeRowsSetupViewModel,
        onCollections: () -> Unit
    ) {
        menu?.let { (item, actions) -> RowMenu(item, actions, onDismiss = { menu = null }) }
        rows.firstOrNull { it.key == renaming }?.let { item -> RenameRowDialog(item, onSave = { edit.rename(item, it) }, onDismiss = { renaming = null }) }
        lists[shuffling]?.let { row -> ShuffleRowMenu(row, onPick = { edit.shuffle(row, it) }, onDismiss = { shuffling = null }) }
        lists[combining]?.let { row -> CombineRowMenu(row, lists.values.toList(), onPick = { edit.combine(row, it) }, onDismiss = { combining = null }) }
        val live by setup.rows.collectAsState()
        live.firstOrNull { it.id == options }?.let { row -> HomeRowOptionsDialog(row, setup, onDismiss = { options = null }) }
        if (liveRow) LiveTvHomeRowDialog(setup, onDismiss = { liveRow = false })
        if (names) RowNamesDialog(setup, onDismiss = { names = false })
        if (more) {
            val home by order.uiState.collectAsState()
            val liveRowShown by setup.liveRowShown.collectAsState()
            EditHomeMore(
                followAddons = home.followAddonsOrder, liveRowShown = liveRowShown,
                onToggleFollowAddons = { edit.forgetUndo(); order.toggleFollowAddonsOrder(!home.followAddonsOrder) },
                onLiveRow = { liveRow = true }, onNames = { names = true }, onCollections = onCollections, onDismiss = { more = false }
            )
        }
    }
}
