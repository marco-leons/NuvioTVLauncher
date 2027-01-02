package com.nuvio.tv.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.LocalNarrowMenu
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioPageTop
import com.nuvio.tv.ui.components.StillWindow
import com.nuvio.tv.ui.components.TvReorderList
import com.nuvio.tv.ui.components.listEdgeFade
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.navigation.EditHomeTransition
import com.nuvio.tv.ui.screens.addon.KeyHints
import com.nuvio.tv.ui.screens.addon.RowPictures
import com.nuvio.tv.ui.screens.addon.rememberRowsArrival
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.ignoreHeldSelect
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import com.nuvio.tv.ui.util.tryRequestFocus

/** One thing in the order that [EditListPage] changes. */
internal class EditLine(
    val key: String,
    val name: String,
    val icon: ImageVector?,
    val on: Boolean,
    /** A few words beside its name; a hidden one says so itself. */
    val about: String = "",
    /** What its second button says, when it is not Show or Hide. */
    val choice: String? = null,
    val canToggle: Boolean = true,
    /** Its icon where that is one of the side menu's own pictures. */
    val iconRes: Int? = null,
    /** A third button, for what only this one has. */
    val extra: (@Composable () -> Unit)? = null,
    val onToggle: () -> Unit
)

/** A hidden row's tiles. */
private const val HIDDEN_TILES = 0.35f

/**
 * Edit Home for a page whose rows, tabs or icons are fixed: over the whole screen, each is moved, shown and hidden where
 * it stands, and kept at once. [tiles]: the lines are rows of a page, drawn as such. [onMove]: one was dropped so many
 * places further. [onReset] puts the usual order back.
 */
@Composable
internal fun EditListPage(
    title: String,
    about: String,
    lines: List<EditLine>,
    tiles: Boolean,
    onMove: (key: String, by: Int) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit
) {
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    val leave = { shown.targetState = false }
    LaunchedEffect(shown.isIdle, shown.currentState) { if (shown.isIdle && !shown.currentState && !shown.targetState) onClose() }
    Dialog(onDismissRequest = leave, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        StillWindow(barHidden = true)
        CompositionLocalProvider(LocalNarrowMenu provides false) {
            AnimatedVisibility(shown, enter = EditHomeTransition.pageIn, exit = EditHomeTransition.pageOut) {
                EditListContent(title, about, lines, tiles, onMove, onReset, onDone = leave)
            }
        }
    }
}

@Composable
internal fun EditListContent(
    title: String,
    about: String,
    lines: List<EditLine>,
    tiles: Boolean,
    onMove: (key: String, by: Int) -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit
) {
    var moving by remember { mutableStateOf<String?>(null) }
    val keys = lines.map { it.key }
    var order by remember(keys) { mutableStateOf(keys) } // While one moves, and until the new order comes back in lines
    val sorted = order.mapNotNull { key -> lines.firstOrNull { it.key == key } }
    val scroll = rememberScrollState()
    val arrival = rememberRowsArrival(ready = true)
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { start.requestFocusAfterFrames() }
    val side = NuvioTheme.spacing.xxl
    val inner = NuvioTheme.spacing.md
    Column(Modifier.fillMaxSize().pageBackground().ignoreHeldSelect()) {
        Box(Modifier.padding(start = side + inner, end = side + inner, top = NuvioTheme.spacing.xl, bottom = NuvioTheme.spacing.sm)) {
            NuvioPageTop(
                title,
                subtitle = lines.firstOrNull { it.key == moving }?.let { stringResource(R.string.edit_home_moving, it.name) } ?: about,
                actions = {
                    if (moving != null) return@NuvioPageTop
                    NuvioActionButton(stringResource(R.string.popout_edit_usual), onReset, icon = Icons.Default.RestartAlt)
                    NuvioActionButton(stringResource(R.string.collections_editor_done), onDone, icon = Icons.Default.Check)
                }
            )
        }
        TvReorderList(
            items = sorted,
            key = { it.key },
            canMove = { moving == null },
            movingKey = moving,
            onStartMove = { moving = it },
            onMoveBy = { key, by ->
                (order.indexOf(key) + by).takeIf { it in order.indices }?.also { to -> order = (order - key).toMutableList().apply { add(to, key) } }
            },
            onConfirmMove = { key ->
                moving = null
                val by = order.indexOf(key) - keys.indexOf(key)
                if (by != 0) onMove(key, by)
            },
            onCancelMove = {
                moving = null
                order = keys
            },
            modifier = Modifier.weight(1f).fillMaxWidth().listEdgeFade(scroll),
            scrollState = scroll,
            rowSpacing = NuvioTheme.spacing.xs,
            contentPadding = PaddingValues(start = side, end = side, top = NuvioTheme.spacing.xs, bottom = NuvioTheme.spacing.xl),
            useHeaderAwareBringIntoView = true,
            scrollToTopOnEdgeItem = true
        ) { line, isMoving, onStartMove, onConfirmMove ->
            val index = sorted.indexOf(line)
            Column(arrival.modifier(index)) {
                EditLineRow(
                    line, tiles, isMoving, dimmed = moving != null && !isMoving, place = stringResource(R.string.edit_home_place, index + 1, lines.size),
                    move = if (index == 0 && moving == null) start else remember { FocusRequester() },
                    onMove = if (isMoving) onConfirmMove else onStartMove
                )
            }
        }
        KeyHints(moving != null, Modifier.padding(horizontal = side + inner, vertical = NuvioTheme.spacing.sm))
    }
}

/** Looks like a row of Edit Home: nothing around it until it has the highlight, and then its buttons, starting at Move. */
@Composable
private fun EditLineRow(line: EditLine, tiles: Boolean, moving: Boolean, dimmed: Boolean, place: String, move: FocusRequester, onMove: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit = moving || (focused && !dimmed)
    val shape = RoundedCornerShape(NuvioTheme.radii.lg)
    Column(
        Modifier.fillMaxWidth()
            .alpha(if (dimmed) HIDDEN_TILES else 1f)
            .onFocusChanged { focused = it.hasFocus }
            .focusProperties {
                onEnter = { if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) move.tryRequestFocus() }
            }
            .focusGroup()
            .then(if (lit) Modifier.background(NuvioTheme.colors.BackgroundElevated, shape).border(NuvioTheme.spacing.xxs, NuvioTheme.colors.FocusRing, shape) else Modifier)
            .padding(NuvioTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
            val picture = line.icon?.let { rememberVectorPainter(it) } ?: line.iconRes?.let { rememberRawSvgPainter(it) }
            if (picture != null) Icon(picture, contentDescription = null, tint = if (line.on) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextTertiary, modifier = Modifier.size(NuvioTheme.spacing.xl))
            Text(
                line.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (line.on) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextTertiary
            )
            Text(
                if (moving) place else line.about.ifEmpty { if (line.on) "" else stringResource(R.string.popout_edit_hidden) }, Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = if (moving) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            // They keep their room while they aren't seen, so no row changes size under the highlight.
            Row(Modifier.alpha(if (lit) 1f else 0f), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
                NuvioActionButton(stringResource(if (moving) R.string.edit_home_drop else R.string.edit_home_move), onMove, Modifier.focusRequester(move), primary = moving, compact = true)
                if (!moving) {
                    NuvioActionButton(
                        line.choice ?: stringResource(if (line.on) R.string.launcher_settings_hide else R.string.launcher_settings_show), line.onToggle,
                        enabled = line.canToggle, compact = true
                    )
                    line.extra?.invoke()
                }
            }
        }
        if (tiles && line.icon != null) Box(Modifier.alpha(if (line.on) 1f else HIDDEN_TILES)) { RowPictures(emptyList(), emptyList(), line.icon, plain = true, height = TILE_HEIGHT) }
    }
}

private val TILE_HEIGHT = 64.dp
