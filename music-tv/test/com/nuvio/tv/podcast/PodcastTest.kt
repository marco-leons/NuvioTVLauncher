package com.nuvio.tv.podcast

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/** Podcasts without a screen: reading feeds and Apple's lists, how far an episode was heard, and what is queued. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = LayoutTestApp::class)
class PodcastTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val show = PodcastShow("7", "The Show", "Someone", "https://a.invalid/art", "https://a.invalid/feed")
    private fun episode(i: Int, dayMs: Long = i * DAY) = PodcastEpisode(PodcastEpisode.idOf("7", "e$i"), "Episode $i", "https://a.invalid/$i.mp3", dayMs, 3_600_000L)

    @Before
    fun prepare() {
        PodcastLibrary.init(context)
        PodcastLibrary.removeProfile(context, 1)
    }

    private fun read(rss: String) = PodcastFeed.read(rss.byteInputStream(), "7")

    @Test
    fun `a feed's episodes, newest first`() {
        val feed = read(
            """<?xml version="1.0"?><rss xmlns:itunes="x"><channel><title>The Show</title><description>About &amp; more</description>
            <image><url>https://a.invalid/i</url><title>Not an episode</title></image>
            <item><title>Old</title><guid>a</guid><pubDate>Mon, 05 Jan 2026 06:00:00 +0000</pubDate><itunes:duration>1:02:03</itunes:duration>
              <enclosure url="https://a.invalid/old.mp3" type="audio/mpeg"/><description>Short</description><content:encoded><![CDATA[<p>The longer text</p>]]></content:encoded></item>
            <item><title>New</title><pubDate>Tue, 06 Jan 2026 06:00:00 +0000</pubDate><itunes:duration>90</itunes:duration>
              <itunes:image href="https://a.invalid/new.jpg"/><enclosure url="https://a.invalid/new.mp3" type="audio/mpeg"/></item>
            <item><title>Only text</title><guid>c</guid></item>
            </channel></rss>"""
        )
        assertEquals("About & more", feed.about)
        assertEquals(listOf("New", "Old"), feed.episodes.map { it.title })
        val (new, old) = feed.episodes
        assertEquals(listOf(90_000L, 3_723_000L), listOf(new.durationMs, old.durationMs))
        assertEquals("podcast:7:a", old.id)
        assertEquals("podcast:7:https://a.invalid/new.mp3", new.id)
        assertEquals("https://a.invalid/new.jpg", new.artUrl)
        assertEquals("The longer text", old.about)
    }

    @Test
    fun `a feed that breaks off keeps the episodes before`() {
        val whole = """<rss><channel><item><title>One</title><enclosure url="https://a.invalid/1.mp3" type="audio/mpeg"/></item><item><title>Two</ti"""
        assertEquals(listOf("One"), read(whole).episodes.map { it.title })
        assertThrows(IOException::class.java) { read("<html><body>Not found</body></html>") }
    }

    @Test
    fun `durations`() {
        assertEquals(2_710_000L, PodcastFeed.length("45:10"))
        assertEquals(0L, PodcastFeed.length("about an hour"))
        assertEquals(0L, PodcastFeed.length(""))
    }

    @Test
    fun `apple's chart and search`() {
        val entry = """{"im:name":{"label":"News Hour"},"im:artist":{"label":"NPO"},"id":{"attributes":{"im:id":"42"}},"im:image":[{"label":"https://a.invalid/55x55bb.png"},{"label":"https://a.invalid/170x170bb.png"}]}"""
        val many = PodcastApi.chart(JSONObject("""{"feed":{"entry":[$entry,$entry]}}"""))
        assertEquals(listOf(PodcastShow("42", "News Hour", "NPO", "https://a.invalid/600x600bb.jpg")), many)
        assertEquals(many, PodcastApi.chart(JSONObject("""{"feed":{"entry":$entry}}""")))
        assertTrue(PodcastApi.chart(JSONObject("""{"feed":{}}""")).isEmpty())
        val found = PodcastApi.shows(JSONObject("""{"results":[{"collectionId":42,"collectionName":"News Hour","artistName":"NPO","feedUrl":"https://a.invalid/f"},{"collectionId":43,"collectionName":"No Feed"}]}"""))
        assertEquals(listOf("https://a.invalid/f"), found.map { it.feedUrl })
    }

    @Test
    fun `an episode carries on where it was left, until it is over`() {
        val song = episode(1).toSong(show)
        PodcastLibrary.heard(song, 5_000L, 3_600_000L)
        assertNull("a few seconds isn't listening", PodcastLibrary.leftAt(song))
        PodcastLibrary.heard(song, 600_000L, 3_600_000L)
        PodcastLibrary.reload()
        assertEquals(600_000L, PodcastLibrary.leftAt(song))
        PodcastLibrary.heard(song, 3_590_000L, 3_600_000L)
        assertNull(PodcastLibrary.leftAt(song))
        assertTrue(PodcastLibrary.heard.value.single().done)
        PodcastLibrary.setDone(show, episode(1), false)
        assertTrue(PodcastLibrary.heard.value.isEmpty())
    }

    @Test
    fun `a song isn't kept as an episode`() {
        PodcastLibrary.heard(com.music.bitchord.data.model.Song("abc", "Song", "Artist", null), 60_000L, 200_000L)
        assertTrue(PodcastLibrary.heard.value.isEmpty())
    }

    @Test
    fun `following a podcast is remembered with its feed`() {
        PodcastLibrary.toggleFollow(show)
        PodcastLibrary.reload()
        assertEquals(show, PodcastLibrary.showOf(episode(1).toSong(show)))
        PodcastLibrary.toggleFollow(show)
        assertFalse(PodcastLibrary.follows(show.id))
    }

    @Test
    fun `the episodes that came out later follow, whichever way the page is sorted`() {
        val all = (1..80).map { episode(it) }
        listOf(all, all.reversed()).forEach { sorted ->
            val (songs, at) = PodcastPlayback.queue(show, all[19], sorted)
            assertEquals("Episode 20", songs[at].title)
            assertEquals("Episode 21", songs[at + 1].title)
            assertEquals("Episode 10", songs.first().title)
            assertEquals("Episode 60", songs.last().title)
        }
        assertEquals(1, PodcastPlayback.queue(show, episode(5), emptyList()).first.size)
    }

    @Test
    fun `new episodes are of the last two weeks, a few for each podcast`() {
        val now = 100 * DAY
        val other = show.copy(id = "8")
        val picked = PodcastNewest.pick(listOf(show to (99 downTo 80).map { episode(it) }, other to listOf(episode(98), episode(50))), now)
        assertEquals(listOf(99, 98, 98, 97).map { "Episode $it" }, picked.map { it.episode.title })
        assertEquals(3, picked.count { it.show.id == "7" })
    }

    private companion object { const val DAY = 24 * 60 * 60_000L }
}
