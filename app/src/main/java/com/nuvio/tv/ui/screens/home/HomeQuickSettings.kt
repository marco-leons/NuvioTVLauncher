@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key as keyOf
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.ButtonAction
import com.nuvio.tv.core.launcher.ButtonKeyEventHandler
import com.nuvio.tv.ui.components.AppMoveState
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.settings.SettingsSearchResult
import com.nuvio.tv.ui.components.appMoveKeys
import com.nuvio.tv.ui.components.clampedStep
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The Home gear panel's main page, laid out like Google TV's quick settings: the date and time with an "All settings"
 * button on top, then tiles two to a line. Each tile opens the matching Android settings page (the same pages
 * Google TV's own tiles lead to), one of the launcher's own pages (Apps, Nuvio settings), or a settings page or setting
 * the user added. The pencil ([onEdit]) chooses the tiles; holding OK on one moves it or takes it off.
 */
@Composable
internal fun HomeQuickSettingsPanel(
    firstFocus: FocusRequester,
    move: AppMoveState,
    onEdit: () -> Unit,
    onChooseApps: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenNuvioSettings: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenWatchParty: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    shortcuts: List<GearShortcut> = rememberGearShortcuts(),
    settings: GearPanelSettings? = rememberGearPanelSettings(),
    pinnedApps: List<GearPin> = rememberGearPinnedApps(),
    recentApps: List<GearPin> = rememberGearRecentApps(),
    switches: GearSwitches = rememberGearSwitches()
) {
    val context = LocalContext.current
    val ambient = com.nuvio.tv.ui.screens.ambient.LocalAmbientIdleController.current
    // Some TVs answer a page they don't have with Android's "Can't find an app" box (Shield), or with the main
    // Settings page itself: treat either as not there unless the main page is what's wanted, and try the next way.
    val mainSettings = remember { context.packageManager.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.name }
    fun start(intent: Intent, mainIsFine: Boolean = false): Boolean = try {
        val target = context.packageManager.resolveActivity(intent, 0)?.activityInfo
        // Google TV's stand-ins (frameworkpackagestubs) answer some actions on boxes without that page (Shield's
        // Accessibility) and close at once, so they count as no page.
        if (target != null && (target.name.endsWith("ResolverActivity") || target.packageName == STUB_PACKAGE ||
                target.name in PagesThatDontOpen.names || (!mainIsFine && target.name == mainSettings))) false
        else { context.startActivity(intent); PagesThatDontOpen.last = target?.name; onDismiss(); true }
    } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }

    // A page can be listed and still not open: Shield lists Display & Sound (the Sound page) but the TV's Settings app
    // hasn't got it and crashes, so the tile did nothing. Opening a page pauses Nuvio; if Nuvio never pauses, or is
    // back within a moment, the page didn't stay: try the next way.
    val activity = remember(context) {
        generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
            .firstNotNullOfOrNull { it as? androidx.activity.ComponentActivity }
    }
    fun startFirstThatStays(attempts: List<() -> Boolean>, from: Int = 0) {
        var i = from
        while (i < attempts.size && !attempts[i]()) i++
        if (i >= attempts.lastIndex || activity == null) return
        val page = PagesThatDontOpen.last
        activity.lifecycleScope.launch {
            val state = activity.lifecycle.currentStateFlow
            val resumed = androidx.lifecycle.Lifecycle.State.RESUMED
            val left = kotlinx.coroutines.withTimeoutOrNull(1_000) { state.first { !it.isAtLeast(resumed) } } != null
            // Within a second: no one opens a page and backs out that fast. At 1.5 s, a quick Back counted as a failed page.
            val bounced = left && kotlinx.coroutines.withTimeoutOrNull(1_000) { state.first { it.isAtLeast(resumed) } } != null
            if (left && !bounced) {
                // It stayed open: it works on this TV, whatever a later check makes of it.
                page?.let { PagesThatDontOpen.opened += it }
                return@launch
            }
            // A page that has opened before isn't skipped, nor followed by the next way to it: a later check could
            // be fooled (a quick Back, Google TV not pausing Nuvio in time), and every tile then fell back to the main
            // Settings page until the app restarted. Nor is the main Settings page, every tile's last resort.
            if (page != null && (page in PagesThatDontOpen.opened || page == mainSettings)) return@launch
            // Skipped from now on (this run of the app), so the next ways to it aren't tried and failed too.
            page?.let { PagesThatDontOpen.names += it }
            startFirstThatStays(attempts, i + 1)
        }
    }

    // Android TV has no public page for some of these, and boxes name theirs differently (Shield's "Remotes &
    // accessories", Fire TV's "Controllers & Bluetooth"). Each tile tries, in order: its own page in the TV's
    // Settings app found by [pageNames] (when [namedFirst]), the standard page (TV Settings first, so Sound and
    // Display don't pop up a chooser), its page by name, and last the main Settings page, so it always leads somewhere.
    fun openSystem(action: String, pageNames: List<String> = emptyList(), namedFirst: Boolean = false, tvAction: String? = null) {
        // Android TV's own action for the page, tried first where a TV answers it (a TCL's Sound Mode and Sound
        // Customization panel, which the generic action doesn't reach); a TV without it falls through to the rest.
        val tv = tvAction?.let { a -> listOf<() -> Boolean>({ start(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) }.orEmpty()
        val named = { settingsPageByName(context, pageNames)?.let { start(it) } == true }
        val standard = listOf(TV_SETTINGS_PACKAGE, null).map { pkg ->
            { start(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).also { if (pkg != null) it.setPackage(pkg) }) }
        }
        val main = listOf(TV_SETTINGS_PACKAGE, null).map { pkg ->
            { start(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).also { if (pkg != null) it.setPackage(pkg) }, mainIsFine = true) }
        }
        val attempts = tv + if (namedFirst) listOf(named) + standard + main else standard + listOf(named) + main
        startFirstThatStays(attempts)
    }

    // The clock moves on while the panel is open.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }
    // Home's weather switch (Settings → Home → Header) covers the weather here too.
    val showWeather = LauncherClockVisibility.Spot.HOME_WEATHER !in rememberHiddenClockSpots()
    val timeText = remember(now) { formatQuickSettingsTime(context, now) }
    val dateText = remember(now) { SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(now)) }
    val audioOutput = remember(now) { activeAudioOutputName(context) }
    val googleHomePanel = remember { googleHomePanelIntent(context) }
    val audioOutputPicker = remember { audioOutputPickerIntent(context) }

    val tileIds = GearPanelTiles.tiles(context).collectAsState().value.orEmpty()
    val shortcutsById = shortcuts.associateBy { it.id }
    // A tile this TV or profile doesn't have stays in the saved list but isn't shown.
    val nowPlaying = rememberGearNowPlaying()
    val shown = tileIds.filter {
        when (it) {
            GearShortcut.NOW_PLAYING.id -> nowPlaying != null
            GearShortcut.PINNED_APPS.id -> pinnedApps.isNotEmpty()
            GearShortcut.RECENT_APPS.id -> recentApps.isNotEmpty()
            else -> true
        }
    }.filter { it in shortcutsById || settings?.byId?.containsKey(it) ?: (it !in GearPanelTiles.standard) }
    val tileFocus = remember { mutableMapOf<String, FocusRequester>() }
    var menuFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tileIds, move.carrying) { move.carrying?.let { tileFocus[it]?.tryRequestFocus() } }

    // The audio ended, and its card went with the highlight on it.
    var panelFocused by remember { mutableStateOf(false) }
    LaunchedEffect(nowPlaying == null) {
        if (nowPlaying != null) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        if (!panelFocused) firstFocus.tryRequestFocus()
    }

    var sleepTimerOpen by remember { mutableStateOf(false) }
    fun openShortcut(shortcut: GearShortcut) = when (shortcut) {
        // Button Mapper's own action: it also brings Nuvio to the front when the panel is open over another app.
        GearShortcut.NOW_PLAYING -> {
            ButtonKeyEventHandler.fromContext(context)?.actionExecutor?.execute(ButtonAction.OpenNowPlaying)
            onDismiss()
        }
        GearShortcut.APPS -> onOpenApps()
        GearShortcut.PINNED_APPS, GearShortcut.RECENT_APPS -> Unit // Their cards open the apps themselves.
        GearShortcut.LAUNCHER_SETTINGS -> {
            // Opens Settings on Home, its first page.
            com.nuvio.tv.launcher.SettingsCategoryLaunch.pending.value = com.nuvio.tv.ui.screens.settings.SettingsCategory.HOME_HEADER
            onDismiss(); onOpenNuvioSettings()
        }
        GearShortcut.LIBRARY -> { onDismiss(); onOpenLibrary() }
        GearShortcut.SLEEP_TIMER -> sleepTimerOpen = true
        GearShortcut.WATCH_PARTY -> { onDismiss(); onOpenWatchParty() }
        // Starts Nuvio's own screensaver (the artwork one); with it switched off, opens its settings instead.
        GearShortcut.SCREENSAVER -> {
            val saver = ambient
            onDismiss()
            if (saver != null && saver.enabled) saver.show() else {
                com.nuvio.tv.launcher.SettingsCategoryLaunch.pending.value = com.nuvio.tv.ui.screens.settings.SettingsCategory.AMBIENT
                onOpenNuvioSettings()
            }
        }
        GearShortcut.NETWORK -> openSystem(Settings.ACTION_WIFI_SETTINGS)
        GearShortcut.BLUETOOTH -> openSystem(Settings.ACTION_BLUETOOTH_SETTINGS, BLUETOOTH_PAGES)
        GearShortcut.DISPLAY -> openSystem(Settings.ACTION_DISPLAY_SETTINGS, DISPLAY_PAGES)
        // The TV's own output picker (speakers, HDMI, Bluetooth headphones) where it has one, else Display & Sound.
        // Shield answers the standard Sound page with nothing at all, so its own page comes first.
        GearShortcut.AUDIO_OUTPUT ->
            if (audioOutputPicker?.let { start(it) } != true) openSystem(Settings.ACTION_SOUND_SETTINGS, SOUND_PAGES, namedFirst = true, tvAction = TV_SOUND_ACTION) else Unit
        GearShortcut.ACCESSIBILITY -> openSystem(Settings.ACTION_ACCESSIBILITY_SETTINGS, ACCESSIBILITY_PAGES)
        // Google TV's own Google Home panel (smart home devices), where the TV has one; as Projectivy does.
        GearShortcut.GOOGLE_HOME -> {
            runCatching { googleHomePanel?.let(context::startActivity) }
            onDismiss()
        }
    }

    fun openSetting(setting: SettingsSearchResult) {
        com.nuvio.tv.launcher.SettingsCategoryLaunch.request(setting)
        onDismiss(); onOpenNuvioSettings()
    }

    @Composable
    fun tile(id: String): QuickTile {
        shortcutsById[id]?.let { shortcut ->
            return QuickTile(
                shortcut.icon,
                stringResource(shortcut.label),
                when (shortcut) {
                    GearShortcut.AUDIO_OUTPUT -> audioOutput
                    GearShortcut.SLEEP_TIMER -> sleepTimerTileValue()
                    else -> null
                },
                art = shortcut == GearShortcut.SCREENSAVER
            ) { openShortcut(shortcut) }
        }
        // Without a name for the moment before the settings are known, so the tiles don't jump.
        val setting = settings?.byId?.get(id)
        val icon = setting?.let { settings.icon(it.category) } ?: Icons.Default.Settings
        val switch = setting?.let(switches::find)
            ?: return QuickTile(icon, setting?.title.orEmpty(), null) { setting?.let(::openSetting) }
        val on = remember(switch) { switch.on }.collectAsState(initial = null).value
        return QuickTile(icon, setting.title, on?.let { stringResource(if (it) R.string.gear_panel_on else R.string.gear_panel_off) }.orEmpty(), on = on) {
            switches.toggle(switch)
        }
    }

    // Scrolls once the notifications below the tiles outgrow the panel; focus carries the scroll.
    val lines = remember { GearPanelFocus() }
    CompositionLocalProvider(LocalGearPanelFocus provides lines) { Column(
        modifier
            .onFocusChanged { panelFocused = it.hasFocus }
            .onPreviewKeyEvent { event ->
                // A tile being carried takes the arrows itself.
                if (move.carrying != null || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.keyOf) {
                    Key.DirectionUp -> lines.move(down = false)
                    Key.DirectionDown -> lines.move(down = true)
                    Key.DirectionLeft -> lines.moveAlong(right = false)
                    Key.DirectionRight -> lines.moveAlong(right = true)
                    else -> false
                }
            }
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(timeText, style = MaterialTheme.typography.displaySmall, color = NuvioTheme.colors.TextPrimary, maxLines = 1)
                // The date and the weather (the same reading as under Home's clock) are one quiet line under the time.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(dateText, style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextSecondary, maxLines = 1)
                    if (showWeather) HomeWeatherInline()
                }
            }
            PanelButton(
                Icons.Default.Edit,
                stringResource(R.string.gear_panel_edit),
                if (shown.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
                onEdit
            )
            PanelButton(Icons.Default.Settings, stringResource(R.string.quick_settings_all_settings)) { openSystem(Settings.ACTION_SETTINGS) }
        }
        // One parent for every tile, so a tile being moved keeps the highlight.
        FlowRow(
            modifier = Modifier.fillMaxWidth().appMoveKeys(move, rowSize = { 2 }) { delta ->
                val id = move.carrying ?: return@appMoveKeys
                val step = clampedStep(shown.indexOf(id), delta, shown.lastIndex)
                if (step != 0) GearPanelTiles.set(context, moveGearTile(tileIds, shown, id, step))
            },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = 2
        ) {
            var column = 0
            shown.forEachIndexed { index, id ->
                val apps = when (id) {
                    GearShortcut.PINNED_APPS.id -> pinnedApps
                    GearShortcut.RECENT_APPS.id -> recentApps
                    else -> null
                }
                val wide = apps != null || id == GearShortcut.NOW_PLAYING.id
                // A wide card starts a line of its own: a gap after a tile left alone above it.
                if (wide && column == 1) { Spacer(Modifier.weight(1f)); column = 0 }
                key(id) {
                    val focus = Modifier.focusRequester(tileFocus.getOrPut(id) { FocusRequester() })
                        .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                    if (apps != null) {
                        GearAppsTile(
                            title = if (id == GearShortcut.RECENT_APPS.id) stringResource(R.string.gear_panel_recent_apps) else null,
                            apps = apps,
                            firstModifier = focus,
                            onOpen = { openGearPin(context, it); onDismiss() },
                            onLongClick = { menuFor = id },
                            moving = move.carrying == id
                        )
                    } else if (wide) nowPlaying?.let {
                        GearNowPlayingTile(
                            now = it,
                            songModifier = focus,
                            onOpen = { openShortcut(GearShortcut.NOW_PLAYING) },
                            onLongClick = { menuFor = id },
                            moving = move.carrying == id
                        )
                    } else {
                        QuickSettingsTile(tile(id), Modifier.weight(1f).then(focus).gearStop(), moving = move.carrying == id, onLongClick = { menuFor = id })
                    }
                }
                if (!wide) column = 1 - column
            }
            if (column == 1) Spacer(Modifier.weight(1f))
        }
        if (LauncherClockVisibility.Spot.NOTIFICATIONS_BUTTON in rememberHiddenClockSpots()) QuickSettingsNotifications(firstFocus, onDismissPanel = onDismiss)
    } }

    if (sleepTimerOpen) GearSleepTimerMenu(onDismiss = { sleepTimerOpen = false }, onHome = onDismiss)

    menuFor?.let { id ->
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.tryRequestFocus() }
        NuvioMenuDialog(title = tile(id).label, onDismiss = { menuFor = null }, onHome = onDismiss) {
            NuvioMenuRow(
                stringResource(R.string.gear_panel_move),
                onClick = {
                    menuFor = null
                    move.pickUp(id)
                    android.widget.Toast.makeText(context, R.string.app_move_hint, android.widget.Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.focusRequester(first),
                enabled = shown.size > 1
            )
            NuvioMenuRow(stringResource(R.string.gear_panel_remove), onClick = {
                menuFor = null
                // The highlight goes to the tile before it, or the one that takes its place.
                val index = shown.indexOf(id)
                val next = shown.getOrNull(index - 1) ?: shown.getOrNull(index + 1)
                (tileFocus[next] ?: firstFocus).tryRequestFocus()
                GearPanelTiles.set(context, tileIds - id)
            })
            if (id == GearShortcut.PINNED_APPS.id) NuvioMenuRow(stringResource(R.string.gear_panel_choose_apps), onClick = { menuFor = null; onChooseApps() })
            settings?.byId?.get(id)?.takeIf { switches.find(it) != null }?.let { setting ->
                NuvioMenuRow(stringResource(R.string.gear_panel_open_setting), onClick = { menuFor = null; openSetting(setting) })
            }
            NuvioMenuRow(stringResource(R.string.gear_panel_edit), onClick = { menuFor = null; onEdit() })
        }
    }
}

private const val TV_SETTINGS_PACKAGE = "com.android.tv.settings"
private const val TV_SOUND_ACTION = "com.android.tv.action.VIEW_SOUND_SETTINGS"

// Settings apps to look in for a page by name, besides whichever answers the main Settings page.
private val SETTINGS_PACKAGES = listOf(TV_SETTINGS_PACKAGE, "com.amazon.tv.settings.v2", "com.amazon.tv.settings")
// Page names, best first: Shield and Android TV's "Remotes & accessories", Fire TV's "Controllers & Bluetooth".
private val BLUETOOTH_PAGES = listOf("Accessories", "ConnectedDevices", "BluetoothSettings", "Bluetooth", "Controllers", "Remotes")
// Shield has no Display page of its own: Display & Sound (DisplaySoundActivity) is it.
private val DISPLAY_PAGES = listOf("DisplaySound", "DisplaySettings", "Display")
private val ACCESSIBILITY_PAGES = listOf("AccessibilitySettings", "Accessibility")
private const val STUB_PACKAGE = "com.google.android.tv.frameworkpackagestubs"
private val SOUND_PAGES = listOf("DisplaySound", "SoundSettings", "SoundActivity", "AudioSettings", "Sound", "Audio")
// Pages that need something passed in, or are a pop-up step rather than a menu.
private val NOT_A_MENU = listOf("Pair", "Dialog", "Request", "Receiver", "Confirm", "Add", "Rename", "Unpair", "Picker")

/** Settings pages that were listed but didn't stay open when started (see startFirstThatStays). */
private object PagesThatDontOpen {
    val names = mutableSetOf<String>()
    /** Pages seen to open and stay on this TV: never skipped. */
    val opened = mutableSetOf<String>()
    var last: String? = null
}

/** The TV Settings app's page whose name has one of [names] (the first name that matches wins), or null. */
private fun settingsPageByName(context: Context, names: List<String>): Intent? = runCatching {
    if (names.isEmpty()) return@runCatching null
    val pm = context.packageManager
    val main = pm.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName
    val pages = (listOfNotNull(main) + SETTINGS_PACKAGES).distinct().flatMap { pkg ->
        runCatching { pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES).activities?.toList() }.getOrNull().orEmpty()
    }.filter { page ->
        val name = page.name.substringAfterLast('.')
        page.exported && page.permission == null && NOT_A_MENU.none { name.contains(it, ignoreCase = true) }
    }
    names.firstNotNullOfOrNull { wanted -> pages.firstOrNull { it.name.substringAfterLast('.').contains(wanted, ignoreCase = true) } }
        ?.let { Intent().setClassName(it.packageName, it.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
}.getOrNull()

/** [on]: a setting the tile switches, and whether it's on. */
private class QuickTile(
    val icon: ImageVector,
    val label: String,
    val value: String?,
    val art: Boolean = false,
    val on: Boolean? = null,
    val onClick: () -> Unit
)

/**
 * The panel's buttons: frosted, white with dark text when focused. [filled] off: nothing drawn until it's focused.
 * [lit]: a switch that's on.
 */
@Composable
internal fun quickTileColors(filled: Boolean = true, lit: Boolean = false) = CardDefaults.colors(
    containerColor = Color.White.copy(alpha = if (lit) 0.28f else if (filled) 0.10f else 0f),
    contentColor = Color.White,
    focusedContainerColor = Color.White,
    focusedContentColor = Color(0xFF0E2433)
)

/** Google TV's Quick Settings look: rounded frosted tiles that turn white with dark text when focused. */
@Composable
private fun QuickSettingsTile(tile: QuickTile, modifier: Modifier = Modifier, moving: Boolean = false, onLongClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val movingBorder = Border(BorderStroke(4.dp, NuvioTheme.colors.Secondary), shape = shape)
    Card(
        onClick = tile.onClick,
        onLongClick = onLongClick,
        modifier = if (tile.on == null) modifier else modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(tile.on)
        },
        shape = CardDefaults.shape(shape),
        colors = quickTileColors(lit = tile.on == true),
        border = CardDefaults.border(border = if (moving) movingBorder else Border.None, focusedBorder = if (moving) movingBorder else Border.None),
        scale = CardDefaults.scale(focusedScale = if (moving) 1.08f else 1.03f)
    ) {
        // Every tile the same height, with room for a label on two lines (or a label and its value).
        Box(Modifier.fillMaxWidth().height(60.dp)) {
            if (tile.art) ScreensaverTileArt(Modifier.matchParentSize())
            Row(
                Modifier.matchParentSize().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(tile.icon, contentDescription = null, tint = LocalContentColor.current, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    // The panel's own labels fit on one line in its 440dp; a setting's name can take two.
                    Text(
                        tile.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = LocalContentColor.current,
                        maxLines = if (tile.value == null) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    tile.value?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = LocalContentColor.current.copy(alpha = 0.7f), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** The Screensaver tile's picture, as on Google TV: soft hills rising behind the label and a moon to the right of it, both faded so they read as background. */
@Composable
private fun ScreensaverTileArt(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(Color.White.copy(alpha = 0.18f), radius = h * 0.15f, center = androidx.compose.ui.geometry.Offset(w * 0.80f, h * 0.36f))
        fun hills(top: Float, phase: Float, color: Color) {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, h)
                lineTo(0f, h * top)
                val steps = 24
                for (i in 0..steps) {
                    val x = w * i / steps
                    val y = h * top + h * 0.07f * kotlin.math.sin((i.toFloat() / steps) * 6.28f * 1.5f + phase)
                    lineTo(x, y)
                }
                lineTo(w, h)
                close()
            }
            drawPath(path, color)
        }
        hills(0.55f, 0f, Color(0xFF6FB6E0).copy(alpha = 0.08f))
        hills(0.70f, 2f, Color(0xFF9AD0F0).copy(alpha = 0.10f))
    }
}

/** A round button beside the clock. Its name shows only while it has the highlight, as on Google TV. */
@Composable
private fun PanelButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // The name hangs below the button without taking room, so the button stays level with the clock.
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        Card(
            onClick = onClick,
            modifier = modifier.gearStop().onFocusChanged { focused = it.hasFocus },
            shape = CardDefaults.shape(CircleShape),
            colors = quickTileColors(),
            border = CardDefaults.border(focusedBorder = Border.None),
            scale = CardDefaults.scale(focusedScale = 1.05f)
        ) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    contentDescription = label,
                    tint = LocalContentColor.current,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        if (focused) Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = NuvioTheme.colors.TextSecondary,
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomCenter).offset(y = 20.dp).wrapContentWidth(unbounded = true)
        )
    }
}

private fun formatQuickSettingsTime(context: Context, millis: Long): String {
    val pattern = if (LauncherClockFormat.is24(context)) "HH:mm" else "h:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
}

/** Android TV's audio output picker (TV system UI, Android 12+), or null where the TV doesn't have it. */
private fun audioOutputPickerIntent(context: Context): Intent? = runCatching {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return@runCatching null
    Intent().setClassName("com.android.systemui", "com.android.systemui.media.dialog.tv.TvMediaOutputDialogActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        .takeIf { context.packageManager.resolveActivity(it, 0) != null }
}.getOrNull()

/** Google TV's Google Home panel, or null where the TV doesn't have it. */
internal fun googleHomePanelIntent(context: Context): Intent? = runCatching {
    Intent().setClassName("com.google.android.apps.tv.dreamx", "com.google.android.libraries.tv.smarthome.core.SmartHomeMainActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        .takeIf { context.packageManager.resolveActivity(it, 0) != null }
}.getOrNull()

/** What the sound is going to now ("HDMI", a Bluetooth speaker's name…), or null for the TV's own speakers. */
internal fun activeAudioOutputName(context: Context): String? = runCatching {
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val devices = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val external = devices.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            it.type == AudioDeviceInfo.TYPE_HDMI_ARC || it.type == AudioDeviceInfo.TYPE_HDMI_EARC ||
            it.type == AudioDeviceInfo.TYPE_HDMI
    }
    external?.productName?.toString()?.takeIf { it.isNotBlank() }
}.getOrNull()
