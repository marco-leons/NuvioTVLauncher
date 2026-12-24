package com.nuvio.tv.ui.screens.home

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.ui.screens.party.PartyViewModel
import com.nuvio.tv.ui.screens.settings.ExperienceModeSettingsViewModel
import com.nuvio.tv.ui.screens.settings.ProfileSettingsViewModel
import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.ui.screens.settings.SettingsSearchResult
import com.nuvio.tv.ui.screens.settings.SettingsSectionSpec
import com.nuvio.tv.ui.screens.settings.settingsSearchCatalogue
import com.nuvio.tv.ui.screens.settings.settingsSectionSpec
import com.nuvio.tv.ui.screens.settings.visibleSettingsCategories
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.Locale

/** The gear panel's own tiles, in their standard order. [id] is what [GearPanelTiles] saves: don't change it. */
internal enum class GearShortcut(val id: String, @param:StringRes val label: Int, val icon: ImageVector) {
    /** Two tiles wide, and only there while something plays: see [GearNowPlayingTile]. */
    NOW_PLAYING("now_playing", R.string.launcher_settings_section_now_playing, Icons.Default.MusicNote),
    /** Two tiles wide, and only there with an app to show: see [GearPanelPins] and [GearAppsTile]. */
    PINNED_APPS("pinned_apps", R.string.gear_panel_pinned_apps, Icons.Default.PushPin),
    /** Two tiles wide, and only there once an app has been used: see [com.nuvio.tv.core.apps.RecentApps]. */
    RECENT_APPS("recent_apps", R.string.gear_panel_recent_apps, Icons.Default.History),
    APPS("apps", R.string.apps_title, Icons.Default.Apps),
    LAUNCHER_SETTINGS("launcher_settings", R.string.home_drawer_nuvio_settings, Icons.Default.Home),
    LIBRARY("library", R.string.quick_settings_library, Icons.Default.VideoLibrary),
    SLEEP_TIMER("sleep_timer", R.string.music_settings_sleep_timer, Icons.Default.Bedtime),
    WATCH_PARTY("watch_party", R.string.party_title, Icons.Rounded.Groups),
    SCREENSAVER("screensaver", R.string.quick_settings_screensaver, Icons.Default.Wallpaper),
    NETWORK("network", R.string.quick_settings_network, Icons.Default.SettingsEthernet),
    BLUETOOTH("bluetooth", R.string.quick_settings_bluetooth, Icons.Default.Bluetooth),
    DISPLAY("display", R.string.quick_settings_display, Icons.Default.Tv),
    AUDIO_OUTPUT("audio_output", R.string.quick_settings_audio_output, Icons.Default.VolumeUp),
    ACCESSIBILITY("accessibility", R.string.quick_settings_accessibility, Icons.Default.Accessibility),
    GOOGLE_HOME("google_home", R.string.quick_settings_google_home, Icons.Default.Lightbulb)
}

/**
 * Which tiles the gear panel shows, in order: a [GearShortcut]'s id, or [gearTileId] of a page or setting. Nothing is
 * stored until it's changed, so an untouched panel gets new standard tiles. Settings Sync carries it to other TVs.
 */
internal object GearPanelTiles {
    /** [GearNotifications] keeps its choice in the same file. */
    const val PREFS = "launcher_gear_panel"
    private const val KEY = "tiles"
    /** Saved since the cards were added: a list from before gets them on top, once. */
    private const val KEY_HAS_CARDS = "has_cards"
    val standard: List<String> = GearShortcut.entries.map { it.id }
    /** The tiles a whole line wide, which go on top unless they're moved. */
    val cards: List<String> = listOf(GearShortcut.NOW_PLAYING, GearShortcut.PINNED_APPS, GearShortcut.RECENT_APPS).map { it.id }

    private val _tiles = MutableStateFlow<List<String>?>(null)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun tiles(context: Context): StateFlow<List<String>?> {
        if (_tiles.value == null) {
            val saved = decode(prefs(context).getString(KEY, null))
            if (saved != null && !prefs(context).getBoolean(KEY_HAS_CARDS, false)) set(context, withCardsOnTop(saved))
            else _tiles.value = saved ?: standard
        }
        return _tiles
    }

    fun set(context: Context, tiles: List<String>) {
        prefs(context).edit().putString(KEY, JSONArray(tiles).toString()).putBoolean(KEY_HAS_CARDS, true).apply()
        _tiles.value = tiles
    }

    internal fun withCardsOnTop(tiles: List<String>): List<String> = cards + (tiles - cards.toSet())

    /** Adds the tile at the end (a card on top), or takes it off. */
    fun toggle(context: Context, id: String) {
        val now = tiles(context).value.orEmpty()
        set(
            context,
            when (id) {
                in now -> now - id
                in cards -> cardOnTop(now, id)
                else -> now + id
            }
        )
    }

    /** Puts the panel's own tile [shortcut] back when it was taken off. */
    fun show(context: Context, shortcut: GearShortcut) {
        if (shortcut.id !in tiles(context).value.orEmpty()) toggle(context, shortcut.id)
    }

    /** [card] above everything but the cards that go before it and are still on top. */
    internal fun cardOnTop(tiles: List<String>, card: String): List<String> {
        val before = tiles.takeWhile { it in cards && cards.indexOf(it) < cards.indexOf(card) }.size
        return tiles.take(before) + card + tiles.drop(before)
    }

    /** Settings Sync wrote this from another TV: read it again. */
    fun reload(context: Context) { _tiles.value = null; tiles(context) }

    internal fun decode(json: String?): List<String>? = json?.let {
        runCatching { JSONArray(it).let { a -> List(a.length()) { i -> a.getString(i) } }.distinct() }.getOrNull()
    }
}

/** [all] with [id] moved [delta] places among the [shown] tiles; tiles this TV can't show keep their places. */
internal fun moveGearTile(all: List<String>, shown: List<String>, id: String, delta: Int): List<String> {
    val from = shown.indexOf(id)
    if (from < 0) return all
    val moved = shown.toMutableList().apply { add((from + delta).coerceIn(0, shown.lastIndex), removeAt(from)) }.iterator()
    val slots = shown.toSet()
    return all.map { if (it in slots) moved.next() else it }
}

/** A settings page's or a single setting's id on the panel. The setting's English name, so it survives a language change. */
internal val SettingsSearchResult.gearTileId: String
    get() = destination?.let { "setting:${category.name}/${it.section.orEmpty()}/$stableTitle" } ?: "page:${category.name}"

/** Every settings page and setting that can go on the panel, as this profile sees them. */
internal class GearPanelSettings(val pages: List<SettingsSectionSpec>, val all: List<SettingsSearchResult>) {
    val byId: Map<String, SettingsSearchResult> = all.associateBy { it.gearTileId }
    private val icons = pages.associate { it.category to it.icon }
    fun icon(category: SettingsCategory): ImageVector? = icons[category]
}

/** The settings list last built and what it was built for: hundreds of names in two languages, too slow to redo each time the panel opens. */
@Volatile
private var builtSettings: Pair<Any, GearPanelSettings>? = null

/**
 * The settings the panel can show, or null for the moment it takes to know the profile's Essential or Advanced mode
 * and to list them.
 */
@Composable
internal fun rememberGearPanelSettings(
    profileViewModel: ProfileSettingsViewModel = hiltViewModel(),
    experienceModeViewModel: ExperienceModeSettingsViewModel = hiltViewModel()
): GearPanelSettings? {
    val context = LocalContext.current
    val primaryProfile by profileViewModel.isPrimaryProfileActive.collectAsState()
    val essential = remember(experienceModeViewModel) {
        experienceModeViewModel.mode.map<ExperienceMode?, Boolean?> { it == ExperienceMode.ESSENTIAL }
    }.collectAsState(initial = null).value ?: return null
    val pages = visibleSettingsCategories(
        isPrimaryProfile = primaryProfile,
        isEssentialMode = essential,
        isDebugBuild = com.nuvio.tv.BuildConfig.IS_DEBUG_BUILD,
        hasInAppUpdates = com.nuvio.tv.core.build.AppFeaturePolicy.inAppUpdatesEnabled
    ).filter { it != SettingsCategory.SEARCH }.map { settingsSectionSpec(it, essential) }
    val key = Triple(pages, essential, LocalConfiguration.current.locales)
    return produceState(initialValue = builtSettings?.takeIf { it.first == key }?.second, key) {
        value = builtSettings?.takeIf { it.first == key }?.second ?: withContext(Dispatchers.Default) {
            val english = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) })
            GearPanelSettings(pages, settingsSearchCatalogue(pages.associate { it.category to it.title }, essential, english::getString, context::getString))
        }.also { builtSettings = key to it }
    }.value
}

private var panelWarmed = false

/**
 * Reads what the gear panel shows a few seconds after Home comes up, so its first opening isn't the slow one. Put in
 * Home; it shows nothing, and runs once until the app restarts.
 */
@Composable
internal fun WarmGearPanel() {
    var reading by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (panelWarmed) return@LaunchedEffect
        delay(4_000)
        panelWarmed = true
        reading = true
        delay(4_000)
        reading = false
    }
    if (!reading) return
    rememberGearShortcuts()
    rememberGearPinnedApps()
    rememberGearRecentApps()
    if (hasSettingTiles() && rememberGearPanelSettings() != null) rememberGearSwitches()
}

/** Whether a settings page or setting was put on the panel: only then is the list of settings needed. */
@Composable
internal fun hasSettingTiles(): Boolean {
    val tiles by GearPanelTiles.tiles(LocalContext.current).collectAsState()
    return tiles.orEmpty().any { it !in GearPanelTiles.standard }
}

/** The panel's own tiles this TV has: Watch Party and Google Home aren't everywhere. */
@Composable
internal fun rememberGearShortcuts(partyViewModel: PartyViewModel = hiltViewModel()): List<GearShortcut> {
    val context = LocalContext.current
    val watchParty by partyViewModel.party.available.collectAsState()
    val googleHome = remember { googleHomePanelIntent(context) != null }
    return GearShortcut.entries.filter {
        when (it) {
            GearShortcut.WATCH_PARTY -> watchParty
            GearShortcut.GOOGLE_HOME -> googleHome
            else -> true
        }
    }
}
