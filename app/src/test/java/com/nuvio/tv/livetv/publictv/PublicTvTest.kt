package com.nuvio.tv.livetv.publictv

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PublicTvTest {
    private val picture = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\na.ts\n"
    private fun qualities(address: String) = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1000\n\n$address\n"

    @Test
    fun onlyChannelsThatPlayAreLeft() = runBlocking {
        val answers = mapOf(
            "https://a/live/index.m3u8" to qualities("low/one.m3u8"),
            "https://a/live/low/one.m3u8" to picture,
            "https://b/index.m3u8" to picture,
            "https://c/index.m3u8" to picture + "#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://x\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n",
            // Lists its qualities everywhere, and shows them in its own country only.
            "https://d/index.m3u8" to qualities("https://d/low.m3u8"),
            "https://e/index.m3u8" to "<html>Not here</html>"
        )
        var asked = 0
        val check = PublicTvCheck { asked++; answers[it] ?: throw IOException("HTTP 403") }
        val channels = "abcdef".map { PublicChannel("$it", if (it == 'a') "https://a/live/index.m3u8" else "https://$it/index.m3u8") }
        assertEquals(listOf("a", "b"), check.playing(channels).map { it.name })
        val before = asked
        assertEquals(listOf("a", "b"), check.playing(channels).map { it.name })
        assertEquals("kept for a while", before, asked)
    }

    @Test
    fun aKeyAnyoneGetsIsNoProtection() {
        assertTrue(PublicTvCheck.isOpen("#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"k\",KEYFORMAT=\"identity\"\n"))
        assertTrue(PublicTvCheck.isOpen("#EXTM3U\n#EXT-X-KEY:METHOD=NONE\n"))
        assertFalse(PublicTvCheck.isOpen("#EXTM3U\n#EXT-X-SESSION-KEY:METHOD=AES-128,KEYFORMAT=\"urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed\"\n"))
    }

    @Test
    fun everyAddressIsSafeAndThereOnce() {
        val all = PUBLIC_CHANNELS.values.flatten()
        assertTrue(all.all { it.address.startsWith("https://") })
        assertEquals(all.size, all.distinctBy { it.address }.size)
        PUBLIC_CHANNELS.forEach { (tab, channels) -> assertEquals(tab, channels.size, channels.distinctBy { it.name }.size) }
    }

    @Test
    fun tabsStartWithYourOwnCountry() {
        assertEquals("FI", publicTvTabs(public = true, free = false, country = "FI").first())
        assertEquals("NL", publicTvTabs(public = true, free = true, country = "XX").first())
        assertEquals(listOf(FREE_TAB), publicTvTabs(public = false, free = true, country = "NL"))
        assertFalse(FREE_TAB in publicTvTabs(public = true, free = false, country = "NL"))
    }

    @Test
    fun programsFromTheMediathek() {
        val question = JSONObject(MediathekView.question(listOf("ORF"), "wien"))
        assertEquals("ORF", question.getJSONArray("queries").getJSONObject(0).getString("query"))
        assertEquals("""["title","topic"]""", question.getJSONArray("queries").getJSONObject(1).getJSONArray("fields").toString())
        val found = MediathekView.programs(
            """{"err":null,"result":{"results":[
            {"id":"1","channel":"ORF","topic":"ZIB","title":"News","timestamp":1700000000,"duration":600,"url_video":"https://a/sd.mp4","url_video_hd":""},
            {"id":"2","channel":"ORF","topic":"ZIB","title":"News","timestamp":1700000000,"duration":600,"url_video":"https://a/sign.mp4"},
            {"id":"3","channel":"ORF","topic":"Old","title":"Not safe","url_video":"http://a/b.mp4"}]}}"""
        )
        assertEquals(listOf("https://a/sd.mp4"), found.map { it.address })
        assertEquals(1700000000L, found.single().at.epochSecond)
    }

    @Test
    fun programsOnlyForTheirOwnCountryAndCopiesForTheBlindOrDeafAreLeftOut() {
        val answer = """{"result":{"results":[
            {"id":"1","title":"Home","url_video":"https://a/cms-austria/1.mp4"},
            {"id":"2","title":"World","url_video":"https://a/cms-worldwide/2.mp4"},
            {"id":"3","title":"World (Audiodeskription)","url_video":"https://a/int/3.mp4"}]}}"""
        assertEquals(listOf("World"), MediathekView.programs(answer, here = "NL").map { it.title })
        assertEquals(listOf("Home", "World"), MediathekView.programs(answer, here = "AT").map { it.title })
    }
}
