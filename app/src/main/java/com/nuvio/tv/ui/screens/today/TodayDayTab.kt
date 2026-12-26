package com.nuvio.tv.ui.screens.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.today.Headline
import com.nuvio.tv.core.today.HouseList
import com.nuvio.tv.core.today.TodayPart
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.livetv.calendar.CalendarEntry
import com.nuvio.tv.livetv.calendar.CalendarLiveStatus
import com.nuvio.tv.livetv.calendar.MuiCalCard
import com.nuvio.tv.livetv.calendar.muiAirTime
import com.nuvio.tv.livetv.mui.MuiTheme
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioGroupHeading
import com.nuvio.tv.ui.components.NuvioRowCard
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.screens.home.LauncherClockFormat
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.LocalDate
import java.time.LocalDateTime

/** The first tab: a card for each part that opens its tab, then today's episodes and games, trending titles and the news. */
@Composable
internal fun DayTab(
    state: TodayState, today: LocalDate, onTab: (TodayTab) -> Unit, onStory: (Headline) -> Unit, onShow: (CalendarEntry) -> Unit, onTitle: (MetaPreview) -> Unit,
    opened: String?, back: FocusRequester, cardWidth: Dp
) {
    val gap = NuvioTheme.spacing.md
    val cards = CARDS.filter { state.has(it) }
    fun Modifier.returnTo(key: String) = if (key == opened) focusRequester(back) else this
    LazyColumn(
        Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap),
        contentPadding = PaddingValues(top = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.xxxl)
    ) {
        if (cards.isNotEmpty()) item {
            if (rememberIsMobileView()) Column(verticalArrangement = Arrangement.spacedBy(gap)) { cards.forEach { DayCard(it, state, today, { onTab(it) }, Modifier.fillMaxWidth()) } }
            else Row(Modifier.fillMaxWidth().padding(horizontal = NUVIO_TAB_LIFT_ROOM).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gap)) {
                cards.forEach { DayCard(it, state, today, { onTab(it) }, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
        if (state.choices.shows(TodayPart.SHOWS) && state.shows.isNotEmpty()) {
            heading(R.string.today_shows)
            item {
                val is24 = LauncherClockFormat.is24(LocalContext.current)
                val now = remember(state.shows) { System.currentTimeMillis() }
                MuiTheme {
                    LazyRow(contentPadding = ROW, horizontalArrangement = Arrangement.spacedBy(gap)) {
                        items(state.shows, key = { it.key }) { entry ->
                            MuiCalCard(
                                entry, CalendarLiveStatus(), muiAirTime(entry, is24), pillOn = false, now, Modifier.width(cardWidth).returnTo(entry.key), logoWidth = 120.dp, titleSize = 14,
                                onFocused = {}, onOpen = { onShow(entry) }, onLong = { onShow(entry) }
                            )
                        }
                    }
                }
            }
        }
        if (state.choices.shows(TodayPart.TRENDING) && state.trending.isNotEmpty()) {
            heading(R.string.today_trending)
            item {
                LazyRow(contentPadding = ROW, horizontalArrangement = Arrangement.spacedBy(gap)) {
                    items(state.trending, key = { it.id }) { title -> GridContentCard(title, { onTitle(title) }, focusRequester = back.takeIf { title.id == opened }, showReleaseInfo = true) }
                }
            }
        }
        val news = state.news.value.orEmpty()
        if (state.choices.shows(TodayPart.NEWS) && news.isNotEmpty()) {
            heading(R.string.today_headlines)
            items(news.take(HEADLINES)) { HeadlineRow(it, { onStory(it) }, Modifier.padding(horizontal = NUVIO_TAB_LIFT_ROOM)) }
        }
    }
}

private fun LazyListScope.heading(title: Int) =
    item { NuvioSectionHeading(stringResource(title), Modifier.padding(horizontal = NUVIO_TAB_LIFT_ROOM).padding(top = NuvioTheme.spacing.sm), small = true) }

@Composable
private fun DayCard(tab: TodayTab, state: TodayState, today: LocalDate, onClick: () -> Unit, modifier: Modifier) = NuvioRowCard(onClick, modifier) {
    Column(Modifier.padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
        NuvioGroupHeading(stringResource(tab.title))
        when (tab) {
            TodayTab.WEATHER -> WeatherCard(state)
            TodayTab.AGENDA -> AgendaCard(state, today)
            TodayTab.LISTS -> ListsCard(state)
            else -> TravelCard(state)
        }
    }
}

@Composable
private fun WeatherCard(state: TodayState) {
    val forecast = state.forecast.value ?: return Missing(state.forecast)
    WeatherNow(forecast, sky = false)
    Line(stringResource(skyName(forecast.code)))
    forecast.days.firstOrNull()?.let { day ->
        SmallLine(stringResource(R.string.today_high_low, day.high, day.low) + " · " + stringResource(R.string.today_rain_chance, day.rain))
    }
    state.air.value?.let { air ->
        SmallLine(stringResource(R.string.today_air) + ": " + stringResource(airName(air.level)))
        PollenLine(air)
    }
}

@Composable
private fun AgendaCard(state: TodayState, today: LocalDate) {
    val events = (state.agenda.value ?: return Missing(state.agenda)).filter { it.isOn(today) }
    if (events.isEmpty()) return SmallLine(stringResource(R.string.today_agenda_none), lines = 2)
    val now = LocalDateTime.now()
    // What is over makes way for what comes next.
    val next = events.filter { it.allDay || it.end > now }.ifEmpty { events }
    next.take(CARD_LINES).forEach { Line(eventStart(it, today) + "  " + eventTitle(it)) }
    if (next.size > CARD_LINES) SmallLine(pluralStringResource(R.plurals.today_more, next.size - CARD_LINES, next.size - CARD_LINES))
}

@Composable
private fun ListsCard(state: TodayState) {
    val lists = state.lists.value ?: return if (state.listsOn != null && state.lists.failed) SmallLine(stringResource(R.string.today_list_unreachable, state.listsOn), lines = 2) else Missing(state.lists)
    val open = HouseList.entries.associateWith { list -> lists[list].filterNot { it.done } }
    val shopping = open.getValue(HouseList.SHOPPING)
    val chores = open.getValue(HouseList.CHORES)
    val tasks = state.tasks.value.orEmpty()
    if (shopping.isNotEmpty()) {
        Line(pluralStringResource(R.plurals.today_shopping_count, shopping.size, shopping.size), style = MaterialTheme.typography.titleMedium)
        SmallLine(shopping.joinToString { it.text })
    }
    if (chores.isNotEmpty()) {
        Line(stringResource(R.string.today_chores) + ": " + pluralStringResource(R.plurals.today_list_count, chores.size, chores.size), style = MaterialTheme.typography.titleMedium)
        SmallLine(chores.joinToString { it.text })
    }
    if (tasks.isNotEmpty()) Line(stringResource(R.string.today_todoist) + ": " + pluralStringResource(R.plurals.today_list_count, tasks.size, tasks.size), style = MaterialTheme.typography.titleMedium)
    if (shopping.isEmpty() && chores.isEmpty() && tasks.isEmpty()) SmallLine(stringResource(R.string.today_list_empty))
}

@Composable
private fun TravelCard(state: TodayState) {
    val travel = state.travel
    val stop = travel.stops.firstOrNull()
    if (stop == null && travel.places.isEmpty()) return SmallLine(stringResource(R.string.today_travel_empty_sub), lines = 3)
    if (stop != null) {
        Line(stop.name, style = MaterialTheme.typography.titleMedium)
        val looked = state.departures[stop.id] ?: Looked()
        val departures = looked.value
        if (departures == null) Missing(looked) else if (departures.isEmpty()) SmallLine(stringResource(R.string.today_departures_none))
        else departures.take(if (travel.places.isEmpty()) CARD_LINES else 2).forEach { DepartureRow(it.copy(platform = null)) }
    }
    travel.places.take(if (stop == null) CARD_LINES else 1).forEach { DriveRow(it, travel.drive(it), distance = false) }
}

/** Still looking, or it didn't come. */
@Composable
private fun Missing(looked: Looked<*>) = SmallLine(stringResource(if (looked.failed) R.string.today_failed else R.string.today_checking))

private val CARDS = listOf(TodayTab.WEATHER, TodayTab.AGENDA, TodayTab.LISTS, TodayTab.TRAVEL)
private val ROW = PaddingValues(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = 8.dp)
private const val CARD_LINES = 3
private const val HEADLINES = 6
