package com.nuvio.tv.ui.screens.today

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.nuvio.tv.R
import com.nuvio.tv.core.today.CalendarFile
import com.nuvio.tv.core.today.News
import com.nuvio.tv.core.today.NewsSite
import com.nuvio.tv.core.today.Spot
import com.nuvio.tv.core.today.TodayChoices
import com.nuvio.tv.core.today.TodayHttp
import com.nuvio.tv.core.today.TodayKeys
import com.nuvio.tv.core.today.TodayPart
import com.nuvio.tv.core.today.TodaySettings
import com.nuvio.tv.core.today.TodoistTasks
import com.nuvio.tv.core.today.Travel
import com.nuvio.tv.core.today.TravelChoices
import com.nuvio.tv.livetv.ui.LiveTextField
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.home.HomeWeather
import com.nuvio.tv.ui.screens.settings.PanelSwitch
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What there is to set up for the Today page. The page's own panel and Experimental › Settings list these and open the same pop-ups. */
internal enum class TodaySetup(@param:StringRes val title: Int, @param:StringRes val about: Int) {
    PARTS(R.string.today_settings_parts, R.string.today_settings_parts_sub),
    STOPS(R.string.today_settings_stops, R.string.today_settings_stops_sub),
    PLACES(R.string.today_settings_places, R.string.today_settings_places_sub),
    NEWS(R.string.today_settings_news, R.string.today_settings_news_sub),
    CALENDAR(R.string.today_settings_calendar, R.string.today_settings_calendar_sub),
    TODOIST(R.string.today_todoist, R.string.today_settings_todoist_sub)
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface TodaySetupEntryPoint {
    fun settings(): TodaySettings
    fun travel(): Travel
    fun news(): News
    fun todoist(): TodoistTasks
    fun http(): TodayHttp
}

@Composable
internal fun rememberTodaySetup(): TodaySetupEntryPoint {
    val context = LocalContext.current
    return remember { EntryPointAccessors.fromApplication(context.applicationContext, TodaySetupEntryPoint::class.java) }
}

/** What is set up now for each of [TodaySetup], in a few words. */
@Composable
internal fun todaySetupValues(settings: TodaySettings): Map<TodaySetup, String> {
    val choices by remember { settings.choices }.collectAsState(TodayChoices())
    val travel by remember { settings.travel }.collectAsState(TravelChoices())
    val keys by remember { settings.keys }.collectAsState(TodayKeys())
    val none = stringResource(R.string.today_settings_none)
    val connected = stringResource(R.string.today_settings_connected)
    return mapOf(
        TodaySetup.PARTS to if (choices.hidden.isEmpty()) stringResource(R.string.today_settings_all_parts)
        else TodayPart.entries.filter { choices.shows(it) }.map { stringResource(partName(it)) }.joinToString().ifEmpty { none },
        TodaySetup.STOPS to travel.stops.joinToString { it.name }.ifEmpty { none },
        TodaySetup.PLACES to (listOfNotNull(travel.home) + travel.places).joinToString { it.name }.ifEmpty { none },
        TodaySetup.NEWS to choices.sites.joinToString { it.name }.ifEmpty { none },
        TodaySetup.CALENDAR to if (keys.calendar == null) none else connected,
        TodaySetup.TODOIST to if (keys.todoist == null) none else connected
    )
}

/** The pop-up for [setup]. On a profile whose settings are locked it asks for the PIN first. */
@Composable
internal fun TodaySetupDialog(setup: TodaySetup, onDismiss: () -> Unit) = SettingsLockGate(onDismiss) {
    val context = LocalContext.current
    val hooks = rememberTodaySetup()
    val settings = hooks.settings()
    val scope = rememberCoroutineScope()
    val choices by remember { settings.choices }.collectAsState(null)
    val travel by remember { settings.travel }.collectAsState(null)
    val keys by remember { settings.keys }.collectAsState(null)
    val chosen = choices ?: return@SettingsLockGate
    val trips = travel ?: return@SettingsLockGate
    val saved = keys ?: return@SettingsLockGate
    suspend fun find(text: String, stops: Boolean): List<Spot> {
        val near = trips.home?.let { it.lat to it.lon } ?: runCatching { HomeWeather.place(context) }.getOrNull()?.let { it.lat to it.lon }
        return hooks.travel().find(text, stops, near)
    }
    fun save(change: (TodayKeys) -> TodayKeys) { scope.launch(Dispatchers.IO) { settings.updateKeys(change) } }
    when (setup) {
        TodaySetup.PARTS -> PartsDialog(chosen, { part -> settings.update { if (it.shows(part)) it.copy(hidden = it.hidden + part.name) else it.copy(hidden = it.hidden - part.name) } }, onDismiss)
        TodaySetup.STOPS -> StopsDialog(trips.stops, { find(it, stops = true) }, { stops -> settings.updateTravel { it.copy(stops = stops) } }, onDismiss)
        TodaySetup.PLACES -> PlacesDialog(trips, { find(it, stops = false) }, { settings.updateTravel(it) }, onDismiss)
        TodaySetup.NEWS -> SitesDialog(chosen.sites, hooks.news()::site, { sites -> settings.update { it.copy(sites = sites) } }, onDismiss)
        TodaySetup.CALENDAR -> SecretDialog(
            setup, R.string.today_calendar_about, R.string.today_calendar_hint, R.string.today_calendar_wrong, saved.calendar != null,
            connect = { typed ->
                val link = "https://" + typed.substringAfter("://")
                CalendarFile.isCalendar(hooks.http().text(link, secret = true)).also { good -> if (good) save { it.copy(calendar = link) } }
            },
            onDisconnect = { save { it.copy(calendar = null) } }, onDismiss
        )
        TodaySetup.TODOIST -> SecretDialog(
            setup, R.string.today_todoist_about, R.string.today_todoist_hint, R.string.today_todoist_wrong, saved.todoist != null,
            connect = { key -> hooks.todoist().today(key); save { it.copy(todoist = key) }; true },
            onDisconnect = { save { it.copy(todoist = null) } }, onDismiss
        )
    }
}

@StringRes
internal fun partName(part: TodayPart): Int = when (part) {
    TodayPart.WEATHER -> R.string.home_top_bar_weather
    TodayPart.AGENDA -> R.string.calendar_view_agenda
    TodayPart.LISTS -> R.string.detail_lists_fallback
    TodayPart.TRAVEL -> R.string.today_travel
    TodayPart.SHOWS -> R.string.today_shows
    TodayPart.TRENDING -> R.string.today_trending
    TodayPart.NEWS -> R.string.genre_news
}

@Composable
internal fun PartsDialog(choices: TodayChoices, onSwitch: (TodayPart) -> Unit, onDismiss: () -> Unit) = SetupMenu(R.string.today_settings_parts, null, Unit, onDismiss) { first ->
    TodayPart.entries.forEachIndexed { i, part ->
        PanelSwitch(stringResource(partName(part)), choices.shows(part), if (i == 0) Modifier.focusRequester(first) else Modifier) { onSwitch(part) }
    }
}

@Composable
internal fun StopsDialog(stops: List<Spot>, find: suspend (String) -> List<Spot>, onChange: (List<Spot>) -> Unit, onDismiss: () -> Unit) {
    var searching by remember { mutableStateOf(false) }
    if (searching) return SearchDialog(R.string.today_travel_add_stop, R.string.today_search_stop_hint, find, { searching = false }) { spot ->
        searching = false
        onChange((stops.filter { it.id != spot.id } + spot).takeLast(MOST_STOPS))
    }
    SetupMenu(R.string.today_settings_stops, R.string.today_settings_stops_sub, stops, onDismiss) { first ->
        val add = Modifier.focusRequester(first)
        if (stops.size < MOST_STOPS) NuvioMenuRow(stringResource(R.string.today_travel_add_stop), { searching = true }, add)
        stops.forEachIndexed { i, stop ->
            NuvioMenuRow(stop.name, { onChange(stops - stop) }, if (i == 0 && stops.size == MOST_STOPS) add else Modifier, value = stringResource(R.string.today_remove))
        }
    }
}

@Composable
internal fun PlacesDialog(travel: TravelChoices, find: suspend (String) -> List<Spot>, onChange: ((TravelChoices) -> TravelChoices) -> Unit, onDismiss: () -> Unit) {
    var searching by remember { mutableStateOf<Boolean?>(null) }
    searching?.let { home ->
        return SearchDialog(if (home) R.string.today_home_pick else R.string.today_place_add, R.string.today_search_place_hint, find, { searching = null }) { spot ->
            searching = null
            onChange { if (home) it.copy(home = spot) else it.copy(places = (it.places.filter { old -> old.name != spot.name } + spot).takeLast(MOST_PLACES)) }
        }
    }
    SetupMenu(R.string.today_settings_places, R.string.today_settings_places_sub, travel, onDismiss) { first ->
        NuvioMenuRow(stringResource(R.string.today_home), { searching = true }, Modifier.focusRequester(first), value = travel.home?.name ?: stringResource(R.string.today_settings_none))
        if (travel.home != null) {
            if (travel.places.size < MOST_PLACES) NuvioMenuRow(stringResource(R.string.today_place_add), { searching = false })
            travel.places.forEach { place -> NuvioMenuRow(place.name, { onChange { it.copy(places = it.places - place) } }, value = stringResource(R.string.today_remove)) }
            NuvioMenuRow(stringResource(R.string.today_home_remove), { onChange { TravelChoices(stops = it.stops) } })
        }
    }
}

@Composable
internal fun SitesDialog(sites: List<NewsSite>, find: suspend (String) -> NewsSite?, onChange: (List<NewsSite>) -> Unit, onDismiss: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    if (adding) return AskDialog(R.string.today_site_add, R.string.today_site_add_sub, R.string.today_site_hint, R.string.today_list_add, { adding = false }) { typed ->
        val site = find(typed)
        if (site != null) { onChange(sites.filter { it.feed != site.feed } + site); adding = false }
        if (site == null) R.string.today_site_none else null
    }
    SetupMenu(R.string.today_settings_news, R.string.today_settings_news_sub, Unit, onDismiss) { first ->
        NuvioMenuRow(stringResource(R.string.today_site_add), { adding = true }, Modifier.focusRequester(first), description = stringResource(R.string.today_site_add_sub))
        (SITES + sites.filter { own -> SITES.none { it.feed == own.feed } }).forEach { site ->
            val on = sites.any { it.feed == site.feed }
            PanelSwitch(site.name, on) { onChange(if (on) sites.filter { it.feed != site.feed } else sites + site) }
        }
    }
}

/** A menu whose highlight starts on what gets the requester, and goes back there when [on] changes: the row that was on may be gone. */
@Composable
private fun SetupMenu(@StringRes title: Int, @StringRes about: Int?, on: Any?, onDismiss: () -> Unit, rows: @Composable (FocusRequester) -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(on) { requestFocusWhenReady(first) }
    NuvioMenuDialog(stringResource(title), onDismiss, subtitle = about?.let { stringResource(it) }, suppressFirstKeyUp = false) { rows(first) }
}

/** Types a name, and picks from what is found. */
@Composable
internal fun SearchDialog(@StringRes title: Int, @StringRes hint: Int, find: suspend (String) -> List<Spot>, onDismiss: () -> Unit, onPick: (Spot) -> Unit) {
    var found by remember { mutableStateOf<List<Spot>?>(null) }
    found?.let { return FoundDialog(title, it, { found = null }, onPick) }
    AskDialog(title, null, hint, R.string.today_search, onDismiss) { typed ->
        val spots = find(typed)
        if (spots.isEmpty()) R.string.today_search_none else { found = spots; null }
    }
}

@Composable
internal fun FoundDialog(@StringRes title: Int, spots: List<Spot>, onDismiss: () -> Unit, onPick: (Spot) -> Unit) = SetupMenu(title, null, spots, onDismiss) { first ->
    spots.forEachIndexed { i, spot -> NuvioMenuRow(spot.name, { onPick(spot) }, if (i == 0) Modifier.focusRequester(first) else Modifier, description = spot.area) }
}

/** Asks for one line of text. [onDone] works with it, and says what is wrong with it or null. */
@Composable
internal fun AskDialog(
    @StringRes title: Int, @StringRes about: Int?, @StringRes hint: Int, @StringRes action: Int, onDismiss: () -> Unit, secret: Boolean = false, onDone: suspend (String) -> Int?
) = NuvioDialog(onDismiss, stringResource(title), about?.let { stringResource(it) }, suppressFirstKeyUp = false, contentSpacing = NuvioTheme.spacing.md) {
    AskForm(hint, action, onDismiss, secret, onDone)
}

/** What is in [AskDialog]. */
@Composable
internal fun AskForm(@StringRes hint: Int, @StringRes action: Int, onDismiss: () -> Unit, secret: Boolean, onDone: suspend (String) -> Int?) {
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(first) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf<Int?>(null) }
    val done: () -> Unit = {
        if (!busy && text.isNotBlank()) scope.launch {
            busy = true
            wrong = try { onDone(text.trim()) } catch (e: CancellationException) { throw e } catch (_: TodayHttp.Refused) { R.string.today_refused } catch (_: Exception) { R.string.today_failed_sub }
            busy = false
        }
    }
    LiveTextField(text, { text = it; wrong = null }, stringResource(hint), first, password = secret, onDone = done)
    if (busy) SmallLine(stringResource(R.string.today_checking)) else wrong?.let { SmallLine(stringResource(it), lines = 2) }
    Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        NuvioActionButton(stringResource(action), done, primary = true)
        NuvioActionButton(stringResource(R.string.action_cancel), onDismiss)
    }
}

/** Connects something private. What was typed is never shown again. [connect] says whether it works. */
@Composable
internal fun SecretDialog(
    setup: TodaySetup, @StringRes about: Int, @StringRes hint: Int, @StringRes wrong: Int, connected: Boolean, connect: suspend (String) -> Boolean, onDisconnect: () -> Unit, onDismiss: () -> Unit
) {
    if (!connected) return AskDialog(setup.title, about, hint, R.string.today_connect, onDismiss, secret = true) { typed ->
        try { if (connect(typed)) null else wrong } catch (_: TodayHttp.Refused) { wrong }
    }
    SetupMenu(setup.title, setup.about, Unit, onDismiss) { first ->
        NuvioMenuRow(stringResource(R.string.today_disconnect), { onDisconnect(); onDismiss() }, Modifier.focusRequester(first), value = stringResource(R.string.today_settings_connected))
        NuvioMenuRow(stringResource(R.string.action_close), onDismiss)
    }
}

/** Sites to switch on. Their own names, the same in every language. */
private val SITES = listOf(
    NewsSite("Hacker News", NewsSite.HACKER_NEWS),
    NewsSite("NOS", "https://feeds.nos.nl/nosnieuwsalgemeen"),
    NewsSite("NU.nl", "https://www.nu.nl/rss/Algemeen"),
    NewsSite("Tweakers", "https://tweakers.net/feeds/nieuws.xml"),
    NewsSite("BBC News", "https://feeds.bbci.co.uk/news/world/rss.xml"),
    NewsSite("The Guardian", "https://www.theguardian.com/world/rss"),
    NewsSite("DW", "https://rss.dw.com/rdf/rss-en-top"),
    NewsSite("Al Jazeera", "https://www.aljazeera.com/xml/rss/all.xml"),
    NewsSite("NPR", "https://feeds.npr.org/1004/rss.xml")
)
private const val MOST_STOPS = 3
private const val MOST_PLACES = 6
