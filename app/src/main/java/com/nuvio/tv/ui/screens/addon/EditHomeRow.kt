@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.addon

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.INSTALLED_APPS_CATALOG_KEY
import com.nuvio.tv.core.image.sizedHomeArtworkUrl
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.mobile.mobileDp
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.mobile.rowDragHandle
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.NuvioRowButton
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.util.tryRequestFocus

private const val PICTURE_WIDTH = 200
private const val PLAIN_TILES = 8
private const val DIMMED = 0.35f
private val DASH = 10.dp

/** How one row of Edit Home stands at the moment. */
internal class EditRowState(
    val moving: Boolean,
    /** Another row is being moved, or a new one picked. */
    val dimmed: Boolean,
    /** Its buttons are those behind More. */
    val showsMore: Boolean,
    /** "Place 3 of 8", while it moves. */
    val place: String,
    /** A line beside its source: nothing to show now, or fixed at the top. */
    val note: String?
)

/**
 * A row as Home shows it, a bit smaller. Nothing is drawn around it until it has the highlight: then its buttons are
 * there, with the highlight on Move. A finger gets the three dots and the lines to drag it by instead.
 */
@Composable
internal fun EditHomeRow(
    item: CatalogOrderItem,
    source: String,
    pictures: List<String>,
    /** What stands on its tiles in place of pictures: the Apps row's apps. */
    names: List<String>,
    state: EditRowState,
    actions: RowActions,
    move: FocusRequester,
    onMove: () -> Unit,
    onMore: (Boolean) -> Unit,
    onMenu: () -> Unit,
    onFocused: () -> Unit,
    onAddLit: (Boolean) -> Unit
) {
    val touch = rememberIsPhoneDevice()
    var focused by remember { mutableStateOf(false) }
    val lit = state.moving || (!touch && !state.dimmed && (focused || state.showsMore))
    val shape = RoundedCornerShape(NuvioTheme.radii.lg)
    val room = NuvioTheme.spacing.md
    Column(
        Modifier.fillMaxWidth()
            .alpha(if (state.dimmed) DIMMED else 1f)
            .onFocusChanged { focused = it.hasFocus; if (it.hasFocus) onFocused() }
            .focusProperties {
                onEnter = { if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) move.tryRequestFocus() }
            }
            .focusGroup()
            .then(if (lit) Modifier.background(NuvioTheme.colors.BackgroundElevated, shape).border(NuvioTheme.spacing.xxs, NuvioTheme.colors.FocusRing, shape) else Modifier)
            .padding(room),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            RowName(item.catalogName, listOfNotNull(source.takeIf { it.isNotBlank() }, state.note).joinToString(" · "), Modifier.weight(1f))
            if (state.moving) Text(state.place, Modifier.padding(horizontal = NuvioTheme.spacing.sm), style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.Secondary, maxLines = 1)
            when {
                touch -> FingerButtons(state, item.isPinnedToTop, onMenu, onMove)
                else -> Box(contentAlignment = Alignment.CenterEnd) {
                    // The buttons that go away stay until the highlight is on the new ones, or it would jump to another row.
                    var inMore by remember { mutableStateOf(false) }
                    RowButtons(state, item, actions, move, lit && !state.showsMore, Modifier.focusProperties { canFocus = !inMore }, onMove, onMore, onAddLit)
                    if (state.showsMore) MoreButtons(actions, Modifier.onFocusChanged { inMore = it.hasFocus }, onBack = {
                        inMore = false
                        move.tryRequestFocus()
                        onMore(false)
                    })
                }
            }
        }
        RowPictures(pictures, names, item.icon, plain = item.liveRow != null || (item.addonId.isEmpty() && pictures.isEmpty()))
    }
}

@Composable
private fun RowName(name: String, line: String, modifier: Modifier) {
    val title: @Composable (Modifier) -> Unit = {
        Text(name, it, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val under: @Composable (Modifier) -> Unit = {
        if (line.isNotEmpty()) Text(line, it, style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (com.nuvio.tv.mobile.rememberIsCompact()) Column(modifier) { title(Modifier); under(Modifier) }
    else Row(modifier, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
        title(Modifier.weight(2f, fill = false))
        under(Modifier.weight(1f, fill = false))
    }
}

/** Move, Add Below, Remove and More. They keep their room while they aren't seen, so no row changes size under the highlight. */
@Composable
private fun RowButtons(
    state: EditRowState, item: CatalogOrderItem, actions: RowActions, move: FocusRequester, lit: Boolean, modifier: Modifier,
    onMove: () -> Unit, onMore: (Boolean) -> Unit, onAddLit: (Boolean) -> Unit
) = Row(modifier.alpha(if (lit) 1f else 0f), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
    @Composable fun button(@StringRes label: Int, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, primary: Boolean = false) =
        NuvioActionButton(stringResource(label), onClick, modifier, icon = icon, primary = primary, compact = true)
    button(if (state.moving) R.string.edit_home_drop else R.string.edit_home_move, onMove, Modifier.focusRequester(move), primary = state.moving)
    if (state.moving) return@Row
    button(R.string.edit_home_add_below, actions.add, Modifier.onFocusChanged { onAddLit(it.isFocused) })
    button(R.string.edit_home_remove, actions.remove)
    if (actions.more.isNotEmpty()) button(R.string.edit_home_row_more, { onMore(true) })
}

/** What More changes the buttons into. Back changes them back. */
@Composable
private fun MoreButtons(actions: RowActions, modifier: Modifier, onBack: () -> Unit) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
    val first = remember { FocusRequester() }
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { first.requestFocusAfterFrames(0) }
    NuvioActionButton(stringResource(R.string.action_back), onBack, compact = true)
    actions.more.forEachIndexed { index, (label, act) ->
        NuvioActionButton(stringResource(label), act, if (index == 0) Modifier.focusRequester(first) else Modifier, compact = true)
    }
}

@Composable
private fun FingerButtons(state: EditRowState, pinned: Boolean, onMenu: () -> Unit, onMove: () -> Unit) {
    if (!state.moving) NuvioRoundButton(Icons.Default.MoreVert, stringResource(R.string.arrange_home_row_menu), onMenu)
    if (!pinned) NuvioRowButton(onClick = onMove, modifier = Modifier.rowDragHandle(), strong = state.moving) {
        Icon(Icons.Default.Reorder, contentDescription = stringResource(R.string.cd_reorder))
    }
}

/** A row's posters, small. Without any it shows [names] on tiles, or [icon] when the row has no posters by nature ([plain]). */
@Composable
internal fun RowPictures(pictures: List<String>, names: List<String>, icon: ImageVector, plain: Boolean, height: Dp = mobileDp(104.dp, 92.dp)) {
    val shape = RoundedCornerShape(NuvioTheme.radii.sm)
    LazyRow( // clip-check: ok: only pictures, nothing in it takes the highlight
        Modifier.fillMaxWidth().height(height).clip(shape),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
        userScrollEnabled = rememberIsPhoneDevice()
    ) {
        when {
            pictures.isNotEmpty() -> items(pictures) { picture ->
                AsyncImage(
                    model = sizedHomeArtworkUrl(picture, PICTURE_WIDTH), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.height(height).aspectRatio(2f / 3f).skinCard(shape, NuvioTheme.colors.BackgroundCard)
                )
            }
            names.isNotEmpty() -> items(names) { name ->
                Box(Modifier.height(height).aspectRatio(16f / 9f).skinCard(shape, NuvioTheme.colors.BackgroundCard).padding(NuvioTheme.spacing.sm), Alignment.Center) {
                    Text(name, style = MaterialTheme.typography.labelLarge, color = NuvioTheme.colors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            else -> items(if (plain) PLAIN_TILES else ROW_PICTURES) {
                Box(Modifier.height(height).aspectRatio(if (plain) 16f / 9f else 2f / 3f).skinCard(shape, NuvioTheme.colors.BackgroundCard), Alignment.Center) {
                    if (plain) Icon(icon, contentDescription = null, tint = NuvioTheme.colors.TextTertiary, modifier = Modifier.size(NuvioTheme.spacing.xxl))
                }
            }
        }
    }
}

/** What stands on the tiles of a row that has no posters to show here. */
internal val CatalogOrderItem.icon: ImageVector get() = rowIcon(liveRow?.kind, key)

/** The same by the [kind] of a [HomeLiveRow], or for any other row by its key. */
internal fun rowIcon(kind: String?, key: String): ImageVector = when (kind) {
    HomeLiveRow.KIND_SPORTS -> Icons.Default.EmojiEvents
    HomeLiveRow.KIND_CHANNELS -> Icons.Default.LiveTv
    HomeLiveRow.KIND_MUSIC -> Icons.Default.LibraryMusic
    HomeLiveRow.KIND_NUTUBE -> Icons.Default.PlayArrow
    null -> if (key == INSTALLED_APPS_CATALOG_KEY) Icons.Default.Apps else Icons.Default.PlayArrow
    else -> Icons.Default.Movie
}

/**
 * The place a new row goes to: a dashed gap in Home. While [picking] it shows the row that is highlighted below, as it
 * would stand there. [scrollTo]: the page scrolls to it. [onAdd] is for a finger, which looks first and adds after.
 */
@Composable
internal fun NewRowSpot(picking: Boolean, scrollTo: Boolean, offer: RowOffer?, pictures: List<String>, onAdd: (() -> Unit)?) {
    val here = remember { BringIntoViewRequester() }
    if (scrollTo) LaunchedEffect(picking) {
        repeat(2) { withFrameNanos { } } // The picker takes its room first.
        here.bringIntoView()
    }
    val line = NuvioTheme.colors.FocusRing
    val corner = NuvioTheme.radii.lg
    val width = NuvioTheme.spacing.xxs
    Column(
        Modifier.fillMaxWidth().padding(vertical = NuvioTheme.spacing.xs).bringIntoViewRequester(here)
            .drawBehind {
                val dash = DASH.toPx()
                drawRoundRect(line, cornerRadius = CornerRadius(corner.toPx()), style = Stroke(width.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.7f))))
            }
            .padding(NuvioTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        if (offer == null) Box(Modifier.fillMaxWidth().heightIn(min = if (picking) mobileDp(140.dp, 92.dp) else 40.dp), Alignment.Center) {
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Add, contentDescription = null, tint = line)
                Text(stringResource(R.string.edit_home_gap), style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextPrimary)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
                RowName(offer.title, offer.line, Modifier.weight(1f))
                Text(stringResource(R.string.edit_home_preview), style = MaterialTheme.typography.labelLarge, color = NuvioTheme.colors.Secondary, maxLines = 1)
                if (onAdd != null) NuvioActionButton(stringResource(R.string.edit_home_add_here), onAdd, icon = Icons.Default.Add, primary = true, compact = true)
            }
            RowPictures(pictures, emptyList(), Icons.Default.Movie, plain = false)
        }
    }
}
