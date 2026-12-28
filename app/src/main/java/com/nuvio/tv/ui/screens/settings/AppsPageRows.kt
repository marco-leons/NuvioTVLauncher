package com.nuvio.tv.ui.screens.settings

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppsBackdropMode
import com.nuvio.tv.core.apps.AppsRowBackdropStore
import kotlinx.coroutines.launch

/** The picture behind the apps, when the background is one of your own, and the icon pack. */
@Composable
internal fun AppsWallpaperAndIconRows(iconPacks: IconPackSettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val background by AppsRowBackdropStore.mode.collectAsState()
    val wallpaper by AppsRowBackdropStore.wallpaper.collectAsState()
    var pickingWallpaper by remember { mutableStateOf(false) }
    val packs by iconPacks.uiState.collectAsStateWithLifecycle()
    var pickingPack by remember { mutableStateOf(false) }
    if (background == AppsBackdropMode.CUSTOM) PageRow(
        label = stringResource(R.string.launcher_settings_wallpaper),
        icon = Icons.Default.Image,
        description = stringResource(R.string.launcher_settings_wallpaper_desc),
        value = stringResource(if (wallpaper != null) R.string.launcher_settings_change else R.string.launcher_settings_choose),
        onClick = { pickingWallpaper = true }
    )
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
