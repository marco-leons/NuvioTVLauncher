@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
import coil3.compose.AsyncImage
import com.nuvio.tv.core.apps.RecentApps
import com.nuvio.tv.launcher.LauncherMenuOrder
import com.nuvio.tv.launcher.launcherApps
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.ui.DeadLogos
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.rememberRawSvgPainter

/** The side menu's pinned apps, in its order. */
@Composable
internal fun rememberSideMenuPins(): List<String> {
    val context = LocalContext.current
    val entry = rememberGearPinsEntryPoint()
    val saved by remember(entry) { entry.liveTvPreferences().settings }.collectAsStateWithLifecycle(initialValue = LiveTvSettings())
    val pinned by launcherApps(context).pinned.collectAsStateWithLifecycle()
    return remember(pinned, saved.sideMenuOrder) {
        LauncherMenuOrder.orderWithApps(saved.sideMenuOrder, pinned).filter(LauncherMenuOrder::isApp).map(LauncherMenuOrder::packageOf).filter { it in pinned }
    }
}

/** What the panel pins: its own pins, or the side menu's until some are picked. One that can't be opened now is left out. */
@Composable
internal fun rememberGearPinnedApps(): List<GearPin> {
    val context = LocalContext.current
    val own by remember { GearPanelPins.pins(context) }.collectAsStateWithLifecycle()
    val sideMenu = rememberSideMenuPins()
    val pins = own ?: sideMenu
    val apps = rememberAppItems(remember(pins) { pins.filter(GearPinIds::isApp) })
    val others = rememberGearPages() + rememberGearStations() + rememberGearChannels(wanted = pins.any { it.startsWith(GearPinIds.CHANNEL) })
    val byId = (apps + others).associateBy { it.id }
    return pins.mapNotNull { byId[it] }
}

/** The names and icons of [packages]; one that isn't installed is left out. */
@Composable
private fun rememberAppItems(packages: List<String>): List<GearPin> {
    val context = LocalContext.current
    return produceState(initialValue = emptyList<GearPin>(), packages) {
        val repo = launcherApps(context)
        value = packages.mapNotNull { packageName ->
            repo.menuApp(packageName)?.let {
                GearPin(packageName, it.label, Icons.Default.Apps, image = it.icon?.asImageBitmap(), glyph = it.glyph)
            }
        }
    }.value
}

/** How many apps Recent Apps shows. */
private const val RECENT_APPS = 8

/** The apps used last, newest first. Over another app that one is left out, as it's already there behind the panel. */
@Composable
internal fun rememberGearRecentApps(): List<GearPin> {
    val context = LocalContext.current
    val overApp = remember(context) {
        generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }.any { it is GearPanelActivity }
    }
    val repo = remember { launcherApps(context) }
    val recent by remember { RecentApps.packages(context) }.collectAsStateWithLifecycle()
    val installed by repo.apps.collectAsStateWithLifecycle(initialValue = emptyList())
    val packages = remember(recent, installed, overApp) {
        val listed = installed.filterNot { it.hiddenOnPage }.mapTo(mutableSetOf()) { it.packageName }
        recent.filter { it in listed }.drop(if (overApp) 1 else 0).take(RECENT_APPS)
    }
    return rememberAppItems(packages)
}

/**
 * A line of apps in the gear panel; the highlighted one shows its name beside its icon. [icon] in front tells what the
 * line is, where that isn't plain. Two tiles wide.
 */
@Composable
internal fun GearAppsTile(
    icon: ImageVector?,
    apps: List<GearPin>,
    firstModifier: Modifier,
    onOpen: (id: String) -> Unit,
    onLongClick: () -> Unit,
    moving: Boolean
) {
    Row(
        Modifier.wideTileFrame(moving).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = NuvioTheme.colors.TextSecondary, modifier = Modifier.padding(start = 4.dp).size(20.dp))
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            apps.forEachIndexed { index, app ->
                key(app.id) {
                    AppButton(app, if (index == 0) firstModifier else Modifier, onClick = { onOpen(app.id) }, onLongClick = onLongClick)
                }
            }
        }
    }
}

@Composable
private fun AppButton(app: GearPin, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val intoView = remember { BringIntoViewRequester() }
    // It grows with its name, so it can stick out of the line again after the highlight scrolled it into view.
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        withFrameNanos { }
        intoView.bringIntoView()
    }
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.bringIntoViewRequester(intoView).onFocusChanged { focused = it.hasFocus },
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        colors = quickTileColors(),
        border = CardDefaults.border(focusedBorder = Border.None),
        scale = CardDefaults.scale(focusedScale = 1f)
    ) {
        Row(
            Modifier.height(48.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PinIcon(app)
            if (focused) Text(
                app.label,
                style = MaterialTheme.typography.titleSmall,
                color = LocalContentColor.current,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp).padding(end = 4.dp)
            )
        }
    }
}

@Composable
private fun PinIcon(pin: GearPin) {
    val size = Modifier.size(32.dp)
    var logoFailed by remember(pin.logo) { mutableStateOf(pin.logo?.let(DeadLogos::isDead) ?: true) }
    when {
        pin.image != null -> Image(
            pin.image,
            contentDescription = pin.label,
            modifier = size,
            colorFilter = if (pin.glyph) ColorFilter.tint(LocalContentColor.current) else null
        )
        !logoFailed -> AsyncImage(pin.logo, contentDescription = pin.label, modifier = size, onError = { logoFailed = true })
        pin.iconRes != null -> Icon(rememberRawSvgPainter(pin.iconRes), contentDescription = pin.label, tint = LocalContentColor.current, modifier = size.padding(4.dp))
        else -> Icon(pin.icon ?: Icons.Default.Apps, contentDescription = pin.label, tint = LocalContentColor.current, modifier = size.padding(4.dp))
    }
}
