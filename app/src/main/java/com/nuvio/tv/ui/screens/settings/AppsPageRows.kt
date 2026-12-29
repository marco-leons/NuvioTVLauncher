package com.nuvio.tv.ui.screens.settings

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppNameMode
import com.nuvio.tv.core.apps.AppNameModeStore
import com.nuvio.tv.core.apps.AppTileShape
import com.nuvio.tv.core.apps.AppTileShapeStore
import com.nuvio.tv.core.apps.AppsBackdropMode
import com.nuvio.tv.core.apps.AppsRowBackdropStore
import com.nuvio.tv.core.apps.AppsRowOrientation
import com.nuvio.tv.core.apps.AppsRowSize
import com.nuvio.tv.core.apps.AppsRowVisibility
import com.nuvio.tv.core.apps.rememberAppNameMode
import com.nuvio.tv.core.apps.rememberAppTileShape
import com.nuvio.tv.core.apps.rememberAppsRowSize
import kotlinx.coroutines.launch

/**
 * Everything about apps: the Apps page, and their row on Home with what only counts while it is there. [first]: on the
 * first row.
 */
@Composable
internal fun AppsSettingsRows(first: Modifier = Modifier) {
    val context = LocalContext.current
    val tileShape = rememberAppTileShape()
    val menuShape = rememberAppTileShape(menu = true)
    val nameMode = rememberAppNameMode()
    val rowSize = rememberAppsRowSize()
    var appsRowShown by remember { mutableStateOf(AppsRowVisibility.shown(context)) }
    remember(context) { AppsRowOrientation.ensureLoaded(context); AppsRowBackdropStore.ensureLoaded(context) }
    val rowOrientation by AppsRowOrientation.value.collectAsState()
    val background by AppsRowBackdropStore.mode.collectAsState()
    // Which tile style is being picked: false the Home row, true the Apps page and panel; null none.
    var pickingStyleFor by remember { mutableStateOf<Boolean?>(null) }
    SettingsPart(R.string.settings_group_apps_page) {
        PageRow(
            label = stringResource(R.string.launcher_settings_menu_tile_style),
            icon = Icons.Default.Apps,
            description = stringResource(R.string.launcher_settings_menu_tile_style_desc),
            value = menuShape.label(),
            onClick = { pickingStyleFor = true },
            modifier = first
        )
        PageChoice(
            label = stringResource(R.string.launcher_settings_row_size),
            icon = Icons.Default.PhotoSizeSelectLarge,
            description = stringResource(R.string.launcher_settings_row_size_desc),
            options = AppsRowSize.values().toList(),
            selected = rowSize,
            optionLabel = { it.label() },
            onSelect = { AppsRowSize.set(context, it) }
        )
        // Landscape or portrait tiles, here and on Home, apart from the posters' landscape mode.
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
        IconPackRow()
        HiddenAppsSettingsRow() // Fork: apps hidden from Home, the Apps page or the gear panel
    }
    SettingsPart(R.string.settings_group_apps_home) {
        // Per profile, unlike hiding the row in Layout → Home Content (shared by profiles that use the main add-ons).
        SettingsToggleRow(
            title = stringResource(R.string.launcher_settings_apps_row_shown),
            subtitle = stringResource(R.string.launcher_settings_apps_row_shown_desc),
            checked = appsRowShown,
            onToggle = {
                appsRowShown = !appsRowShown
                AppsRowVisibility.set(context, appsRowShown)
            }
        )
        SettingsUnder(stringResource(R.string.launcher_settings_apps_row_shown), shown = appsRowShown) {
            PageRow(
                label = stringResource(R.string.launcher_settings_tile_style),
                icon = Icons.Default.ViewModule,
                description = stringResource(R.string.launcher_settings_tile_style_desc),
                value = tileShape.label(),
                onClick = { pickingStyleFor = false }
            )
            if (tileShape.usesIcon && tileShape != AppTileShape.PILL) PageChoice(
                label = stringResource(R.string.launcher_settings_app_names),
                icon = Icons.Default.Title,
                description = stringResource(R.string.launcher_settings_app_names_desc),
                options = AppNameMode.values().toList(),
                selected = nameMode,
                optionLabel = { it.label() },
                onSelect = { AppNameModeStore.set(context, it) }
            )
            PageChoice(
                label = stringResource(R.string.launcher_settings_app_background),
                icon = Icons.Default.Wallpaper,
                description = stringResource(
                    when (background) {
                        AppsBackdropMode.GLOW -> R.string.launcher_settings_background_glow_desc
                        AppsBackdropMode.ARTWORK -> R.string.launcher_settings_background_artwork_desc
                        AppsBackdropMode.CUSTOM -> R.string.launcher_settings_background_custom_desc
                        AppsBackdropMode.NONE -> R.string.launcher_settings_background_none_desc
                    }
                ),
                options = AppsBackdropMode.values().toList(),
                selected = background,
                optionLabel = { it.label() },
                // Only the choice changes here; the picture is picked from its own row below, when asked.
                onSelect = { AppsRowBackdropStore.setMode(context, it) }
            )
            SettingsUnder(stringResource(R.string.launcher_settings_app_background), shown = background == AppsBackdropMode.CUSTOM, whileOn = null) { WallpaperRow() }
        }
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
}

/** The picture behind the apps, when the background is one of your own. */
@Composable
private fun WallpaperRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val wallpaper by AppsRowBackdropStore.wallpaper.collectAsState()
    var pickingWallpaper by remember { mutableStateOf(false) }
    PageRow(
        label = stringResource(R.string.launcher_settings_wallpaper),
        icon = Icons.Default.Image,
        description = stringResource(R.string.launcher_settings_wallpaper_desc),
        value = stringResource(if (wallpaper != null) R.string.launcher_settings_change else R.string.launcher_settings_choose),
        onClick = { pickingWallpaper = true }
    )
    if (pickingWallpaper) PictureBrowserDialog(
        title = stringResource(R.string.apps_row_wallpaper_title),
        onDismiss = { pickingWallpaper = false },
        onPicked = { uri ->
            pickingWallpaper = false
            scope.launch {
                if (!AppsRowBackdropStore.setWallpaper(context, uri)) {
                    Toast.makeText(context, R.string.apps_row_wallpaper_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    )
}

/** The icon pack for all apps. */
@Composable
private fun IconPackRow(iconPacks: IconPackSettingsViewModel = hiltViewModel()) {
    val packs by iconPacks.uiState.collectAsStateWithLifecycle()
    var pickingPack by remember { mutableStateOf(false) }
    PageRow(
        label = stringResource(R.string.appearance_icon_pack_row_title),
        icon = Icons.Default.Palette,
        description = com.nuvio.tv.mobile.touchDescription(stringResource(R.string.launcher_settings_icon_pack_desc)),
        value = packs.selectedIconPackName ?: stringResource(R.string.launcher_settings_none),
        onClick = {
            iconPacks.refresh()
            pickingPack = true
        }
    )
    if (pickingPack) IconPackPickerDialog(
        installedPacks = packs.installedIconPacks,
        selectedPackage = packs.selectedIconPackPackage,
        isLoading = packs.isLoadingIconPacks,
        ownPackInstalled = iconPacks.ownPackInstalled.collectAsState().value,
        ownPackStatus = iconPacks.ownPackStatus?.collectAsState()?.value,
        onDownloadOwnPack = iconPacks::downloadOwnPack,
        onSelect = { pkg ->
            iconPacks.select(pkg)
            pickingPack = false
        },
        onDismiss = { pickingPack = false }
    )
}
