package com.nuvio.tv.core.today

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

/** What the Today page's sources answer, as their documentation describes it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TodaySourcesTest {
    @Test
    fun `the forecast starts at this hour`() {
        val hours = (0..47).joinToString(",") { "\"2026-12-${26 + it / 24}T${"%02d".format(it % 24)}:00\"" }
        fun many(value: Any) = List(48) { value }.joinToString(",")
        val found = TodayWeather.forecast(
            JSONObject(
                """{"current_units":{"wind_speed_10m":"mp/h"},"current":{"time":"2026-12-26T20:45","temperature_2m":4.6,"apparent_temperature":-0.6,"relative_humidity_2m":81,"is_day":0,"weather_code":61,"wind_speed_10m":19.5},
                "hourly":{"time":[$hours],"temperature_2m":[${many(3.2)}],"weather_code":[${many(3)}],"precipitation_probability":[${many("null")}],"is_day":[${many(1)}]},
                "daily":{"time":["2026-12-26","2026-12-27"],"weather_code":[61,0],"temperature_2m_max":[6.1,null],"temperature_2m_min":[1.2,0],"precipitation_probability_max":[80,5],"sunrise":["2026-12-26T08:48",""],"sunset":["2026-12-26T16:33",""]}}"""
            )
        )
        assertEquals(5, found.degrees)
        assertEquals(-1, found.feels)
        assertEquals("mph", found.windUnit)
        assertEquals("2026-12-26T20:00", found.hours.first().at.toString())
        assertEquals(24, found.hours.size)
        assertEquals(0, found.hours.first().rain)
        val day = found.days.single() // The other one has no temperature yet
        assertEquals("2026-12-26T16:33", day.sunset.toString())
    }

    @Test
    fun `the air by the scale of the country, with the pollen there is`() {
        val answer = JSONObject("""{"current":{"european_aqi":42.0,"us_aqi":42,"pm2_5":8.4,"uv_index":0.4,"alder_pollen":0,"birch_pollen":12.4,"grass_pollen":30,"mugwort_pollen":null}}""")
        val air = TodayWeather.air(answer, american = false)!!
        assertEquals(AirLevel.MODERATE, air.level)
        assertEquals(listOf(Pollen.GRASS to 30, Pollen.BIRCH to 12), air.pollen)
        assertEquals(AirLevel.GOOD, TodayWeather.air(answer, american = true)!!.level)
        assertNull(TodayWeather.air(JSONObject("""{"current":{"european_aqi":null}}"""), american = false))
    }

    @Test
    fun `the radar's pictures and the tiles under the TV's place`() {
        val past = (0..12).joinToString(",") { """{"time":${1000 + it},"path":"/v2/radar/$it"}""" }
        val frames = RainRadar.frames(JSONObject("""{"host":"https://tilecache.rainviewer.com","radar":{"past":[$past]}}"""))
        assertEquals(listOf(0, 2, 4, 6, 8, 10, 12).map { "https://tilecache.rainviewer.com/v2/radar/$it" }, frames.map { it.base })
        assertEquals(1_012_000L, frames.last().at)
        val tiles = RainRadar.tiles(52.09, 5.12, 6, 1f, 1f) // Utrecht is in 32/21
        assertTrue(tiles.any { it.x == 32 && it.y == 21 })
        assertEquals("https://tilecache.rainviewer.com/v2/radar/12/512/6/32/21/2/1_1.png", frames.last().tile(tiles.first { it.x == 32 && it.y == 21 }))
        val middle = tiles.first { it.x == 32 && it.y == 21 }
        assertEquals(0.5f, middle.left + (5.12f + 180) / 360 * 64 % 1, 0.01f)
        // Over the edge of the map, on the other side of the world.
        assertTrue(RainRadar.tiles(-17.7, 179.9, 6, 1f, 1f).map { it.x }.containsAll(listOf(0, 63)))
    }

    @Test
    fun `Todoist's tasks, the latest first`() {
        val tasks = TodoistTasks.tasks(
            JSONObject("""{"results":[{"id":"6X","content":"Call the dentist","due":{"date":"2026-12-26T09:00:00Z"}},{"id":"7Y","content":"Pay rent","due":{"date":"2026-12-20"}},{"id":"8Z","content":"Someday","due":null}],"next_cursor":null}""")
        )
        assertEquals(listOf("Pay rent", "Call the dentist", "Someday"), tasks.map { it.title })
        assertEquals(LocalDate.parse("2026-12-26"), tasks[1].due)
    }

    @Test
    fun `stops and addresses`() {
        val spots = Travel.spots(
            JSONArray(
                """[{"type":"STOP","name":"Utrecht Centraal","id":"nl_1","lat":52.08,"lon":5.11,"areas":[{"name":"Utrecht","default":true,"adminLevel":8}]},
                {"type":"STOP","name":"Utrecht Centraal","id":"nl_2","lat":52.08,"lon":5.11,"areas":[{"name":"Utrecht","default":true}]},
                {"type":"ADDRESS","name":"Main Street","houseNumber":"12","id":"x","lat":1.0,"lon":2.0,"areas":[]}]"""
            )
        )
        assertEquals(listOf("Utrecht Centraal", "Main Street 12"), spots.map { it.name })
        assertEquals("nl_1", spots[0].id)
        assertEquals("Utrecht", spots[0].area)
        assertNull(spots[1].id)
    }

    @Test
    fun `departures by when they really leave`() {
        val found = Travel.departures(
            JSONObject(
                """{"stopTimes":[
                {"place":{"scheduledDeparture":"2026-12-26T20:05:00Z","departure":"2026-12-26T20:09:00Z","track":"5b","scheduledTrack":"5"},"mode":"REGIONAL_RAIL","realTime":true,"headsign":"Zwolle","displayName":"Sprinter"},
                {"place":{"scheduledDeparture":"2026-12-26T20:06:00Z","departure":"2026-12-26T20:06:00Z"},"mode":"BUS","realTime":false,"headsign":"Zeist","routeShortName":"12","cancelled":true},
                {"place":{"arrival":"2026-12-26T20:06:00Z"},"mode":"BUS","headsign":"Ends here"}]}"""
            )
        )
        assertEquals(listOf("Zeist", "Zwolle"), found.map { it.to })
        assertTrue(found[0].cancelled)
        assertEquals("12", found[0].line)
        assertEquals(4, found[1].late)
        assertEquals("5b", found[1].platform)
        assertEquals(Vehicle.TRAIN, found[1].vehicle)
        assertEquals(Instant.parse("2026-12-26T20:09:00Z"), found[1].at)
    }

    @Test
    fun `the drive`() {
        assertEquals(Drive(25, 21, 7L), Travel.drive(JSONObject("""{"code":"Ok","routes":[{"duration":1490.2,"distance":20660.1}]}"""), 7L))
        assertNull(Travel.drive(JSONObject("""{"code":"NoRoute"}"""), 7L))
    }

    @Test
    fun `an RSS feed with a picture and a video`() {
        val (name, news) = News.read(
            """<?xml version="1.0"?><rss xmlns:media="http://search.yahoo.com/mrss/"><channel><title>The News</title><image><title>Logo</title></image>
            <item><title><![CDATA[One &amp; two]]></title><link>http://site.com/1</link><pubDate>Sat, 26 Dec 2026 20:00:00 +0100</pubDate>
            <description><![CDATA[<p>How it <b>starts</b></p>]]></description>
            <media:content url="https://site.com/s.jpg" width="140"/><media:content url="https://site.com/m.jpg" width="600"/><media:content url="https://site.com/l.jpg" width="2000"/>
            <enclosure url="https://site.com/v.mp4" type="video/mp4" length="1"/></item>
            <item><title></title><link>https://site.com/2</link></item>
            <item><title>Three</title><guid isPermaLink="true">https://site.com/3</guid><description>&lt;img src="/p.jpg"&gt;Text</description></item></channel></rss>""".trimIndent().toByteArray(), "https://site.com/rss"
        )
        assertEquals("The News", name)
        assertEquals(listOf("One & two", "Three"), news.map { it.title })
        assertEquals("https://site.com/1", news[0].link)
        assertEquals("How it starts", news[0].text)
        assertEquals("https://site.com/m.jpg", news[0].picture)
        assertEquals("https://site.com/v.mp4", news[0].video)
        assertEquals(Instant.parse("2026-12-26T19:00:00Z"), news[0].at)
        assertEquals("https://site.com/3", news[1].link)
        assertEquals("https://site.com/p.jpg", news[1].picture)
    }

    @Test
    fun `an Atom feed, as Reddit has them`() {
        val (_, news) = News.read(
            """<feed xmlns="http://www.w3.org/2005/Atom"><title>r/androidtv</title><entry><author><name>/u/me</name></author><title>A post</title>
            <link href="https://www.reddit.com/r/androidtv/1"/><updated>2026-12-26T10:00:00+00:00</updated><content type="html">&lt;p&gt;Hello&lt;/p&gt;</content></entry></feed>""".toByteArray(), "https://www.reddit.com/r/androidtv/.rss"
        )
        assertEquals("https://www.reddit.com/r/androidtv/1", news.single().link)
        assertEquals("Hello", news.single().text)
        assertThrows(Exception::class.java) { News.read("<html><body>No</body></html>".toByteArray(), "https://a.b") }
    }

    @Test
    fun `what someone types for a site`() {
        assertEquals("https://www.reddit.com/r/androidtv/.rss", News.address(" r/androidtv "))
        assertEquals("https://www.reddit.com/r/androidtv/.rss", News.address("https://www.reddit.com/r/androidtv/"))
        assertEquals("https://nos.nl", News.address("nos.nl"))
        assertEquals("https://nos.nl/feeds", News.address("http://nos.nl/feeds"))
        assertNull(News.address("hello"))
        assertEquals(
            "https://nos.nl/feed?a=1&b=2",
            News.feedIn("""<head><link rel="stylesheet" href="/x.css"><link href='/feed?a=1&amp;b=2' rel="alternate" type="application/rss+xml"></head>""", "https://nos.nl/news/")
        )
    }

    @Test
    fun `Hacker News and its comments`() {
        val stories = News.hackerNews(
            JSONObject("""{"hits":[{"objectID":"1","title":"A story","url":"https://a.b/c","points":120,"num_comments":45,"created_at":"2026-12-26T10:00:00Z","story_text":null},{"objectID":"2","title":"Ask HN","url":null,"story_text":"Why&#x27;s that?","created_at":"2026-12-26T10:00:00Z"}]}"""), "Hacker News"
        )
        assertEquals(Headline.Comments("1", 45, 120), stories[0].comments)
        assertEquals("https://news.ycombinator.com/item?id=2", stories[1].link)
        assertEquals("Why's that?", stories[1].text)
        val comments = News.comments(
            JSONObject("""{"children":[{"author":"ann","text":"<p>First</p>","children":[{"author":"bob","text":"Yes","children":[]},{"author":"cy","text":"No"}]},{"author":null,"text":null,"children":[]}]}""")
        )
        assertEquals(listOf(Comment("ann", "First", false), Comment("bob", "Yes", true)), comments)
    }

    @Test
    fun `changes to the lists`() {
        fun HouseLists.add(text: String) = after(ListChange("SHOPPING", add = text))
        val two = HouseLists().add("Milk").add("  Rye   bread ").after(ListChange("CHORES", add = "Vacuum"))
        assertEquals(listOf("Milk", "Rye bread"), two.shopping.map { it.text })
        assertEquals(3, (two.shopping + two.chores).map { it.id }.distinct().size)
        val ticked = two.after(ListChange("SHOPPING", tick = two.shopping[0].id, done = true))
        assertEquals(listOf(true, false), ticked.shopping.map { it.done })
        assertEquals(listOf("Rye bread" to false, "milk" to false), ticked.add("milk").shopping.map { it.text to it.done })
        assertEquals(listOf("Rye bread"), ticked.after(ListChange("SHOPPING", clear = true)).shopping.map { it.text })
        assertEquals(two, two.after(ListChange("SOMETHING", add = "x")).add("  "))
        assertEquals(two, houseLists(two.toBody()))
    }
}
