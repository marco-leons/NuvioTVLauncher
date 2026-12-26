package com.nuvio.tv.ui.screens.today

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.TvLink
import com.nuvio.tv.core.phonelink.TvLinkState
import com.nuvio.tv.core.ratinglimit.RatedTitle
import com.nuvio.tv.core.ratinglimit.withinAgeLimit
import com.nuvio.tv.core.today.AgendaEvent
import com.nuvio.tv.core.today.Air
import com.nuvio.tv.core.today.CalendarFile
import com.nuvio.tv.core.today.Comment
import com.nuvio.tv.core.today.Departure
import com.nuvio.tv.core.today.Forecast
import com.nuvio.tv.core.today.Headline
import com.nuvio.tv.core.today.HouseLists
import com.nuvio.tv.core.today.ListChange
import com.nuvio.tv.core.today.News
import com.nuvio.tv.core.today.RadarFrame
import com.nuvio.tv.core.today.RainRadar
import com.nuvio.tv.core.today.SharedLists
import com.nuvio.tv.core.today.Spot
import com.nuvio.tv.core.today.TodayChoices
import com.nuvio.tv.core.today.TodayHttp
import com.nuvio.tv.core.today.TodayKeys
import com.nuvio.tv.core.today.TodayPart
import com.nuvio.tv.core.today.TodaySettings
import com.nuvio.tv.core.today.TodayWeather
import com.nuvio.tv.core.today.TodoistTask
import com.nuvio.tv.core.today.TodoistTasks
import com.nuvio.tv.core.today.Travel
import com.nuvio.tv.core.today.TravelChoices
import com.nuvio.tv.core.today.houseLists
import com.nuvio.tv.core.today.toBody
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.livetv.calendar.CalendarEntry
import com.nuvio.tv.livetv.calendar.CalendarKind
import com.nuvio.tv.livetv.calendar.CalendarRepository
import com.nuvio.tv.livetv.calendar.refresh
import com.nuvio.tv.livetv.calendar.start
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.screens.home.HomeWeather
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** What was looked up for a part of the page. [value] null: still looking, unless it [failed]. A failed look keeps the value from before. */
data class Looked<T>(val value: T? = null, val failed: Boolean = false)

data class TodayState(
    /** False until the settings are read. */
    val ready: Boolean = false,
    val choices: TodayChoices = TodayChoices(),
    val travel: TravelChoices = TravelChoices(),
    val hasCalendar: Boolean = false,
    val hasTodoist: Boolean = false,
    val forecast: Looked<Forecast> = Looked(),
    val air: Looked<Air> = Looked(),
    val radar: Looked<List<RadarFrame>> = Looked(),
    val agenda: Looked<List<AgendaEvent>> = Looked(),
    val tasks: Looked<List<TodoistTask>> = Looked(),
    val lists: Looked<HouseLists> = Looked(),
    /** On a phone: the TV whose lists these are. */
    val listsOn: String? = null,
    /** By the stop's id. */
    val departures: Map<String?, Looked<List<Departure>>> = emptyMap(),
    /** Today's episodes, films and games. */
    val shows: List<CalendarEntry> = emptyList(),
    val trending: List<MetaPreview> = emptyList(),
    val news: Looked<List<Headline>> = Looked(),
    val refreshing: Boolean = false
)

/** Everything on the Today page. It looks things up only while the page is open, and only for the parts that are on it. */
@HiltViewModel
class TodayViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: TodaySettings,
    private val weather: TodayWeather,
    private val rain: RainRadar,
    private val http: TodayHttp,
    private val todoist: TodoistTasks,
    private val ownLists: SharedLists,
    private val link: TvLink,
    private val timetables: Travel,
    private val sites: News,
    private val calendar: CalendarRepository,
    private val tmdb: TmdbApi,
    private val tmdbSettings: TmdbSettingsDataStore
) : ViewModel() {
    private val now = MutableStateFlow(TodayState())
    val state: StateFlow<TodayState> = now.asStateFlow()

    private var keys = TodayKeys()
    private var looking: Job? = null
    /** When each part was last looked up, and with which settings. */
    private val looked = mutableMapOf<String, Pair<Any?, Long>>()

    /** Runs while the page is on screen. */
    suspend fun whileOpen() = coroutineScope {
        launch {
            combine(settings.choices, settings.travel, settings.keys, ::Triple).collect { (choices, travel, saved) ->
                val before = keys
                keys = saved
                now.update {
                    it.copy(
                        ready = true, choices = choices, travel = travel, hasCalendar = saved.calendar != null, hasTodoist = saved.todoist != null,
                        agenda = if (saved.calendar == before.calendar) it.agenda else Looked(), tasks = if (saved.todoist == before.todoist) it.tasks else Looked()
                    )
                }
                look()
            }
        }
        launch { calendar.state.collect { found -> showsOf(found.entries) } }
        launch { followLists() }
        launch {
            while (true) { delay(FRESH_MS); look() }
        }
    }

    /** Looks up what is older than a quarter of an hour, or everything again. */
    fun look(again: Boolean = false) {
        if (again) looked.clear()
        val before = looking
        looking = viewModelScope.launch {
            before?.join()
            now.update { it.copy(refreshing = again) }
            coroutineScope {
                val on = now.value.choices
                if (on.shows(TodayPart.WEATHER)) {
                    val place = HomeWeather.city(context) to HomeWeather.units(context)
                    part("forecast", place, { it.forecast }, { copy(forecast = it) }) { weather.forecast() }
                    part("air", place, { it.air }, { copy(air = it) }) { weather.air() }
                }
                val saved = keys
                if (on.shows(TodayPart.AGENDA) && saved.calendar != null) part("agenda", saved.calendar, { it.agenda }, { copy(agenda = it) }) {
                    val file = http.text(saved.calendar, secret = true)
                    val today = LocalDate.now()
                    withContext(Dispatchers.Default) { CalendarFile.read(file, today, today.plusDays(AGENDA_DAYS - 1), ZoneId.systemDefault()) }
                }
                if (on.shows(TodayPart.LISTS) && saved.todoist != null) part("tasks", saved.todoist, { it.tasks }, { copy(tasks = it) }) { todoist.today(saved.todoist) }
                if (on.shows(TodayPart.TRENDING)) part("trending", null, { Looked(it.trending) }, { copy(trending = it.value.orEmpty()) }) { trending() }
                if (on.shows(TodayPart.NEWS)) part("news", on.sites, { it.news }, { copy(news = it) }) { headlines(on) }
                if (on.shows(TodayPart.SHOWS)) {
                    calendar.start()
                    if (System.currentTimeMillis() - calendar.state.value.updatedAt > SHOWS_FRESH_MS) calendar.refresh(force = false)
                }
            }
            now.update { it.copy(refreshing = false) }
        }
    }

    /** Looks one part up with [find], unless that was just done with the same settings ([with]). */
    private fun <T> CoroutineScope.part(
        name: String, with: Any?, of: (TodayState) -> Looked<T>, put: TodayState.(Looked<T>) -> TodayState, find: suspend () -> T?
    ) {
        val last = looked[name]
        if (last != null && last.first == with && System.currentTimeMillis() - last.second < FRESH_MS) return
        launch {
            val found = try { Looked(find()).let { it.copy(failed = it.value == null) } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            if (found != null) looked[name] = with to System.currentTimeMillis()
            // Another calendar or other sites: nothing of the old ones stays.
            now.update { it.put(found ?: Looked(of(it).value.takeIf { last == null || last.first == with }, failed = true)) }
        }
    }

    // ---- Shows and games

    private suspend fun showsOf(entries: List<CalendarEntry>) {
        val today = LocalDate.now()
        val allowed = entries.filter { it.day == today }.withinAgeLimit(context) { if (it.kind == CalendarKind.GAME) null else RatedTitle(it.contentId, it.type) }
        now.update { it.copy(shows = allowed) }
    }

    private suspend fun trending(): List<MetaPreview> {
        if (BuildConfig.TMDB_API_KEY.isBlank()) return emptyList()
        val answer = tmdb.getTrendingWeek(BuildConfig.TMDB_API_KEY, tmdbSettings.settings.first().language).body() ?: throw IOException("No answer")
        return answer.results.orEmpty().filter { it.mediaType == "movie" || it.mediaType == "tv" }.mapNotNull { title ->
            MetaPreview(
                id = "tmdb:${title.id}", type = if (title.mediaType == "tv") ContentType.SERIES else ContentType.MOVIE,
                name = title.title ?: title.name ?: return@mapNotNull null, poster = "https://image.tmdb.org/t/p/w342${title.posterPath ?: return@mapNotNull null}",
                posterShape = PosterShape.POSTER, background = title.backdropPath?.let { "https://image.tmdb.org/t/p/w1280$it" }, logo = null, description = title.overview,
                releaseInfo = (title.releaseDate ?: title.firstAirDate)?.take(4), imdbRating = null, genres = emptyList()
            )
        }.withinAgeLimit(context)
    }

    // ---- News

    /** Newest first. Throws only when no site answered. */
    private suspend fun headlines(choices: TodayChoices): List<Headline> = coroutineScope {
        val answers = choices.sites.map { site ->
            async { try { sites.headlines(site) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }
        }.awaitAll()
        if (answers.isNotEmpty() && answers.all { it == null }) throw IOException("No site answered")
        answers.filterNotNull().flatten().sortedByDescending { it.at }
    }

    suspend fun comments(of: Headline.Comments): Result<List<Comment>> = attempt { sites.comments(of) }

    // ---- Rain radar

    /** The rain, again whenever RainViewer has a new picture. Only while the map is on screen. */
    suspend fun followRadar() {
        while (true) {
            val frames = attempt { rain.frames() }.getOrNull()
            now.update { it.copy(radar = Looked(frames ?: it.radar.value, failed = frames == null)) }
            delay(RADAR_MS)
        }
    }

    /** Where the map's middle is. */
    suspend fun place(): Pair<Double, Double>? = attempt { HomeWeather.place(context) }.getOrNull()?.let { it.lat to it.lon }

    suspend fun mapPicture(url: String): ImageBitmap? = attempt {
        val bytes = http.bytes(url)
        withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
    }.getOrNull()

    // ---- Lists

    /** The lists on this TV. On a phone that is a TV's remote: the ones on that TV. */
    private suspend fun followLists() {
        if (!MobileMode.isPhoneDevice(context)) return ownLists.lists.collect { lists -> now.update { it.copy(lists = Looked(lists)) } }
        link.selectedId.collectLatest { tv ->
            now.update { it.copy(lists = Looked(), listsOn = null) }
            if (tv == null) ownLists.lists.collect { lists -> now.update { it.copy(lists = Looked(lists)) } }
            else link.hold("today").use {
                coroutineScope {
                    launch { link.messages(SharedLists.PREFIX).collect { if (it.type == SharedLists.STATE) show(it.body) } }
                    link.state.collectLatest { connection ->
                        when (connection) {
                            is TvLinkState.Connected -> {
                                now.update { it.copy(listsOn = connection.tv.name) }
                                if (SharedLists.PREFIX in connection.features) ask(SharedLists.GET) else now.update { it.copy(lists = Looked(failed = true)) }
                            }
                            is TvLinkState.Reconnecting -> now.update { it.copy(listsOn = connection.tv.name, lists = Looked(failed = true)) }
                            is TvLinkState.NotPaired -> now.update { it.copy(listsOn = connection.tv.name, lists = Looked(failed = true)) }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    private fun show(body: JsonObject) {
        runCatching { houseLists(body) }.onSuccess { lists -> now.update { it.copy(lists = Looked(lists)) } }
    }

    private suspend fun ask(type: String, body: JsonObject = JsonObject(emptyMap())) = try {
        show(link.request(type, body))
    } catch (_: PhoneLinkException) {
        now.update { it.copy(lists = Looked(failed = true)) }
    }

    fun change(change: ListChange) {
        if (now.value.listsOn == null) ownLists.change(change)
        else viewModelScope.launch { ask(SharedLists.CHANGE, change.toBody()) }
    }

    /** Ticks [task] off in Todoist. It comes back when Todoist didn't take it. */
    fun finish(task: TodoistTask) {
        val key = keys.todoist ?: return
        now.update { it.copy(tasks = Looked(it.tasks.value.orEmpty() - task)) }
        viewModelScope.launch {
            if (attempt { todoist.done(key, task) }.isFailure) now.update { it.copy(tasks = Looked((it.tasks.value.orEmpty() + task).distinct(), failed = true)) }
        }
    }

    // ---- Travel

    /** The next departures from the first [stops] stops, every minute. Only while they are on screen: volunteers run the timetables. */
    suspend fun followDepartures(stops: Int) {
        settings.travel.collectLatest { travel ->
            while (true) {
                travel.stops.take(stops).forEach { stop ->
                    val found = attempt { timetables.departures(stop, DEPARTURES) }.getOrNull()
                    now.update { it.copy(departures = it.departures + (stop.id to Looked(found ?: it.departures[stop.id]?.value, failed = found == null))) }
                }
                delay(MINUTE_MS)
            }
        }
    }

    /** How far the places are that have no answer yet, one a second as the route planner asks. */
    suspend fun lookUpDrives() {
        settings.travel.collectLatest { travel ->
            val home = travel.home ?: return@collectLatest
            travel.places.filter { travel.drive(it) == null }.forEach { place: Spot ->
                val drive = attempt { timetables.drive(home, place, System.currentTimeMillis()) }.getOrNull()
                delay(ROUTE_GAP_MS)
                // Saving it starts this again, for the next place.
                if (drive != null) settings.updateTravel { it.copy(drives = it.drives + (travel.driveKey(place) to drive)) }
            }
        }
    }

    private suspend fun <T> attempt(work: suspend () -> T): Result<T> = try { Result.success(work()) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    private companion object {
        const val FRESH_MS = 15 * 60_000L
        const val SHOWS_FRESH_MS = 30 * 60_000L
        const val MINUTE_MS = 60_000L
        const val RADAR_MS = 10 * MINUTE_MS
        const val ROUTE_GAP_MS = 1_100L
        const val AGENDA_DAYS = 14L
        const val DEPARTURES = 8
    }
}
