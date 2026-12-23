@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.R
import com.nuvio.tv.launcher.rememberLauncherMenu
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.ui.theme.NuvioTheme

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
private interface SideMenuOrderEntryPoint {
    fun liveTvPreferences(): LiveTvPreferences
}

/** The apps pinned to the side menu, in its order and with its names. */
@Composable
internal fun rememberGearPinnedApps(): List<DrawerItem> {
    val context = LocalContext.current
    val preferences = remember {
        dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, SideMenuOrderEntryPoint::class.java).liveTvPreferences()
    }
    val saved by preferences.settings.collectAsStateWithLifecycle(initialValue = LiveTvSettings())
    val menu = rememberLauncherMenu()
    return remember(menu, saved.sideMenuOrder) { menu.order(saved.sideMenuOrder).mapNotNull(menu::appItem) }
}

/** The gear panel's Pinned Apps: their icons on a line, with the highlighted one's name under them. Two tiles wide. */
@Composable
internal fun GearPinnedAppsTile(
    apps: List<DrawerItem>,
    firstModifier: Modifier,
    onOpen: (packageName: String) -> Unit,
    onLongClick: () -> Unit,
    moving: Boolean
) {
    var focusedApp by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.wideTileFrame(moving).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            apps.forEachIndexed { index, app ->
                val packageName = app.appPackage ?: return@forEachIndexed
                key(packageName) {
                    Card(
                        onClick = { onOpen(packageName) },
                        onLongClick = onLongClick,
                        modifier = (if (index == 0) firstModifier else Modifier).onFocusChanged {
                            if (it.hasFocus) focusedApp = packageName else if (focusedApp == packageName) focusedApp = null
                        },
                        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
                        colors = quickTileColors(),
                        border = CardDefaults.border(focusedBorder = Border.None),
                        scale = CardDefaults.scale(focusedScale = 1f)
                    ) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            val icon = app.appIcon
                            if (icon != null) {
                                Image(
                                    icon,
                                    contentDescription = app.label,
                                    modifier = Modifier.size(32.dp),
                                    colorFilter = if (app.appIconGlyph) ColorFilter.tint(LocalContentColor.current) else null
                                )
                            } else {
                                Icon(Icons.Default.Apps, contentDescription = app.label, tint = LocalContentColor.current, modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                }
            }
        }
        Text(
            apps.firstOrNull { it.appPackage == focusedApp }?.label ?: stringResource(R.string.gear_panel_pinned_apps),
            style = MaterialTheme.typography.labelSmall,
            color = NuvioTheme.colors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp)
        )
    }
}
