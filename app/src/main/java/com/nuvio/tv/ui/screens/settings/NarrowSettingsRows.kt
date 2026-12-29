package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.LocalNarrowMenu
import com.nuvio.tv.ui.components.NuvioMenuHeading
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.isRtlLayout

/*
 * Settings' own groups and rows as the narrow panel beside a page draws them (LocalNarrowMenu): the same calls, small
 * and with few words. A name or a note of their own for there is in [PANEL_WORDS].
 */

/** A group of settings in the narrow panel: its [title] over its rows. */
@Composable
internal fun NarrowSettingsGroup(title: String?, content: @Composable ColumnScope.() -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        if (!title.isNullOrBlank()) NuvioMenuHeading(title)
        content()
    }

/** The room between groups of settings: less in the narrow panel. */
@Composable
internal fun settingsGroupGap() = if (LocalNarrowMenu.current) NuvioTheme.spacing.sm else NuvioTheme.spacing.md

/** One setting in the narrow panel. [on]: a switch, at the row's end; else its [value], under its name. */
@Composable
internal fun NarrowSettingsRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    value: String? = null,
    on: Boolean? = null,
    icon: ImageVector? = null
) {
    val words = LocalRowsOnPages.current?.words?.get(title)
    NuvioMenuRow(
        words?.name?.let { stringResource(it) } ?: title, onClick = onClick, modifier = modifier.settingsSearchTarget(title, enabled), enabled = enabled,
        value = on?.let { stringResource(if (it) R.string.launcher_settings_on else R.string.launcher_settings_off) },
        description = value?.takeIf { it.isNotBlank() },
        hint = words?.note?.let { stringResource(it) }, leading = rowIcon(title, icon),
    )
}

/** A setting with steps in the narrow panel: Left and Right go down and up, OK up and round again ([onStep]'s wrap). */
@Composable
internal fun NarrowSettingsSteps(title: String, value: String, modifier: Modifier = Modifier, onStep: (by: Int, wrap: Boolean) -> Unit) {
    val left = if (isRtlLayout()) 1 else -1
    NarrowSettingsRow(
        title, { onStep(1, true) },
        modifier.onKeyEvent { event ->
            val by = when (event.key) { Key.DirectionLeft -> left; Key.DirectionRight -> -left; else -> return@onKeyEvent false }
            if (event.type == KeyEventType.KeyDown) onStep(by, false)
            true
        },
        value = value,
    )
}

/** A setting with a few [options] in the narrow panel ([NarrowSettingsSteps]). */
@Composable
internal fun <T> NarrowSettingsChoice(title: String, options: List<T>, selected: T, name: @Composable (T) -> String, onSelect: (T) -> Unit) =
    NarrowSettingsSteps(title, name(selected)) { by, wrap ->
        (options.getOrNull(options.indexOf(selected) + by) ?: if (wrap) options.first() else null)?.let(onSelect)
    }
