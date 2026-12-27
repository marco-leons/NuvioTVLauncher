package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.ui.components.NUVIO_OVERLAY_HEIGHT
import com.nuvio.tv.ui.components.ROW_FADE
import com.nuvio.tv.ui.components.clearOfFades
import com.nuvio.tv.ui.components.rowEdgeFade
import com.nuvio.tv.ui.components.skinControlRing
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * A row of [pieces] to put in order, drawn as they look where they belong. It handles the remote itself: Left and Right
 * choose a piece, OK picks it up, Left and Right then move it, OK puts it down. It takes the highlight when it opens.
 */
@Composable
internal fun <T : Enum<T>> ArrangeStrip(
    pieces: List<T>,
    chosen: T,
    onChoose: (T) -> Unit,
    /** The chosen piece goes where this one is. */
    onMoveTo: (T) -> Unit,
    isHidden: (T) -> Boolean,
    /** The chosen piece's name, for TalkBack. */
    spokenName: String,
    content: @Composable (T) -> Unit
) {
    var grabbed by remember { mutableStateOf(false) }
    var stripFocused by remember { mutableStateOf(false) }
    val at = pieces.indexOf(chosen).coerceAtLeast(0)
    val focus = remember { FocusRequester() }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { focus.requestFocusAfterFrames() }
    // The strip follows the chosen piece where the pieces are wider than the window.
    val fade = with(LocalDensity.current) { ROW_FADE.roundToPx() }
    LaunchedEffect(at) { if (at !in list.clearOfFades(fade)) list.animateScrollToItem(at, -fade) }
    fun moveTo(index: Int) { pieces.getOrNull(index)?.takeIf { it != chosen }?.let(onMoveTo) }
    fun step(by: Int) {
        if (grabbed) moveTo(at + by) else pieces.getOrNull(at + by)?.let(onChoose)
    }
    val place = stringResource(R.string.a11y_list_position, spokenName, at + 1, pieces.size)
    val moving = stringResource(R.string.iptv_gx_a11y_moving)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    LazyRow(
        state = list,
        modifier = Modifier
            .fillMaxWidth()
            .background(NuvioTheme.colors.Background, RoundedCornerShape(NuvioTheme.radii.lg))
            .border(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border, RoundedCornerShape(NuvioTheme.radii.lg))
            .rowEdgeFade(list)
            .onFocusChanged {
                stripFocused = it.isFocused
                if (!it.isFocused) grabbed = false
            }
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                val by = when (e.key) {
                    Key.DirectionLeft -> if (rtl) 1 else -1
                    Key.DirectionRight -> if (rtl) -1 else 1
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> 0
                    else -> return@onPreviewKeyEvent false
                }
                if (e.type == KeyEventType.KeyDown) {
                    if (by != 0) step(by) else if (e.nativeKeyEvent.repeatCount == 0) grabbed = !grabbed
                }
                true
            }
            .focusable()
            .semantics {
                contentDescription = if (grabbed) "$moving. $place" else place
                liveRegion = LiveRegionMode.Polite
            },
        contentPadding = PaddingValues(NuvioTheme.spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        itemsIndexed(pieces, key = { _, piece -> piece.name }) { index, piece ->
            PieceSlot(
                chosen = index == at,
                focused = stripFocused,
                grabbed = grabbed && index == at,
                hidden = isHidden(piece),
                modifier = Modifier.animateItem().mobileTap(onClick = { // Phone: tap a piece, then the place it goes
                    if (grabbed && index != at) { moveTo(index); grabbed = false } else { onChoose(piece); grabbed = true }
                })
            ) { content(piece) }
        }
    }
}

/** [item] in the place of [target], the ones between moving up. */
internal fun <T> List<T>.movedTo(item: T, target: T): List<T> {
    val to = indexOf(target)
    return toMutableList().also { it.remove(item); it.add(to, item) }
}

/** A piece's place in the strip: ringed when chosen, filled in the accent while carried, faded with a small mark on its corner when hidden. */
@Composable
private fun PieceSlot(chosen: Boolean, focused: Boolean, grabbed: Boolean, hidden: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(NuvioTheme.radii.lg)
    Box(
        modifier
            .background(if (grabbed) NuvioTheme.colors.Secondary.copy(alpha = 0.45f) else Color.Transparent, shape)
            .border(
                if (chosen) skinControlRing(NuvioTheme.spacing.xxs, alpha = if (focused) 1f else 0.4f, filled = true) // theme-check: ok: the piece the arrows are on, drawn over the bar
                else BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent),
                shape
            )
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.sm),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.height(NUVIO_OVERLAY_HEIGHT).alpha(if (hidden) 0.5f else 1f), contentAlignment = Alignment.Center) { content() }
        // Off the corner, like the notification dot, so what the piece is can still be seen.
        if (hidden) Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(NuvioTheme.spacing.xs, NuvioTheme.spacing.xs)
                .size(16.dp)
                .background(NuvioTheme.colors.Secondary, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = NuvioTheme.colors.OnSecondary, modifier = Modifier.size(10.dp))
        }
    }
}
