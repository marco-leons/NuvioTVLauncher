package com.nuvio.tv.ui.screens.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.MainActivity
import com.nuvio.tv.NUTUBE_LABEL
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.ButtonAction
import com.nuvio.tv.core.launcher.ButtonKeyEventHandler
import com.nuvio.tv.core.launcher.MappablePage
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.launcher.LauncherMenuActions
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.data.LiveTvChannelStore
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.LiveUserState
import com.nuvio.tv.livetv.parental.ParentalControls
import com.nuvio.tv.livetv.sports.SportsRepository
import com.nuvio.tv.music.MusicLaunchRequest
import com.nuvio.tv.radio.RADIO_MENU_ICON
import com.nuvio.tv.radio.RadioLibrary
import com.nuvio.tv.radio.RadioLogos
import com.nuvio.tv.radio.RadioPlayback
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** One button in the panel's lines of apps: an app, a page of Nuvio, a radio station or a TV channel. */
internal class GearPin(
    /** An app's package name; the others start with one of [GearPinIds]' prefixes. */
    val id: String,
    val label: String,
    val icon: ImageVector? = null,
    @param:RawRes val iconRes: Int? = null,
    /** An app's own icon; [glyph] is one drawn in the text's colour. */
    val image: ImageBitmap? = null,
    val glyph: Boolean = false,
    /** A station's or channel's logo; [icon] stands in when it can't be loaded. */
    val logo: String? = null
)

/** What the ids of pins that aren't apps start with. */
internal object GearPinIds {
    const val PAGE = "nuvio:"
    const val STATION = "radio:"
    const val CHANNEL = "channel:"

    fun isApp(id: String): Boolean = listOf(PAGE, STATION, CHANNEL).none { id.startsWith(it) }
}

/** The pages of Nuvio that can be pinned, in the order Choose Pinned Apps lists them. [id] is [SideMenuPages]'s. */
internal enum class GearPage(
    val id: String,
    /** Null for nuTube, whose name isn't translated. */
    @param:StringRes val label: Int?,
    val action: ButtonAction,
    val icon: ImageVector? = null,
    @param:RawRes val iconRes: Int? = null
) {
    NUTUBE(SideMenuPages.YOUTUBE, null, ButtonAction.OpenPage(MappablePage.ONETUBE), iconRes = R.raw.sidebar_nutube),
    MUSIC(SideMenuPages.MUSIC, R.string.music_nav_label, ButtonAction.OpenPage(MappablePage.MUSIC), Icons.Default.LibraryMusic),
    RADIO(SideMenuPages.RADIO, R.string.radio_nav_label, ButtonAction.OpenPage(MappablePage.MUSIC), RADIO_MENU_ICON),
    LIVE_TV(SideMenuPages.LIVE_TV, R.string.iptv_settings_live_tv, ButtonAction.OpenTvGuide, Icons.Default.LiveTv),
    SPORTS(SideMenuPages.SPORTS, R.string.button_mapper_page_sports, ButtonAction.OpenPage(MappablePage.SPORTS), Icons.Default.EmojiEvents),
    ON_DEMAND(SideMenuPages.ON_DEMAND, R.string.button_mapper_page_on_demand, ButtonAction.OpenPage(MappablePage.ON_DEMAND), Icons.Default.VideoLibrary),
    RECORDINGS(SideMenuPages.RECORDINGS, R.string.button_mapper_page_recordings, ButtonAction.OpenPage(MappablePage.RECORDINGS), Icons.Default.RadioButtonChecked),
    DOWNLOADS(SideMenuPages.DOWNLOADS, R.string.button_mapper_page_downloads, ButtonAction.OpenPage(MappablePage.DOWNLOADS), Icons.Default.Download),
    LIBRARY(SideMenuPages.LIBRARY, R.string.nav_library, ButtonAction.OpenLibrary, iconRes = R.raw.sidebar_library),
    DISCOVER(SideMenuPages.DISCOVER, R.string.nav_discover, ButtonAction.OpenPage(MappablePage.DISCOVER), Icons.Default.Explore),
    SEARCH(SideMenuPages.SEARCH, R.string.nav_search, ButtonAction.OpenSearch, iconRes = R.raw.sidebar_search),
    CALENDAR(SideMenuPages.CALENDAR, R.string.nav_calendar, ButtonAction.OpenPage(MappablePage.CALENDAR), Icons.Default.CalendarMonth),
    HOME(SideMenuPages.HOME, R.string.nav_home, ButtonAction.OpenHome, Icons.Default.Home),
    PROFILES("profiles", R.string.settings_profiles, ButtonAction.OpenProfileSwitcher, Icons.Default.People);

    companion object {
        /** The pages that aren't switched off in Menu & Features. */
        fun available(settings: LiveTvSettings, sportsOn: Boolean, discover: DiscoverLocation): List<GearPage> {
            val hidden = SideMenuPages.hidden(settings.sideMenuHidden)
            return entries.filter { page ->
                when (page) {
                    LIVE_TV -> settings.showInSidebar
                    SPORTS -> sportsOn
                    ON_DEMAND -> settings.onDemandEnabled && settings.onDemandInSidebar
                    RECORDINGS -> settings.showInSidebar && settings.recordingsInSidebar
                    DISCOVER -> discover != DiscoverLocation.OFF
                    // Its menu entry is off until it's asked for, so only Music being off takes it away.
                    RADIO -> MUSIC.id !in hidden
                    else -> page.id !in hidden
                }
            }
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface GearPinsEntryPoint {
    fun liveTvPreferences(): LiveTvPreferences
    fun liveTvRepository(): LiveTvRepository
    fun channelStore(): LiveTvChannelStore
    fun sportsRepository(): SportsRepository
    fun layoutPreferences(): LayoutPreferenceDataStore
}

@Composable
internal fun rememberGearPinsEntryPoint(): GearPinsEntryPoint {
    val context = LocalContext.current.applicationContext
    return remember(context) { EntryPointAccessors.fromApplication(context, GearPinsEntryPoint::class.java) }
}

/** Nuvio's pages that can be pinned. */
@Composable
internal fun rememberGearPages(): List<GearPin> {
    val entry = rememberGearPinsEntryPoint()
    // Nothing until the settings are read, so a page that's off never shows for a moment.
    val settings = remember(entry) { entry.liveTvPreferences().settings }.collectAsStateWithLifecycle(initialValue = null).value
    val discover = remember(entry) { entry.layoutPreferences().discoverLocation }.collectAsStateWithLifecycle(initialValue = null).value
    val sports by remember(entry) { entry.sportsRepository().settings }.collectAsStateWithLifecycle()
    if (settings == null || discover == null) return emptyList()
    return GearPage.available(settings, sports.showInSidebar, discover).map { page ->
        GearPin(GearPinIds.PAGE + page.id, page.label?.let { stringResource(it) } ?: NUTUBE_LABEL, page.icon, page.iconRes)
    }
}

/** The favorite radio stations. */
@Composable
internal fun rememberGearStations(): List<GearPin> {
    val context = LocalContext.current
    remember { RadioLibrary.init(context); RadioLogos.init(context) }
    val favorites by RadioLibrary.favorites.collectAsStateWithLifecycle()
    val logos by RadioLogos.found.collectAsStateWithLifecycle()
    return remember(favorites, logos) {
        favorites.map { GearPin(GearPinIds.STATION + it.id, it.name, RADIO_MENU_ICON, logo = RadioLogos.logoFor(it, logos)) }
    }
}

/** The favorite TV channels, without hidden ones and ones behind the PIN. Only reads the channels when [wanted]. */
@Composable
internal fun rememberGearChannels(wanted: Boolean): List<GearPin> {
    if (!wanted) return emptyList()
    val entry = rememberGearPinsEntryPoint()
    LaunchedEffect(entry) { entry.liveTvRepository().ensureLoaded() }
    val channels by remember(entry) { entry.channelStore().displayChannels }.collectAsStateWithLifecycle()
    val user = remember(entry) { entry.liveTvPreferences().userState }.collectAsStateWithLifecycle(initialValue = null).value
    val settings = remember(entry) { entry.liveTvPreferences().settings }.collectAsStateWithLifecycle(initialValue = null).value
    val unlocked by ParentalControls.unlocked.collectAsStateWithLifecycle()
    return remember(channels, user, settings, unlocked) {
        if (user == null || settings == null) emptyList()
        else favoriteChannels(channels, user, settings).map { GearPin(GearPinIds.CHANNEL + it.key, it.name, Icons.Default.LiveTv, logo = it.logo ?: it.logoBackup) }
    }
}

/** [user]'s favorites among [channels], in their order, that may be shown without asking for the PIN. */
internal fun favoriteChannels(channels: List<LiveChannel>, user: LiveUserState, settings: LiveTvSettings): List<LiveChannel> {
    if (!settings.showInSidebar) return emptyList()
    val favorites = user.favorites.toSet()
    val byKey = channels.filter { it.key in favorites }.associateBy { it.key }
    return user.favorites.mapNotNull { byKey[it] }.filter {
        it.key !in user.hiddenChannels && it.groupId !in user.hiddenGroups && !user.hidesPlaylistOf(it) &&
            !ParentalControls.isLocked(it.groupId, it.group, settings, user.lockedGroups)
    }
}

/** Opens what [id] pins: starts the app, the page or the TV channel, or plays the radio station right away. */
internal fun openGearPin(context: Context, id: String) {
    when {
        id.startsWith(GearPinIds.PAGE) -> {
            val page = GearPage.entries.firstOrNull { it.id == id.removePrefix(GearPinIds.PAGE) } ?: return
            if (page == GearPage.RADIO) MusicLaunchRequest.requestRadio()
            ButtonKeyEventHandler.fromContext(context)?.actionExecutor?.execute(page.action)
        }
        id.startsWith(GearPinIds.STATION) -> {
            // Next and Previous then go through the favorites.
            val stations = RadioLibrary.favorites.value
            RadioPlayback.play(context.applicationContext, stations, stations.indexOfFirst { it.id == id.removePrefix(GearPinIds.STATION) })
        }
        id.startsWith(GearPinIds.CHANNEL) -> context.applicationContext.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("nuvio://livetv/channel/" + Uri.encode(id.removePrefix(GearPinIds.CHANNEL))), context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        else -> LauncherMenuActions.open(id)
    }
}
