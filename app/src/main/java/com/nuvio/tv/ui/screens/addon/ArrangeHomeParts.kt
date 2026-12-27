@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.addon

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.homerows.HomeListRow
import com.nuvio.tv.core.homerows.HomeRowShuffle
import com.nuvio.tv.core.homerows.combinedWith
import com.nuvio.tv.core.image.sizedHomeArtworkUrl
import com.nuvio.tv.mobile.rememberIsCompact
import com.nuvio.tv.mobile.rowDragHandle
import com.nuvio.tv.ui.components.NuvioChoice
import com.nuvio.tv.ui.components.NuvioChoiceMenu
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioPageTop
import com.nuvio.tv.ui.components.NuvioRowButton
import com.nuvio.tv.ui.components.NuvioSwitchButton
import com.nuvio.tv.ui.components.TvReorderList
import com.nuvio.tv.ui.screens.collection.NuvioTextField
import com.nuvio.tv.ui.screens.settings.settingsArrowRoom
import com.nuvio.tv.ui.theme.NuvioTheme

private const val PICTURE_WIDTH = 200
private const val NAME_MOST = 80
private val PICTURE_HEIGHT = 66.dp

/** The first posters of a row, so it is recognised at a glance; none on a phone, where the name needs the room. */
@Composable
internal fun RowPictures(pictures: List<String>) {
    if (pictures.isEmpty() || rememberIsCompact()) return
    Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
        pictures.forEach { picture ->
            AsyncImage(
                model = sizedHomeArtworkUrl(picture, PICTURE_WIDTH),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.height(PICTURE_HEIGHT).aspectRatio(2f / 3f).clip(RoundedCornerShape(NuvioTheme.radii.xs))
            )
        }
    }
}

/** The room of the three dots on a row without them, so its pictures stand under those of the other rows. */
@Composable
internal fun NoRowMenu() = NuvioRowButton(onClick = {}, modifier = Modifier.alpha(0f).focusProperties { canFocus = false }.clearAndSetSemantics {}, enabled = false) {
    Icon(Icons.Default.MoreVert, contentDescription = null)
}

/** What can be done with a row besides moving it and turning it off; null for a row with nothing more. */
internal class RowActions(
    val options: (() -> Unit)?,
    val rename: (() -> Unit)?,
    val sortApps: (() -> Unit)?,
    val shuffle: (() -> Unit)?,
    val combine: (() -> Unit)?,
    val takeApart: (() -> Unit)?,
    val remove: (() -> Unit)?
) {
    val any: Boolean get() = listOf(options, rename, sortApps, shuffle, combine, takeApart, remove).any { it != null }
}

@Composable
internal fun RowMenu(item: CatalogOrderItem, actions: RowActions, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val rows = listOf(
        R.string.home_rows_edit to actions.options,
        R.string.arrange_home_sort_apps to actions.sortApps,
        R.string.arrange_home_rename to actions.rename,
        R.string.arrange_home_shuffle to actions.shuffle,
        R.string.arrange_home_combine to actions.combine,
        R.string.arrange_home_take_apart to actions.takeApart,
        R.string.add_row_remove to actions.remove
    ).filter { it.second != null }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    NuvioMenuDialog(title = item.catalogName, onDismiss = onDismiss) {
        rows.forEachIndexed { index, (label, act) ->
            NuvioMenuRow(
                stringResource(label),
                onClick = { onDismiss(); act?.invoke() },
                modifier = if (index == 0) Modifier.focusRequester(first) else Modifier
            )
        }
    }
}

/** How often [row] gets another order, or never. */
@Composable
internal fun ShuffleRowMenu(row: HomeListRow, onPick: (HomeRowShuffle?) -> Unit, onDismiss: () -> Unit) = NuvioChoiceMenu(
    title = stringResource(R.string.arrange_home_shuffle),
    choices = listOf(
        NuvioChoice<HomeRowShuffle?>(null, stringResource(R.string.launcher_settings_off)),
        NuvioChoice(HomeRowShuffle.DAILY, stringResource(R.string.arrange_home_shuffle_daily)),
        NuvioChoice(HomeRowShuffle.WEEKLY, stringResource(R.string.arrange_home_shuffle_weekly))
    ),
    selected = row.shuffle,
    onPick = { onPick(it); onDismiss() },
    onDismiss = onDismiss
)

/** The other rows from lists and filters that fit in [row]; the one picked goes into it. */
@Composable
internal fun CombineRowMenu(row: HomeListRow, rows: List<HomeListRow>, onPick: (HomeListRow) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val others = remember(row, rows) { rows.filter { it.id != row.id && row.combinedWith(it) != null } }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    NuvioMenuDialog(
        title = row.name,
        subtitle = stringResource(if (others.isEmpty()) R.string.arrange_home_combine_none else R.string.arrange_home_combine_sub),
        onDismiss = onDismiss
    ) {
        others.forEachIndexed { index, other ->
            NuvioMenuRow(other.name, onClick = { onPick(other); onDismiss() }, modifier = if (index == 0) Modifier.focusRequester(first) else Modifier)
        }
        if (others.isEmpty()) NuvioMenuRow(stringResource(R.string.action_close), onClick = onDismiss, modifier = Modifier.focusRequester(first))
    }
}

@Composable
internal fun RenameRowDialog(item: CatalogOrderItem, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(item.catalogName) }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.arrange_home_rename), width = 460.dp) {
        NuvioTextField(text, { text = it.take(NAME_MOST) }, Modifier.fillMaxWidth(), focusRequester = field)
        NuvioMenuRow(stringResource(R.string.app_rename_save), onClick = { onSave(text); onDismiss() }, enabled = text.isNotBlank())
        if (!item.canRemove) NuvioMenuRow(stringResource(R.string.arrange_home_rename_reset), onClick = { onSave(null); onDismiss() })
    }
}

/** One line of [SortNames]; [on] is null for one that has no switch. */
internal data class SortName(val key: String, val name: String, val detail: String = "", val on: Boolean? = null, val canMove: Boolean = true)

/** The Apps row opened: its apps in Home's order, moved like the rows. Each step is kept at once; Back while moving puts the app back. */
@Composable
internal fun SortAppsPage(viewModel: ArrangeHomeViewModel, onBack: () -> Unit) {
    val apps by viewModel.apps.collectAsState()
    var moving by remember { mutableStateOf<String?>(null) }
    var from by remember { mutableIntStateOf(0) }
    val side = if (rememberIsCompact()) NuvioTheme.spacing.lg else NuvioTheme.spacing.xxxl
    BackHandler(enabled = moving == null, onBack = onBack)
    fun at(key: String) = apps.indexOfFirst { it.packageName == key }
    SortNames(
        names = apps.map { SortName(it.packageName, it.label) },
        moving = moving,
        onStart = { from = at(it); moving = it },
        onMoveBy = viewModel::moveApp,
        onDrop = { moving = null },
        onCancel = {
            moving?.let { key ->
                val now = at(key)
                repeat(kotlin.math.abs(from - now)) { viewModel.moveApp(key, if (from < now) -1 else 1) }
            }
            moving = null
        },
        padding = PaddingValues(start = side, end = side, top = NuvioTheme.spacing.xl, bottom = NuvioTheme.spacing.xxxl),
        header = { Box(Modifier.padding(bottom = NuvioTheme.spacing.lg)) { NuvioPageTop(stringResource(R.string.arrange_home_sort_apps)) } }
    )
}

/** Names in an order of the user's own: picked up by the lines at the end, with a switch where one can be off. */
@Composable
internal fun SortNames(
    names: List<SortName>,
    moving: String?,
    onStart: (String) -> Unit,
    onMoveBy: (String, Int) -> Int?,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
    padding: PaddingValues,
    onToggle: (String) -> Unit = {},
    header: (@Composable () -> Unit)? = null
) {
    val scroll = rememberScrollState()
    TvReorderList(
        items = names,
        key = { it.key },
        canMove = { it.canMove && moving == null },
        movingKey = moving,
        onStartMove = onStart,
        onMoveBy = onMoveBy,
        onConfirmMove = { onDrop() },
        onCancelMove = onCancel,
        modifier = Modifier.fillMaxSize().settingsArrowRoom(scroll),
        scrollState = scroll,
        rowSpacing = NuvioTheme.spacing.md,
        contentPadding = padding,
        header = header,
        useHeaderAwareBringIntoView = true,
        scrollToTopOnEdgeItem = true
    ) { line, isMoving, onStartMove, onConfirm ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            Column(Modifier.weight(1f)) {
                Text(
                    line.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (line.on == false) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextPrimary
                )
                if (line.detail.isNotBlank()) Text(
                    line.detail, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = NuvioTheme.colors.TextSecondary
                )
            }
            if (line.on != null) NuvioSwitchButton(on = line.on, onToggle = { if (moving == null) onToggle(line.key) })
            NuvioRowButton(
                onClick = if (isMoving) onConfirm else onStartMove, modifier = Modifier.rowDragHandle(), enabled = isMoving || line.canMove, strong = isMoving
            ) {
                Icon(Icons.Default.Reorder, contentDescription = stringResource(R.string.cd_reorder))
            }
        }
    }
}
