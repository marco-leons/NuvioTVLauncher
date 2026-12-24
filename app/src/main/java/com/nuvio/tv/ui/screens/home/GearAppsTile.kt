@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.home

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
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
import com.nuvio.tv.launcher.launcherApps
import com.nuvio.tv.livetv.ui.DeadLogos
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.rememberRawSvgPainter

/** What the panel pins. One that can't be opened now is left out. */
@Composable
internal fun rememberGearPinnedApps(): List<GearPin> {
    val context = LocalContext.current
    val pins by remember { GearPanelPins.pins(context) }.collectAsStateWithLifecycle()
    val apps = rememberAppItems(remember(pins) { pins.filter(GearPinIds::isApp) })
    // Each kind is only read while something of it is pinned.
    fun pinned(prefix: String) = pins.any { it.startsWith(prefix) }
    val others = (if (pinned(GearPinIds.PAGE)) rememberGearPages() else emptyList()) +
        (if (pinned(GearPinIds.STATION)) rememberGearStations() else emptyList()) +
        rememberGearChannels(wanted = pinned(GearPinIds.CHANNEL))
    val byId = (apps + others).associateBy { it.id }
    return pins.mapNotNull { byId[it] }
}

/** The apps shown before, so the panel opens with them in place instead of growing once they're read again. */
private val lastItems = LruCache<String, GearPin>(24)

/** The apps Recent Apps may show, as last read, for the same reason. */
private var lastListed = emptySet<String>()

/** The names and icons of [packages]; one that isn't installed is left out. */
@Composable
private fun rememberAppItems(packages: List<String>): List<GearPin> {
    val context = LocalContext.current
    return produceState(initialValue = packages.mapNotNull(lastItems::get), packages) {
        val repo = launcherApps(context)
        value = packages.mapNotNull { packageName ->
            val app = repo.menuApp(packageName)
            val last = lastItems.get(packageName)
            when {
                app == null -> { lastItems.remove(packageName); null }
                // The very same item, so a card that hasn't changed isn't drawn again.
                last != null && last.label == app.label && last.image?.asAndroidBitmap() === app.icon && last.glyph == app.glyph -> last
                else -> GearPin(packageName, app.label, Icons.Default.Apps, image = app.icon?.asImageBitmap(), glyph = app.glyph)
                    .also { lastItems.put(packageName, it) }
            }
        }
    }.value
}

/** Buttons on a line of apps. Pinned apps go on to a next line; Recent Apps has one line. */
private const val APPS_PER_LINE = 6

/** The apps used last, newest first. Over another app that one is left out, as it's already there behind the panel. */
@Composable
internal fun rememberGearRecentApps(): List<GearPin> {
    val context = LocalContext.current
    val overApp = remember(context) {
        generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }.any { it is GearPanelActivity }
    }
    val repo = remember { launcherApps(context) }
    val recent by remember { RecentApps.packages(context) }.collectAsStateWithLifecycle()
    val installed by repo.apps.collectAsStateWithLifecycle(initialValue = null)
    val packages = remember(recent, installed, overApp) {
        installed?.let { apps -> lastListed = apps.filterNot { it.hiddenOnPage }.mapTo(mutableSetOf()) { it.packageName } }
        recent.filter { it in lastListed }.drop(if (overApp) 1 else 0).take(APPS_PER_LINE)
    }
    return rememberAppItems(packages)
}

/**
 * Apps in the gear panel, on the same grid whichever they are. [title] above them tells what they are, where that
 * isn't plain. Two tiles wide.
 */
@Composable
internal fun GearAppsTile(
    title: String?,
    apps: List<GearPin>,
    firstModifier: Modifier,
    onOpen: (id: String) -> Unit,
    onLongClick: () -> Unit,
    moving: Boolean
) {
    BoxWithConstraints(Modifier.wideTileFrame(moving).padding(8.dp)) {
        val buttonWidth = (maxWidth - 8.dp * (APPS_PER_LINE - 1)) / APPS_PER_LINE
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                color = NuvioTheme.colors.TextSecondary,
                modifier = Modifier.padding(start = 4.dp)
            )
            apps.chunked(APPS_PER_LINE).forEachIndexed { line, onLine ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    onLine.forEachIndexed { column, app ->
                        key(app.id) {
                            AppButton(
                                app,
                                if (line == 0 && column == 0) firstModifier else Modifier,
                                buttonWidth,
                                onClick = { onOpen(app.id) },
                                onLongClick = onLongClick
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppButton(app: GearPin, modifier: Modifier, width: Dp, onClick: () -> Unit, onLongClick: () -> Unit) {
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.gearStop().size(width, 48.dp),
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        colors = quickTileColors(),
        border = CardDefaults.border(focusedBorder = Border.None),
        scale = CardDefaults.scale(focusedScale = 1f)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { PinIcon(app) }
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
