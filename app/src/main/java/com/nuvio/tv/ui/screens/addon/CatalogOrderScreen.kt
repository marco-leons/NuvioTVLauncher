@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.addon

import com.nuvio.tv.core.homerows.COMBINED_ROWS
import com.nuvio.tv.core.homerows.HomeListKind
import com.nuvio.tv.core.homerows.SHUFFLED_ROWS
import com.nuvio.tv.mobile.rememberIsCompact
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rowDragHandle
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioPageTop
import com.nuvio.tv.ui.components.NuvioRowButton
import com.nuvio.tv.ui.components.NuvioSwitchButton
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Border
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.TvReorderList
import com.nuvio.tv.ui.screens.settings.SettingsVerticalScrollIndicators
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import kotlinx.coroutines.delay

@Composable
fun CatalogOrderScreen(
    viewModel: CatalogOrderViewModel = hiltViewModel(),
    onBackPress: () -> Unit,
    onAddRow: () -> Unit = {},
    onNavigateToCollections: (() -> Unit)? = null,
    arrange: ArrangeHomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    // Changing Live TV / Sports rows.
    val rowsSetup: com.nuvio.tv.livetv.home.HomeRowsSetupViewModel = hiltViewModel()
    var editingRowId by remember { mutableStateOf<String?>(null) }
    val liveRows by rowsSetup.rows.collectAsState()
    val emptyRowIds by rowsSetup.emptyRowIds.collectAsState()
    val pictures by arrange.pictures.collectAsState()
    var sortingApps by rememberSaveable { mutableStateOf(false) }
    var menuKey by remember { mutableStateOf<String?>(null) }
    var renamingKey by remember { mutableStateOf<String?>(null) }
    val lists by arrange.lists.collectAsState()
    val again by arrange.again.collectAsState()
    var shufflingKey by remember { mutableStateOf<String?>(null) }
    var combiningKey by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val mayShuffle by remember { SHUFFLED_ROWS.on(context) }.collectAsState()
    val mayCombine by remember { COMBINED_ROWS.on(context) }.collectAsState()
    lists[shufflingKey]?.let { row -> ShuffleRowMenu(row, onPick = { arrange.shuffle(row, it) }, onDismiss = { shufflingKey = null }) }
    lists[combiningKey]?.let { row ->
        CombineRowMenu(row, lists.values.toList(), onPick = { arrange.combine(row, it) }, onDismiss = { combiningKey = null })
    }
    fun actionsOf(item: CatalogOrderItem) = RowActions(
        options = item.liveRow?.let { row -> { editingRowId = row.id } },
        rename = if (item.canRename) ({ renamingKey = item.key }) else null,
        sortApps = if (item.key == com.nuvio.tv.core.apps.INSTALLED_APPS_CATALOG_KEY) ({ sortingApps = true }) else null,
        shuffle = lists[item.key]?.takeIf { mayShuffle }?.let { { shufflingKey = item.key } },
        combine = lists[item.key]?.takeIf { mayCombine && lists.size > 1 }?.let { { combiningKey = item.key } },
        takeApart = lists[item.key]?.takeIf { it.kind == HomeListKind.COMBINED }?.let { row -> { arrange.takeApart(row) } },
        remove = if (item.canRemove) ({ arrange.remove(item) }) else null
    )
    uiState.items.firstOrNull { it.key == menuKey }?.let { item -> RowMenu(item, actionsOf(item), onDismiss = { menuKey = null }) }
    uiState.items.firstOrNull { it.key == renamingKey }?.let { item ->
        RenameRowDialog(item, onSave = { arrange.rename(item, it) }, onDismiss = { renamingKey = null })
    }
    editingRowId?.let { id ->
        val row = liveRows.firstOrNull { it.id == id }
        if (row == null) editingRowId = null
        else com.nuvio.tv.livetv.home.HomeRowOptionsDialog(row = row, viewModel = rowsSetup, onDismiss = { editingRowId = null })
    }
    val liveRowShown by rowsSetup.liveRowShown.collectAsState()
    var editingLiveRow by remember { mutableStateOf(false) }
    var editingNames by remember { mutableStateOf(false) }
    if (editingLiveRow) com.nuvio.tv.ui.screens.settings.LiveTvHomeRowDialog(rowsSetup, onDismiss = { editingLiveRow = false })
    if (editingNames) com.nuvio.tv.ui.screens.settings.RowNamesDialog(rowsSetup, onDismiss = { editingNames = false })
    var showingMore by remember { mutableStateOf(false) }
    if (showingMore) ArrangeHomeMore(
        followAddons = uiState.followAddonsOrder,
        liveRowShown = liveRowShown,
        onToggleFollowAddons = { viewModel.toggleFollowAddonsOrder(!uiState.followAddonsOrder) },
        onLiveRow = { editingLiveRow = true },
        onNames = { editingNames = true },
        onCollections = onNavigateToCollections,
        onDismiss = { showingMore = false }
    )
    val header: @Composable () -> Unit = {
        ArrangeHomeHeader(onAddRow = onAddRow, onMore = { showingMore = true }, enabled = uiState.movingKey == null)
    }
    val side = if (rememberIsCompact()) NuvioTheme.spacing.lg else NuvioTheme.spacing.xxxl
    val pinToMoveNotice = stringResource(R.string.catalog_order_pin_to_move_toast)
    var pinnedNoticeMessage by remember { mutableStateOf<String?>(null) }
    var pinnedNoticeNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(pinnedNoticeNonce) {
        if (pinnedNoticeMessage != null) {
            delay(3_000)
            pinnedNoticeMessage = null
        }
    }

    BackHandler(enabled = uiState.movingKey == null) {
        onBackPress()
    }
    if (sortingApps) {
        Box(Modifier.fillMaxSize().pageBackground()) {
            com.nuvio.tv.mobile.MobileInnerPage()
            SortAppsPage(arrange, onBack = { sortingApps = false })
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pageBackground(),
    ) {
        when {
            uiState.isLoading -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = side, vertical = NuvioTheme.spacing.xl),
                ) {
                    header()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingIndicator()
                    }
                }
            }

            uiState.items.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = side, vertical = NuvioTheme.spacing.xl),
                ) {
                    header()
                    Text(
                        text = stringResource(R.string.catalog_order_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = NuvioTheme.colors.TextSecondary,
                    )
                }
            }

            else -> {
                val reorderScrollState = rememberScrollState()
                val movingItem = uiState.movingKey?.let { movingKey ->
                    uiState.items.firstOrNull { it.key == movingKey }
                }
                Box(modifier = Modifier.fillMaxSize()) {
                TvReorderList(
                    items = uiState.items,
                    key = { it.key },
                    canMove = { it.canMove && uiState.movingKey == null },
                    movingKey = uiState.movingKey,
                    onStartMove = viewModel::enterMoveMode,
                    onMoveBy = viewModel::moveDuringDrag,
                    onConfirmMove = { viewModel.confirmMove() },
                    onCancelMove = { viewModel.cancelMove() },
                    modifier = Modifier.fillMaxSize(),
                    scrollState = reorderScrollState,
                    contentPadding = PaddingValues(
                        start = side,
                        end = side,
                        top = NuvioTheme.spacing.xl,
                        bottom = NuvioTheme.spacing.xxxl,
                    ),
                    header = {
                        header()
                    },
                    useHeaderAwareBringIntoView = true,
                    scrollToTopOnEdgeItem = true,
                ) { item, isMoving, onStartMove, onConfirmMove ->
                    LaunchedEffect(item.key, again) { arrange.wantPictures(item) }
                    CatalogOrderCard(
                        item = item,
                        pictures = pictures[item.key].orEmpty(),
                        isMoving = isMoving,
                        onStartMove = onStartMove,
                        onConfirmMove = onConfirmMove,
                        onPinnedMoveAttempt = {
                            pinnedNoticeMessage = pinToMoveNotice
                            pinnedNoticeNonce++
                        },
                        onToggleEnabled = { viewModel.toggleCatalogEnabled(item.disableKey) },
                        actionsEnabled = uiState.movingKey == null || isMoving,
                        onMenu = { menuKey = item.key }.takeIf { actionsOf(item).any },
                        hiddenEmpty = item.liveRow?.id?.let { it in emptyRowIds } == true,
                    )
                }
                SettingsVerticalScrollIndicators(
                    state = reorderScrollState,
                    suppressBackward = movingItem != null && !movingItem.canMoveUp,
                    suppressForward = movingItem != null && !movingItem.canMoveDown,
                    forceBackward = movingItem?.canMoveUp == true,
                    forceForward = movingItem?.canMoveDown == true
                )
                }
            }
        }

        AnimatedVisibility(
            visible = pinnedNoticeMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = side, vertical = NuvioTheme.spacing.xl),
        ) {
            val visibleMessage = pinnedNoticeMessage ?: return@AnimatedVisibility
            Surface(
                shape = RoundedCornerShape(NuvioTheme.radii.md),
                colors = SurfaceDefaults.colors(containerColor = NuvioTheme.colors.BackgroundElevated),
                border = Border(
                    border = BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border),
                    shape = RoundedCornerShape(NuvioTheme.radii.md),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = NuvioTheme.spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = NuvioTheme.colors.Secondary,
                    )
                    Text(
                        text = visibleMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ArrangeHomeHeader(onAddRow: () -> Unit, onMore: () -> Unit, enabled: Boolean) {
    Column(Modifier.fillMaxWidth().padding(bottom = NuvioTheme.spacing.lg)) {
        NuvioPageTop(
            stringResource(R.string.arrange_home_title),
            subtitle = stringResource(R.string.arrange_home_subtitle),
            actions = {
                NuvioActionButton(stringResource(R.string.add_row_title), onAddRow, icon = Icons.Default.Add, enabled = enabled)
                NuvioActionButton(stringResource(R.string.arrange_home_more), onMore, enabled = enabled)
            }
        )
    }
}

/** What applies to all of Home's rows, seldom changed: behind one button, so the rows start at the top of the page. */
@Composable
private fun ArrangeHomeMore(
    followAddons: Boolean,
    liveRowShown: Boolean,
    onToggleFollowAddons: () -> Unit,
    onLiveRow: () -> Unit,
    onNames: () -> Unit,
    onCollections: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    @Composable fun state(on: Boolean) = stringResource(if (on) R.string.launcher_settings_on else R.string.launcher_settings_off)
    NuvioMenuDialog(title = stringResource(R.string.arrange_home_more), onDismiss = onDismiss) {
        NuvioMenuRow(
            stringResource(R.string.catalog_order_follow_addons), onClick = onToggleFollowAddons, modifier = Modifier.focusRequester(first),
            value = state(followAddons), description = stringResource(R.string.catalog_order_follow_addons_desc)
        )
        NuvioMenuRow(stringResource(R.string.settings_home_live_row), onClick = { onDismiss(); onLiveRow() }, value = state(liveRowShown))
        NuvioMenuRow(stringResource(R.string.settings_home_row_names), onClick = { onDismiss(); onNames() })
        if (onCollections != null) NuvioMenuRow(stringResource(R.string.collections_card_title), onClick = { onDismiss(); onCollections() })
    }
}

@Composable
private fun CatalogOrderCard(
    item: CatalogOrderItem,
    isMoving: Boolean,
    onStartMove: () -> Unit,
    onConfirmMove: () -> Unit,
    onPinnedMoveAttempt: () -> Unit,
    onToggleEnabled: () -> Unit,
    actionsEnabled: Boolean,
    onMenu: (() -> Unit)? = null,
    pictures: List<String> = emptyList(),
    /** A row left off Home for now, having nothing to show. */
    hiddenEmpty: Boolean = false,
) {
    val cardColor by animateColorAsState(
        targetValue = if (isMoving) {
            NuvioTheme.colors.FocusBackground
        } else {
            NuvioTheme.colors.BackgroundCard
        },
        animationSpec = NuvioMotion.focusTween(),
        label = "catalogOrderCardColor",
    )
    val cardBorder = if (isMoving) {
        BorderStroke(NuvioTheme.spacing.xxs, NuvioTheme.colors.FocusRing)
    } else {
        null
    }

    // A Live TV or Sports row's options. On an upright phone it goes under the text: beside it, the text was squeezed.
    val upright = rememberIsMobileView()
    val editButton: @Composable () -> Unit = {
        if (onEdit != null) {
            NuvioRowButton(
                onClick = onEdit,
                enabled = actionsEnabled && !isMoving
            ) {
                Icon(imageVector = Icons.Default.Edit, contentDescription = null)
                Spacer(modifier = Modifier.width(NuvioTheme.spacing.xs))
                Text(text = stringResource(R.string.home_rows_edit))
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(NuvioTheme.radii.md),
        border = cardBorder,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            ) {
                Column {
                    val live = item.liveRow
                    val typeText = when (live?.kind) {
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_SPORTS -> stringResource(R.string.home_rows_type_sports)
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_CHANNELS -> stringResource(R.string.home_rows_type_live)
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_VOD -> stringResource(R.string.home_rows_type_vod)
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_DOWNLOADS,
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_RECORDINGS -> stringResource(R.string.home_rows_section_saved)
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_NUTUBE,
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_MUSIC -> stringResource(R.string.home_rows_section_nutube_music)
                        else -> item.typeLabel.toDisplayTypeLabel()
                    }
                    Text(
                        text = "${item.catalogName} - $typeText",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (item.isDisabled) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
                    val subtitle = if (item.isPinnedToTop) {
                        "${item.addonName} • ${stringResource(R.string.catalog_order_pinned_to_top)}"
                    } else when (live?.kind) {
                        // Fork: a row that shows everything says so, not "up to 0" (homeRowDesc).
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_SPORTS -> com.nuvio.tv.livetv.home.homeRowDesc(
                            R.string.home_rows_desc_sports,
                            stringResource(if (live.startingSoon) R.string.home_rows_pick_sports_all_hint else R.string.home_rows_type_sports),
                            live.limit
                        )
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_CHANNELS -> com.nuvio.tv.livetv.home.homeRowDesc(
                            R.string.home_rows_desc_channels, stringResource(R.string.home_rows_type_live), live.limit
                        )
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_VOD -> com.nuvio.tv.livetv.home.homeRowDesc(
                            R.string.home_rows_desc_vod, stringResource(R.string.home_rows_type_vod), live.limit
                        )
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_DOWNLOADS -> stringResource(R.string.home_rows_pick_downloads_hint)
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_RECORDINGS -> stringResource(R.string.home_rows_pick_recordings_hint)
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_NUTUBE -> stringResource(
                            com.nuvio.tv.livetv.home.NuTubeHomeRows.hintRes(live?.source.orEmpty())
                        )
                        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_MUSIC -> stringResource(
                            com.nuvio.tv.livetv.home.MusicHomeFeed.hintRes(live?.source.orEmpty())
                        )
                        else -> item.addonName
                    }
                    // Beside a long description there is no room for "Disabled on Home": it goes on its own line.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = NuvioTheme.colors.TextSecondary
                        )
                        if (item.isDisabled) {
                            Text(
                                text = stringResource(R.string.catalog_order_disabled_on_home),
                                style = MaterialTheme.typography.labelSmall,
                                color = NuvioTheme.colors.Error
                            )
                        }
                    }
                    if (hiddenEmpty && !item.isDisabled) {
                        Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
                        Text(
                            text = stringResource(R.string.home_rows_hidden_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = NuvioTheme.colors.TextTertiary
                        )
                    }
                    if (upright && onEdit != null) {
                        Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))
                        editButton()
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RowPictures(pictures)
                if (onMenu != null) {
                    NuvioRowButton(
                        onClick = onMenu,
                        enabled = actionsEnabled && !isMoving
                    ) {
                        Icon(imageVector = Icons.Default.MoreVert, contentDescription = stringResource(R.string.arrange_home_row_menu))
                    }
                } else if (pictures.isNotEmpty() && !rememberIsCompact()) NoRowMenu()
                if (!upright) editButton()
                val toggleLabel = stringResource(
                    if (item.isDisabled) R.string.catalog_order_enable else R.string.catalog_order_disable
                )
                NuvioSwitchButton(
                    on = !item.isDisabled,
                    onToggle = {
                        if (actionsEnabled && !isMoving) onToggleEnabled()
                    },
                    label = toggleLabel
                )
                if (item.isPinnedToTop) {
                    NuvioRowButton(
                        onClick = onPinnedMoveAttempt,
                        enabled = actionsEnabled
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = stringResource(R.string.catalog_order_pinned),
                        )
                    }
                } else {
                    NuvioRowButton(
                        onClick = if (isMoving) onConfirmMove else onStartMove,
                        modifier = Modifier.rowDragHandle(),
                        enabled = isMoving || (item.canMove && actionsEnabled),
                        strong = isMoving
                    ) {
                        Icon(
                            imageVector = Icons.Default.Reorder,
                            contentDescription = stringResource(R.string.cd_reorder)
                        )
                    }
                }

            }
        }
    }
}

private fun String.toDisplayTypeLabel(): String {
    return replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
    }
}
