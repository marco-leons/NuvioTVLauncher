package com.nuvio.tv.youtube.sites

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class VideoSitesTest {
    @Test
    fun aDailymotionVideoThatMayNotPlayElsewhereIsLeftOut() {
        val found = Dailymotion.videos(
            """{"page":1,"has_more":true,"list":[
            {"id":"x1","title":"One","owner.screenname":"Someone","thumbnail_360_url":"https://s1.dmcdn.net/a.jpg","duration":245,"views_total":1200,"onair":false,"allow_embed":true},
            {"id":"x2","title":"Two","allow_embed":false}]}"""
        )
        assertEquals(listOf(DailymotionVideo("x1", "One", "Someone", "https://s1.dmcdn.net/a.jpg", 245, 1200, false)), found)
        assertEquals("4:05", clockLength(found.single().seconds))
    }

    @Test
    fun archiveItemsWithListsAndNumbers() = assertEquals(
        listOf(ArchiveItem("night", "Night", "George", "1968"), ArchiveItem("bare", "bare", "", "")),
        InternetArchive.items("""{"response":{"docs":[{"identifier":"night","title":["Night","Other"],"creator":"George","year":1968},{"identifier":"bare"}]}}""")
    )

    @Test
    fun oneVideoWithItsSmallerCopiesIsOneFile() {
        val files = InternetArchive.files(
            JSONObject(
                """{"metadata":{"identifier":"night"},"files":[
                {"name":"Night Film.mpeg","source":"original","format":"MPEG2","length":"5042.31","size":"900"},
                {"name":"Night Film_512kb.mp4","source":"derivative","original":"Night Film.mpeg","length":"1:24:02","size":"100"},
                {"name":"Night Film.mp4","source":"derivative","original":"Night Film.mpeg","length":"5042","size":"300"},
                {"name":"Night Film.thumbs/a.jpg","source":"derivative","original":"Night Film.mpeg"},
                {"name":"extra/Trailer.ogv","source":"original","title":"The Trailer","length":"60"},
                {"name":"secret.mp4","source":"original","private":"true"}]}"""
            )
        )
        assertEquals(listOf(ArchiveFile("Night Film.mp4", "Night Film", 5042), ArchiveFile("extra/Trailer.ogv", "The Trailer", 60)), files)
        assertEquals("https://archive.org/download/night/extra/The%20Trailer%23.ogv", InternetArchive.address("night", "extra/The Trailer#.ogv"))
    }

    @Test
    fun aLentOutItemHasNothingToPlay() =
        assertTrue(InternetArchive.files(JSONObject("""{"metadata":{"access-restricted-item":"true"},"files":[{"name":"a.mp4"}]}""")).isEmpty())

    @Test
    fun aKickChannelFromItsNameOrAddress() {
        assertEquals("xqc", KickChannels.nameIn(" https://kick.com/xqc?ref=1 "))
        assertEquals("some_one-2", KickChannels.nameIn("@some_one-2"))
        assertNull(KickChannels.nameIn("what is this!"))
        assertNull(KickChannels.nameIn(""))
    }

    @Test
    fun aLinkInThePlayerDoesNotReplaceIt() {
        val player = Dailymotion.player("x1")
        assertTrue(SitePlayer.isPlayerPage(player, "https://geo.dailymotion.com/player.html?video=x2"))
        assertFalse(SitePlayer.isPlayerPage(player, "https://www.dailymotion.com/video/x1"))
        assertFalse(SitePlayer.isPlayerPage(player, "http://geo.dailymotion.com/player.html"))
    }

    @Test
    fun lengths() = assertEquals(listOf(null, "0:09", "59:59", "1:02:03"), listOf(0, 9, 3599, 3723).map(::clockLength))
}
