package com.nuvio.tv.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppNameMode
import com.nuvio.tv.core.apps.AppNameModeStore
import com.nuvio.tv.core.apps.AppTileShape
import com.nuvio.tv.core.apps.AppTileShapeStore
import com.nuvio.tv.core.apps.AppsBackdropMode
import com.nuvio.tv.core.apps.AppsRowBackdropStore
import com.nuvio.tv.core.apps.AppsRowSize
import com.nuvio.tv.core.apps.AppsRowVisibility
import com.nuvio.tv.core.apps.rememberAppNameMode
import com.nuvio.tv.core.apps.rememberAppTileShape
import com.nuvio.tv.core.apps.rememberAppsRowSize
import com.nuvio.tv.launcher.LauncherNowPlayingSettings
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.launch

/** Settings → Home → Apps: the Apps row, its tiles' look, and the Apps page's tiles. */
@Composable
internal fun HomeAppsSettingsContent(initialFocusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var appsRowShown by remember { mutableStateOf(AppsRowVisibility.shown(context)) }
    val tileShape = rememberAppTileShape()
    val menuShape = rememberAppTileShape(menu = true)
    val nameMode = rememberAppNameMode()
    val rowSize = rememberAppsRowSize()
    remember(context) { com.nuvio.tv.core.apps.AppsRowOrientation.ensureLoaded(context) }
    val rowOrientation by com.nuvio.tv.core.apps.AppsRowOrientation.value.collectAsState()
    // Which tile style is being picked: false the Home row, true the Apps page and panel; null none.
    var pickingStyleFor by remember { mutableStateOf<Boolean?>(null) }
    AppsRowBackdropStore.ensureLoaded(context)
    val background by AppsRowBackdropStore.mode.collectAsState()
    val wallpaper by AppsRowBackdropStore.wallpaper.collectAsState()
    var showWallpaperPicker by remember { mutableStateOf(false) }

    val iconPacks: IconPackSettingsViewModel = hiltViewModel()
    val iconPackState by iconPacks.uiState.collectAsStateWithLifecycle()
    var showIconPackDialog by remember { mutableStateOf(false) }
    val packName = iconPackState.selectedIconPackPackage?.let { selected ->
        iconPackState.installedIconPacks.firstOrNull { it.packageName == selected }?.name ?: selected
    }

    val playingDots by remember { LauncherNowPlayingSettings.playingDots(context) }.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_home_apps),
            subtitle = stringResource(R.string.settings_home_apps_subtitle)
        )
        SettingsGroupCard(modifier = Modifier.fillMaxWidth().weight(1f)) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)
        ) {
        // Per profile, unlike hiding the row on the Rows page (shared by profiles that use the main add-ons).
        SettingsToggleRow(
            title = stringResource(R.string.launcher_settings_apps_row_shown),
            subtitle = stringResource(R.string.launcher_settings_apps_row_shown_desc),
            checked = appsRowShown,
            onToggle = {
                appsRowShown = !appsRowShown
                AppsRowVisibility.set(context, appsRowShown)
            },
            modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
        )
        PageRow(
            label = stringResource(R.string.launcher_settings_tile_style),
            icon = Icons.Default.ViewModule,
            description = stringResource(R.string.launcher_settings_tile_style_desc),
            value = tileShape.label(),
            chevron = true,
            onClick = { pickingStyleFor = false }
        )
        PageRow(
            label = stringResource(R.string.launcher_settings_menu_tile_style),
            icon = Icons.Default.Apps,
            description = stringResource(R.string.launcher_settings_menu_tile_style_desc),
            value = menuShape.label(),
            chevron = true,
            onClick = { pickingStyleFor = true }
        )
        if (tileShape.usesIcon && tileShape != AppTileShape.PILL) {
            PageChoice(
                label = stringResource(R.string.launcher_settings_app_names),
                icon = Icons.Default.Title,
                description = stringResource(R.string.launcher_settings_app_names_desc),
                options = AppNameMode.values().toList(),
                selected = nameMode,
                optionLabel = { it.label() },
                onSelect = { AppNameModeStore.set(context, it) }
            )
        }
        PageChoice(
            label = stringResource(R.string.launcher_settings_row_size),
            icon = Icons.Default.PhotoSizeSelectLarge,
            description = stringResource(R.string.launcher_settings_row_size_desc),
            options = AppsRowSize.values().toList(),
            selected = rowSize,
            optionLabel = { it.label() },
            onSelect = { AppsRowSize.set(context, it) }
        )
        // Landscape or portrait tiles, apart from the posters' landscape mode.
        PageChoice(
            label = stringResource(R.string.launcher_settings_row_orientation),
            icon = Icons.Default.ViewModule,
            description = stringResource(R.string.launcher_settings_row_orientation_desc),
            options = com.nuvio.tv.core.apps.AppsRowOrientation.values().toList(),
            selected = rowOrientation,
            optionLabel = {
                stringResource(
                    if (it.landscape) R.string.launcher_settings_row_orientation_landscape else R.string.launcher_settings_row_orientation_portrait
                )
            },
            onSelect = { com.nuvio.tv.core.apps.AppsRowOrientation.set(context, it) }
        )
        PageChoice(
            label = stringResource(R.string.launcher_settings_app_background),
            icon = Icons.Default.Wallpaper,
            description = stringResource(
                when (background) {
                    AppsBackdropMode.GLOW -> R.string.launcher_settings_background_glow_desc
                    AppsBackdropMode.APP_COLOUR -> R.string.launcher_settings_background_app_colour_desc
                    AppsBackdropMode.ARTWORK -> R.string.launcher_settings_background_artwork_desc
                    AppsBackdropMode.CUSTOM -> R.string.launcher_settings_background_custom_desc
                }
            ),
            options = AppsBackdropMode.values().toList(),
            selected = background,
            optionLabel = { it.label() },
            // Only the choice changes here; the picture is picked from its own row below, when asked.
            onSelect = { AppsRowBackdropStore.setMode(context, it) }
        )
        if (background == AppsBackdropMode.CUSTOM) {
            PageRow(
                label = stringResource(R.string.launcher_settings_wallpaper),
                icon = Icons.Default.Image,
                description = stringResource(R.string.launcher_settings_wallpaper_desc),
                value = stringResource(if (wallpaper != null) R.string.launcher_settings_change else R.string.launcher_settings_choose),
                chevron = true,
                onClick = { showWallpaperPicker = true }
            )
        }
        PageRow(
            label = stringResource(R.string.appearance_icon_pack_row_title),
            icon = Icons.Default.Palette,
            description = stringResource(R.string.launcher_settings_icon_pack_desc),
            value = packName ?: stringResource(R.string.launcher_settings_none),
            chevron = true,
            onClick = {
                iconPacks.refresh()
                showIconPackDialog = true
            }
        )
        SettingsToggleRow(
            title = stringResource(R.string.launcher_settings_playing_dots),
            subtitle = stringResource(R.string.launcher_settings_playing_dots_desc),
            checked = playingDots,
            onToggle = { LauncherNowPlayingSettings.setPlayingDots(context, !playingDots) }
        )
        }
        }
    }

    if (showWallpaperPicker) {
        PictureBrowserDialog(
            title = stringResource(R.string.apps_row_wallpaper_title),
            onDismiss = { showWallpaperPicker = false },
            onPicked = { uri ->
                showWallpaperPicker = false
                scope.launch {
                    if (!AppsRowBackdropStore.setWallpaper(context, uri)) {
                        Toast.makeText(context, R.string.apps_row_wallpaper_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }
    pickingStyleFor?.let { menu ->
        AppTileStyleDialog(
            title = stringResource(if (menu) R.string.launcher_settings_menu_tile_style else R.string.launcher_settings_tile_style),
            options = TILE_STYLES,
            selected = if (menu) menuShape else tileShape,
            label = { it.label() },
            onSelect = { AppTileShapeStore.set(context, it, menu); pickingStyleFor = null },
            onDismiss = { pickingStyleFor = null }
        )
    }
    if (showIconPackDialog) {
        IconPackPickerDialog(
            installedPacks = iconPackState.installedIconPacks,
            selectedPackage = iconPackState.selectedIconPackPackage,
            isLoading = iconPackState.isLoadingIconPacks,
            onSelect = { pkg ->
                iconPacks.select(pkg)
                showIconPackDialog = false
            },
            onDismiss = { showIconPackDialog = false }
        )
    }
}

/** The order the Tile style row steps through. */
private val TILE_STYLES = listOf(
    AppTileShape.BANNER,
    AppTileShape.PILL,
    AppTileShape.CIRCLE,
    AppTileShape.ROUNDED_SQUARE,
    AppTileShape.SQUARE
)

@Composable
private fun AppTileShape.label(): String = stringResource(
    when (this) {
        AppTileShape.BANNER -> R.string.appearance_app_tile_shape_banner
        AppTileShape.PILL -> R.string.launcher_settings_tile_pill
        AppTileShape.CIRCLE -> R.string.appearance_app_tile_shape_circle
        AppTileShape.ROUNDED_SQUARE -> R.string.appearance_app_tile_shape_rounded_square
        AppTileShape.SQUARE -> R.string.appearance_app_tile_shape_square
    }
)

@Composable
private fun AppNameMode.label(): String = stringResource(
    when (this) {
        AppNameMode.FOCUSED -> R.string.launcher_settings_names_focused
        AppNameMode.ALWAYS -> R.string.launcher_settings_names_always
        AppNameMode.OFF -> R.string.launcher_settings_off
    }
)

@Composable
private fun AppsBackdropMode.label(): String = stringResource(
    when (this) {
        AppsBackdropMode.GLOW -> R.string.launcher_settings_background_glow
        AppsBackdropMode.APP_COLOUR -> R.string.launcher_settings_background_app_colour
        AppsBackdropMode.ARTWORK -> R.string.launcher_settings_background_artwork
        AppsBackdropMode.CUSTOM -> R.string.launcher_settings_background_custom
    }
)

@Composable
private fun AppsRowSize.label(): String = stringResource(
    when (this) {
        AppsRowSize.COMPACT -> R.string.layout_preset_compact
        AppsRowSize.DENSE -> R.string.layout_preset_dense
        AppsRowSize.STANDARD -> R.string.layout_preset_standard
        AppsRowSize.BALANCED -> R.string.layout_preset_balanced
        AppsRowSize.COMFORT -> R.string.layout_preset_comfort
        AppsRowSize.LARGE -> R.string.layout_preset_large
    }
)
