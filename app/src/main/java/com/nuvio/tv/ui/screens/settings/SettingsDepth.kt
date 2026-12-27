package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AdvancedArea
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames

/**
 * How much of Settings is shown. Advanced: [all] of it. Essential: the everyday settings, and those of the [areas] whose
 * advanced settings are on. A page hides what's advanced unless [shows] says so, and ends with its [AdvancedAreaRows].
 */
internal class SettingsDepth(
    val all: Boolean = true,
    val areas: Set<AdvancedArea> = emptySet(),
    val onChange: (AdvancedArea, Boolean) -> Unit = { _, _ -> },
    /** The switch just pressed: it keeps the highlight while its page is drawn anew with more or fewer settings. */
    val pressed: MutableState<AdvancedArea?> = mutableStateOf(null),
) {
    fun shows(area: AdvancedArea): Boolean = all || area in areas
}

/** Everything, unless Settings (or a page's panel in the side menu) says otherwise. */
internal val LocalSettingsDepth = staticCompositionLocalOf { SettingsDepth() }

/** The [SettingsDepth] of the profile in use; [essential]: Settings are in Essential. */
@Composable
internal fun rememberSettingsDepth(viewModel: ExperienceModeSettingsViewModel, essential: Boolean): SettingsDepth {
    val areas by viewModel.advancedAreas.collectAsStateWithLifecycle(initialValue = emptySet())
    val pressed = remember { mutableStateOf<AdvancedArea?>(null) }
    return remember(viewModel, essential, areas) {
        SettingsDepth(all = !essential, areas = areas, onChange = viewModel::setAreaAdvanced, pressed = pressed)
    }
}

/** The key of the list item that holds a page's [AdvancedAreaRows]. */
internal const val ADVANCED_AREAS_KEY = "advanced_areas"

/** The end of a page in Essential: a switch for each of [areas] that shows its advanced settings here. */
@Composable
internal fun AdvancedAreaRows(vararg areas: AdvancedArea) {
    if (LocalSettingsDepth.current.all) return
    SettingsGroupCard(title = stringResource(R.string.advanced_areas_title)) {
        areas.forEach { AdvancedAreaRow(it) }
    }
}

/** One area's switch. */
@Composable
internal fun AdvancedAreaRow(area: AdvancedArea, modifier: Modifier = Modifier) {
    val depth = LocalSettingsDepth.current
    val on = depth.shows(area)
    val focus = remember { FocusRequester() }
    val inSight = remember { BringIntoViewRequester() }
    LaunchedEffect(on) {
        if (depth.pressed.value != area) return@LaunchedEffect
        depth.pressed.value = null
        focus.requestFocusAfterFrames()
        inSight.bringIntoView()
    }
    SettingsToggleRow(
        title = stringResource(area.title),
        subtitle = stringResource(area.summary),
        checked = on,
        onToggle = {
            depth.pressed.value = area
            depth.onChange(area, !on)
        },
        modifier = modifier.focusRequester(focus).bringIntoViewRequester(inSight)
    )
}

@get:StringRes
internal val AdvancedArea.title: Int
    get() = when (this) {
        AdvancedArea.POSTERS -> R.string.advanced_area_posters
        AdvancedArea.TITLE_PAGES -> R.string.advanced_area_title_pages
        AdvancedArea.PLAYBACK -> R.string.advanced_area_playback
        AdvancedArea.SIDE_MENU -> R.string.advanced_area_side_menu
        AdvancedArea.LAUNCHER -> R.string.advanced_area_launcher
        AdvancedArea.LIVE_TV -> R.string.advanced_area_live_tv
        AdvancedArea.NUTUBE -> R.string.advanced_area_nutube
        AdvancedArea.MUSIC -> R.string.advanced_area_music
    }

@get:StringRes
internal val AdvancedArea.summary: Int
    get() = when (this) {
        AdvancedArea.POSTERS -> R.string.advanced_area_posters_sub
        AdvancedArea.TITLE_PAGES -> R.string.advanced_area_title_pages_sub
        AdvancedArea.PLAYBACK -> R.string.advanced_area_playback_sub
        AdvancedArea.SIDE_MENU -> R.string.advanced_area_side_menu_sub
        AdvancedArea.LAUNCHER -> R.string.advanced_area_launcher_sub
        AdvancedArea.LIVE_TV -> R.string.advanced_area_live_tv_sub
        AdvancedArea.NUTUBE -> R.string.advanced_area_nutube_sub
        AdvancedArea.MUSIC -> R.string.advanced_area_music_sub
    }

/**
 * Opens a search result with [open]. One that is hidden in Essential turns its area's advanced settings on first, and
 * opens once they are there.
 */
@Composable
internal fun rememberUnlockingOpener(depth: SettingsDepth, open: (SettingsSearchResult) -> Unit): (SettingsSearchResult) -> Unit {
    var waiting by remember { mutableStateOf<SettingsSearchResult?>(null) }
    LaunchedEffect(waiting, depth) {
        val result = waiting ?: return@LaunchedEffect
        if (result.unlocks != null && !depth.shows(result.unlocks)) return@LaunchedEffect
        waiting = null
        open(result)
    }
    return { result ->
        if (result.unlocks == null || depth.shows(result.unlocks)) open(result) else {
            waiting = result
            depth.onChange(result.unlocks, true)
        }
    }
}
