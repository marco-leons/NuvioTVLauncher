package com.nuvio.tv.ui.screens.today

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.today.AgendaEvent
import com.nuvio.tv.core.today.Air
import com.nuvio.tv.core.today.AirLevel
import com.nuvio.tv.core.today.Comment
import com.nuvio.tv.core.today.Departure
import com.nuvio.tv.core.today.Drive
import com.nuvio.tv.core.today.Forecast
import com.nuvio.tv.core.today.Headline
import com.nuvio.tv.core.today.HouseList
import com.nuvio.tv.core.today.HouseLists
import com.nuvio.tv.core.today.ListItem
import com.nuvio.tv.core.today.NewsSite
import com.nuvio.tv.core.today.Pollen
import com.nuvio.tv.core.today.RadarFrame
import com.nuvio.tv.core.today.Spot
import com.nuvio.tv.core.today.TodayChoices
import com.nuvio.tv.core.today.TodayPart
import com.nuvio.tv.core.today.TodoistTask
import com.nuvio.tv.core.today.TravelChoices
import com.nuvio.tv.core.today.Vehicle
import com.nuvio.tv.core.today.WeatherDay
import com.nuvio.tv.core.today.WeatherHour
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.livetv.calendar.CalendarEntry
import com.nuvio.tv.livetv.calendar.CalendarKind
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.time.Instant
import java.time.LocalDate

/** The Today page's tabs and pop-ups, on a TV and a phone: nothing cut off, and the buttons do what they say. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayPageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.now()
    private val station = Spot("Utrecht Centraal", 52.08, 5.11, "nl_1", "Utrecht")
    private val stop = Spot("A Stop With a Very Long Name on the Corner of the Street", 52.08, 5.12, "nl_2")
    private val work = Spot("Work", 52.3, 4.9)
    private val travel = TravelChoices(Spot("Main Street 12", 52.0, 5.0), listOf(work, Spot("The House of Grandma and Grandpa", 53.0, 6.0)), listOf(station, stop))
        .let { it.copy(drives = mapOf(it.driveKey(work) to Drive(32, 41, 0), it.driveKey(it.places[1]) to Drive(95, 140, 0))) }
    private fun departures(platform: String?) = List(8) {
        Departure(if (it % 2 == 0) "Sprinter" else "12", if (it % 3 == 0) "Rotterdam Centraal via Gouda Goverwelle" else "Zeist", Vehicle.entries[it % 5], Instant.now().plusSeconds(300L * it), it % 3, true, platform, it == 3)
    }
    private val story = Headline(
        "A headline that is long enough to need two lines on a television and then some more on a phone", "https://nos.nl/artikel/1", "NOS", Instant.now().minusSeconds(4000),
        "How the story starts. ".repeat(30), "file:///none.jpg", "https://nos.nl/v.mp4"
    )
    private val hacker = Headline("Show HN: Something", "https://a.b", "Hacker News", Instant.now().minusSeconds(90_000), comments = Headline.Comments("1", 45, 120))
    private val full = TodayState(
        ready = true, choices = TodayChoices(sites = listOf(NewsSite("NOS", "a"), NewsSite("Hacker News", NewsSite.HACKER_NEWS))), travel = travel, hasCalendar = true, hasTodoist = true,
        forecast = Looked(
            Forecast(
                -4, -11, 95, true, 81, 119, "km/h", List(24) { WeatherHour(today.atTime(it, 0), -10 + it, it * 4, it * 4, it in 8..17) },
                List(7) { WeatherDay(today.plusDays(it.toLong()), it * 12, 12 + it, -12 + it, it * 15, today.atTime(8, 48), today.atTime(16, 33)) }
            )
        ),
        air = Looked(Air(142, AirLevel.EXTREMELY_POOR, 118, 11, Pollen.entries.map { it to 120 })), radar = Looked(List(3) { RadarFrame(1_800_000_000_000 + it * 1_200_000, "https://r/$it") }),
        agenda = Looked(
            List(6) { AgendaEvent(if (it == 0) "A meeting with a very long name that goes on and on past the end of the card" else "Event $it", today.plusDays(it / 4L).atTime(22, 0), today.plusDays(it / 4L).atTime(23, 30), it == 1, "Main Street 12, Utrecht".takeIf { _ -> it == 0 }) }
        ),
        tasks = Looked(listOf(TodoistTask("1", "Pay the rent", today.minusDays(3)), TodoistTask("2", "Call the dentist", today))),
        lists = Looked(HouseLists(List(12) { ListItem(it.toLong(), if (it == 2) "Something with so many words that it needs a second line on a phone, or even a third" else "Thing $it", it % 4 == 1) }, listOf(ListItem(99, "Vacuum")))),
        departures = mapOf("nl_1" to Looked(departures("5b")), "nl_2" to Looked(departures(null))),
        shows = List(6) {
            CalendarEntry("e$it", if (it == 1) CalendarKind.GAME else CalendarKind.EPISODE, "tt$it", "series", "A Show $it", null, null, season = 1, episode = it, day = today, eventId = "g".takeIf { _ -> it == 1 })
        },
        trending = List(8) { MetaPreview("tmdb:$it", ContentType.MOVIE, name = "Title $it", poster = null, posterShape = PosterShape.POSTER, background = null, logo = null, description = null, releaseInfo = "2026", imdbRating = null, genres = emptyList()) },
        news = Looked(listOf(story, hacker) + List(8) { story.copy(title = "Story $it", picture = null, video = null) })
    )
    private var state by mutableStateOf(full)
    private var tab by mutableStateOf(TodayTab.TODAY)
    private val done = mutableListOf<String>()

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun draw(tv: Boolean = true, content: @Composable () -> Unit) {
        if (tv) asTelevision()
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { content() } }
        settle()
    }

    private fun show(on: TodayTab, tv: Boolean = true) {
        tab = on
        draw(tv) {
            TodayContent(
                state, tab, { tab = it }, 210.dp,
                TodayActions(
                    { done += "again" }, { done += "settings" }, { done += "set up $it" }, { done += "list ${it.add ?: it.tick ?: "clear"} ${it.done}" }, { done += "finish ${it.id}" },
                    { done += "show ${it.key}" }, { done += "title ${it.id}" }, { Result.success(List(12) { i -> Comment("ann", "A comment. ".repeat(i * 9 + 1), i % 2 == 1) }) }
                ),
                today = today
            ) { modifier -> RadarMap(state.radar.value.orEmpty(), 52.0 to 5.0, { url -> ImageBitmap(8, 8).takeIf { "openstreetmap" in url } }, moving = true, modifier) }
        }
    }

    private fun press(text: String, part: Boolean = false) {
        compose.onAllNodes(hasText(text, substring = part) and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `the first tab opens what is on it`() {
        show(TodayTab.TODAY)
        compose.picture("today-day")
        compose.onNode(isFocused() and hasText("Today")).assertIsDisplayed()
        press("A Show 1", part = true)
        compose.onNode(hasContentDescription("Title 0") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(listOf("show e1", "title tmdb:0"), done)
        press("Vacuum", part = true)
        assertEquals(TodayTab.LISTS, tab)
        tab = TodayTab.TODAY
        settle()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `before anything is set up or loaded`() {
        state = TodayState(ready = true, lists = Looked(HouseLists()), forecast = Looked(failed = true))
        show(TodayTab.TODAY)
        compose.picture("today-empty")
        assertTrue(!shows("Agenda"))
        compose.assertNothingCutOff { settle() }
        tab = TodayTab.TRAVEL
        settle()
        press("Add a Station or Stop")
        tab = TodayTab.NEWS
        settle()
        press("Pick Sites")
        tab = TodayTab.WEATHER
        settle()
        press("Retry")
        assertEquals(listOf("set up STOPS", "set up NEWS", "again"), done)
        state = state.copy(choices = TodayChoices(hidden = TodayPart.entries.map { it.name }.toSet()))
        settle()
        assertTrue(!shows("Weather") && !shows("Travel"))
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `the weather`() {
        show(TodayTab.WEATHER)
        compose.picture("today-weather")
        compose.onNodeWithText("© OpenStreetMap", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Copernicus", substring = true).assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `the agenda`() {
        show(TodayTab.AGENDA)
        compose.picture("today-agenda")
        compose.assertNothingCutOff { settle() }
        press("A meeting", part = true)
        compose.picture("today-event")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `the lists`() {
        show(TodayTab.LISTS)
        compose.picture("today-lists")
        press("Thing 0")
        press("Remove Ticked Off")
        compose.assertNothingCutOff { settle() }
        press("Todoist")
        compose.picture("today-todoist")
        press("Pay the rent", part = true)
        assertEquals(listOf("list 0 true", "list clear false", "finish 1"), done)
        compose.assertNothingCutOff { settle() }
    }

    /** A pop-up with a text box, without its window: Compose's test clock never rests on a text box in a pop-up, not even a bare one. */
    private fun form(content: @Composable () -> Unit) = draw {
        Column(Modifier.width(480.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }

    @Test
    fun `adding to a list`() {
        form { AddForm(HouseList.SHOPPING, { done += it }, { done += "closed" }) }
        type("Milk", "Add")
        type("Bread", "Add")
        compose.picture("today-add")
        press("Done")
        assertEquals(listOf("Milk", "Bread", "closed"), done)
        compose.onNode(hasSetTextAction()).performTextInput("Eggs")
        settle()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `travel`() {
        show(TodayTab.TRAVEL)
        compose.picture("today-travel")
        compose.onNodeWithText("Transitous", substring = true).assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `the news, a story and its comments`() {
        show(TodayTab.NEWS)
        compose.picture("today-news")
        press("A headline", part = true)
        compose.picture("today-story")
        compose.onNode(isFocused() and hasText("Play Video")).assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
        press("Close")
        compose.assertNothingCutOff { settle() }
        press("Hacker News")
        tab = TodayTab.TODAY
        settle()
        tab = TodayTab.NEWS
        settle()
        press("Show HN", part = true)
        press("Comments (45)")
        compose.picture("today-comments")
        compose.assertNothingCutOff { settle() }
    }

    private val own = NewsSite("My Own Site With a Name That Never Seems to End", "https://own")

    private fun type(text: String, button: String) {
        compose.onNode(hasSetTextAction()).performTextInput(text)
        settle()
        press(button)
    }

    @Test
    fun `picking what is on the page`() {
        draw { PartsDialog(TodayChoices(setOf("NEWS")), { done += "$it" }, {}) }
        press("Weather", part = true)
        assertEquals(listOf("WEATHER"), done)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `picking stops`() {
        draw { StopsDialog(listOf(station, stop), { listOf(station.copy(id = "x")) }, { done += "stops ${it.size}" }, {}) }
        compose.picture("today-stops")
        press("A Stop", part = true)
        assertEquals(listOf("stops 1"), done)
        compose.assertNothingCutOff { settle() }
    }


    @Test
    fun `asking for a line of text`() {
        form { AskForm(R.string.today_calendar_hint, R.string.today_connect, {}, true) { typed -> done += typed; R.string.today_calendar_wrong } }
        type(" webcal://a.b/c.ics ", "Connect")
        compose.picture("today-ask")
        assertEquals(listOf("webcal://a.b/c.ics"), done)
        assertTrue(shows("There is no calendar at that link"))
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `picking from what is found`() {
        draw { FoundDialog(R.string.today_travel_add_stop, listOf(station, stop), {}, { done += it.name }) }
        compose.picture("today-found")
        press("Utrecht Centraal", part = true)
        assertEquals(listOf("Utrecht Centraal"), done)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `picking home and places`() {
        draw { PlacesDialog(travel, { emptyList() }, { done += "places ${it(travel).places.size}" }, {}) }
        compose.picture("today-places")
        press("Work", part = true)
        assertEquals(listOf("places 1"), done)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `picking sites`() {
        draw { SitesDialog(listOf(own), { null }, { done += "sites ${it.size}" }, {}) }
        compose.picture("today-sites")
        press("NOS", part = true)
        assertEquals(listOf("sites 2"), done)
    }

    @Test
    fun `every site to pick fits`() {
        draw { SitesDialog(listOf(own), { null }, {}, {}) }
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `disconnecting`() {
        draw { SecretDialog(TodaySetup.TODOIST, R.string.today_todoist_about, R.string.today_todoist_hint, R.string.today_todoist_wrong, true, { true }, { done += "off" }, {}) }
        compose.assertNothingCutOff { settle() }
        press("Disconnect", part = true)
        assertEquals(listOf("off"), done)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun `by finger on a small phone`() {
        show(TodayTab.TODAY, tv = false)
        TodayTab.entries.forEach {
            tab = it
            settle()
            compose.picture("today-phone-${it.name.lowercase()}")
            compose.assertTapsFit()
        }
        press("A headline", part = true)
        compose.picture("today-phone-story")
        compose.assertTapsFit()
        press("Close")
        // The remote of a TV that is off.
        state = state.copy(lists = Looked(failed = true), listsOn = "Living Room")
        tab = TodayTab.LISTS
        settle()
        assertTrue(shows("Can't reach Living Room"))
        compose.assertTapsFit()
    }
}
