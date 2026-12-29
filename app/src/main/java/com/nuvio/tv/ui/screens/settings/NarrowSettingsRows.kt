package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.LocalNarrowMenu
import com.nuvio.tv.ui.components.LocalRowsInCard
import com.nuvio.tv.ui.components.NuvioMenuHeading
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.SettingSpotlight
import com.nuvio.tv.ui.components.narrowRowCorner
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.components.skinShape
import com.nuvio.tv.ui.theme.NuvioButtonColors
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.isRtlLayout

/*
 * Settings' own groups and rows as the narrow panel beside a page draws them (LocalNarrowMenu): the same calls, small
 * and with few words. A shorter name of their own for there is in [PANEL_NAMES].
 *
 * What stands at a row's end says what OK does: a switch turns something on or off, ‹ › goes through its values, an
 * arrow opens something, and nothing at all does what the row says at once (docs/SETTINGS.md).
 */

/**
 * A group of settings in the narrow panel: its [title] over one card with its rows. A group in a group has no card of
 * its own. Without any rows (they are all on the page's own panel) nothing of it is there.
 */
@Composable
internal fun NarrowSettingsGroup(title: String?, content: @Composable ColumnScope.() -> Unit) {
    val inside = LocalRowsInCard.current
    val room = NuvioTheme.spacing.xs
    Layout(
        content = {
            Box { if (!title.isNullOrBlank()) NuvioMenuHeading(title) }
            Box(if (inside) Modifier else Modifier.skinCard(skinShape(narrowRowCorner() + room), NuvioTheme.colors.BackgroundCard))
            Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)) {
                CompositionLocalProvider(LocalRowsInCard provides true) { content() }
            }
        }
    ) { (heading, card, rows), constraints ->
        val edge = if (inside) 0 else room.roundToPx()
        val width = constraints.maxWidth
        val name = heading.measure(Constraints(maxWidth = width))
        // As high as there is room for: some pages scroll inside their card
        val high = if (constraints.hasBoundedHeight) (constraints.maxHeight - name.height - 2 * edge).coerceAtLeast(0) else Constraints.Infinity
        val placed = rows.measure(Constraints(minWidth = width - 2 * edge, maxWidth = width - 2 * edge, maxHeight = high))
        if (placed.height == 0) return@Layout layout(width, 0) {}
        val behind = card.measure(Constraints.fixed(width, placed.height + 2 * edge))
        layout(width, name.height + behind.height) {
            name.placeRelative(0, 0)
            behind.placeRelative(0, name.height)
            placed.placeRelative(edge, name.height + edge)
        }
    }
}

/** A named part of a page's settings: a card of its own beside the page, a heading in Settings (none where its rows are only on the page). */
@Composable
internal fun SettingsPart(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    if (LocalNarrowMenu.current) return NarrowSettingsGroup(stringResource(title), content)
    if (!movedToPage()) SubHeading(stringResource(title))
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), content = content)
}

/** As high as the page, or in the narrow panel as high as the rows in it: a card there ends after its last row. */
@Composable
internal fun Modifier.fillSettingsPage(): Modifier = if (LocalNarrowMenu.current) fillMaxWidth() else fillMaxSize()

/** The room between groups of settings: less in the narrow panel. */
@Composable
internal fun settingsGroupGap() = if (LocalNarrowMenu.current) NuvioTheme.spacing.sm else NuvioTheme.spacing.md

/** What OK does on a row of the narrow panel, which the row shows at its end. */
internal enum class RowEnd {
    /** Does what the row says at once. */
    NOTHING,
    /** Opens a page, a list or a dialog. */
    OPENS,
    /** Left and Right go through its values. */
    STEPS
}

/**
 * One setting in the narrow panel. [on]: a switch; else its [value], beside its name or under it. [about]: the whole
 * explanation, at the panel's bottom while the row is highlighted and in a window of its own when OK is held.
 */
@Composable
internal fun NarrowSettingsRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    value: String? = null,
    on: Boolean? = null,
    icon: ImageVector? = null,
    about: String? = null,
    end: RowEnd = RowEnd.OPENS,
    /** Stands at the end instead of [end]'s own mark. */
    mark: (@Composable () -> Unit)? = null,
    /** Shows what the value looks like, in front of it (a colour). */
    sample: (@Composable () -> Unit)? = null,
    /** How far along its range a value with steps is, from 0 to 1. */
    share: Float? = null
) {
    val name = LocalRowsOnPages.current?.names?.get(title)?.let { stringResource(it) } ?: title
    val whole = settingAbout(title) ?: settingAbout(name) ?: about?.takeIf { it.isNotBlank() }
    val explain = rememberSettingAbout(name, whole, value = on?.let { onOrOff(it) } ?: value)
    val spot = SETTING_SPOTS.of(title)
    NuvioMenuRow(
        name, onClick = onClick, onLongClick = explain,
        modifier = modifier.onFocusChanged {
            if (it.isFocused) SettingSpotlight.lit = spot else if (SettingSpotlight.lit == spot) SettingSpotlight.lit = null
        }.settingsSearchTarget(title, enabled).then(if (on == null) Modifier else Modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(on) }),
        enabled = enabled,
        description = if (enabled) value?.takeIf { it.isNotBlank() } else LocalSettingNeed.current ?: whole, // It can't be highlighted, so it says so itself
        beside = if (end == RowEnd.STEPS && !value.isNullOrBlank()) { { StepValue(value, sample, share) } } else null,
        hint = whole, leading = rowIcon(title, icon),
        end = mark ?: when {
            on != null -> { { PanelSwitchMark(on) } }
            end == RowEnd.OPENS -> { { EndIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight) } }
            else -> null
        },
    )
}

/** A small mark at a row's end, quieter than its words. */
@Composable
internal fun EndIcon(icon: ImageVector) =
    Icon(icon, contentDescription = null, tint = LocalContentColor.current.copy(alpha = 0.6f), modifier = Modifier.size(NuvioTheme.spacing.lg))

/** The value of a setting with steps, between the two ways it goes: with a [sample] of it, or a thin line that says how far along it is. */
@Composable
private fun StepValue(value: String, sample: (@Composable () -> Unit)?, share: Float?) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    val quiet = LocalContentColor.current.copy(alpha = 0.6f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = quiet, modifier = Modifier.size(NuvioTheme.spacing.lg))
        if (sample != null) Box(Modifier.padding(end = NuvioTheme.spacing.xs)) { sample() }
        Text(value, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = quiet, modifier = Modifier.size(NuvioTheme.spacing.lg))
    }
    if (share != null) Box(
        Modifier.width(SWITCH_WIDE).height(NuvioTheme.spacing.xxs).clip(CircleShape).background(quiet.copy(alpha = 0.25f)), contentAlignment = Alignment.CenterStart
    ) { Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).height(NuvioTheme.spacing.xxs).background(quiet)) }
}

/** A dot of a colour, for a setting that picks one. */
@Composable
internal fun ColorDot(color: Color) =
    Box(Modifier.size(NuvioTheme.spacing.md).clip(CircleShape).background(color).border(NuvioTheme.spacing.hairline, LocalContentColor.current.copy(alpha = 0.4f), CircleShape))

/** A small switch in the row's own colours, so it stands out on the highlight too. */
@Composable
private fun PanelSwitchMark(on: Boolean) {
    val lit = LocalContentColor.current != NuvioTheme.colors.TextPrimary // The highlight has words of another colour
    val ink = LocalContentColor.current
    val track = when {
        on && lit -> ink
        on -> NuvioTheme.colors.Secondary
        else -> ink.copy(alpha = 0.25f)
    }
    val knob = when {
        on && lit -> NuvioButtonColors.focusedContainer
        on -> NuvioTheme.colors.OnSecondary
        else -> ink.copy(alpha = 0.7f)
    }
    Box(
        Modifier.width(SWITCH_WIDE).height(NuvioTheme.spacing.lg + NuvioTheme.spacing.xs).clip(CircleShape).background(track).padding(NuvioTheme.spacing.xxs),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
    ) { Box(Modifier.size(NuvioTheme.spacing.lg).clip(CircleShape).background(knob)) }
}

private val SWITCH_WIDE = 34.dp

/** A setting with steps in the narrow panel: Left and Right go down and up, OK up and round again ([onStep]'s wrap). */
@Composable
internal fun NarrowSettingsSteps(title: String, value: String, modifier: Modifier = Modifier, about: String? = null, sample: (@Composable () -> Unit)? = null, share: Float? = null, enabled: Boolean = true, onStep: (by: Int, wrap: Boolean) -> Unit) {
    val left = if (isRtlLayout()) 1 else -1
    NarrowSettingsRow(
        title, { onStep(1, true) },
        modifier.onKeyEvent { event ->
            val by = when (event.key) { Key.DirectionLeft -> left; Key.DirectionRight -> -left; else -> return@onKeyEvent false }
            if (event.type == KeyEventType.KeyDown) onStep(by, false)
            true
        },
        value = value, about = about, end = RowEnd.STEPS, enabled = enabled, sample = sample, share = share,
    )
}

/** A setting with a few [options] in the narrow panel ([NarrowSettingsSteps]). */
@Composable
internal fun <T> NarrowSettingsChoice(title: String, options: List<T>, selected: T, name: @Composable (T) -> String, about: String? = null, modifier: Modifier = Modifier, sample: (@Composable (T) -> Unit)? = null, onSelect: (T) -> Unit) =
    NarrowSettingsSteps(title, name(selected), modifier, about, sample?.let { { it(selected) } }) { by, wrap ->
        (options.getOrNull(options.indexOf(selected) + by) ?: if (wrap) options.first() else null)?.let(onSelect)
    }

/** Two names in one pill, the one in use lit: a setting with two values, which OK goes between. */
@Composable
internal fun PairMark(first: String, second: String, isSecond: Boolean) {
    val ink = LocalContentColor.current
    val lit = ink != NuvioTheme.colors.TextPrimary
    @Composable
    fun Half(text: String, used: Boolean) = Text(
        text,
        Modifier.clip(CircleShape)
            .background(if (!used) Color.Transparent else if (lit) ink else NuvioTheme.colors.Secondary)
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xxs),
        style = MaterialTheme.typography.labelMedium, maxLines = 1,
        color = if (!used) ink.copy(alpha = 0.7f) else if (lit) NuvioButtonColors.focusedContainer else NuvioTheme.colors.OnSecondary
    )
    Row(Modifier.clip(CircleShape).background(ink.copy(alpha = 0.12f)).padding(NuvioTheme.spacing.xxs)) {
        Half(first, !isSecond)
        Half(second, isSecond)
    }
}
