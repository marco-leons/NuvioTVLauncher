package com.nuvio.tv.youtube.twitch

import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TwitchRepositoryTest {
    private val asked = mutableListOf<Request>()
    private var signedIn = true

    private fun repository(answer: (Request) -> TwitchReply): TwitchRepository {
        val http = TwitchHttp { asked += it; answer(it) }
        val saved = """{"accessToken":"a0","refreshToken":"r0","userId":"42","login":"me","expiresAtMs":9000000,"checkedAtMs":0}"""
        val auth = TwitchAuth(http, object : TwitchAccountStorage {
            override fun read(profileId: Int) = saved.takeIf { signedIn }
            override fun write(profileId: Int, value: String?) = Unit
            override fun clear() = Unit
        }) { 1_000L }
        return TwitchRepository(http, auth)
    }

    private fun stream(n: Int) = """{"id":"s$n","user_id":"$n","user_login":"chan$n","user_name":"Chan$n","game_id":"9","game_name":"Chess",
        "type":"live","title":"Game $n","viewer_count":${n * 100},"started_at":"2026-12-25T20:00:00Z","language":"en",
        "thumbnail_url":"https://static-cdn.jtvnw.net/previews-ttv/live_user_chan$n-{width}x{height}.jpg","is_mature":false}"""

    private fun page(vararg data: String, cursor: String = "") = TwitchReply(200, """{"data":[${data.joinToString(",")}],"pagination":{"cursor":"$cursor"}}""")

    @Test
    fun followedChannelsComeFromEveryPage() = runBlocking {
        val live = repository { if (it.url.queryParameter("after") == null) page(stream(1), stream(2), cursor = "next") else page(stream(2), stream(3)) }
            .followedLive(1).getOrThrow()
        assertEquals(listOf("chan1", "chan2", "chan3"), live.map { it.login })
        val first = live.first()
        assertEquals("Chan1" to "Chess", first.displayName to first.category)
        assertEquals("https://static-cdn.jtvnw.net/previews-ttv/live_user_chan1-640x360.jpg", first.thumbnail)
        assertEquals("s1" to "2026-12-25T20:00:00Z", first.id to first.startedAt)
        assertEquals("/helix/streams/followed", asked.first().url.encodedPath)
        assertEquals("42", asked.first().url.queryParameter("user_id"))
        assertEquals("Bearer a0", asked.first().header("Authorization"))
        assertEquals(TwitchAuth.CLIENT_ID, asked.first().header("Client-Id"))
    }

    @Test
    fun nobodyLiveIsNotAFailure() = runBlocking {
        assertEquals(emptyList<TwitchStream>(), repository { TwitchReply(200, """{"data":[],"pagination":{}}""") }.followedLive(1).getOrThrow())
    }

    @Test
    fun aTokenTwitchTurnsDownIsRefreshedAndTriedAgain() = runBlocking {
        val live = repository {
            when {
                it.url.host == "id.twitch.tv" -> TwitchReply(200, """{"access_token":"a1","refresh_token":"r1","expires_in":14400}""")
                it.header("Authorization") == "Bearer a1" -> page(stream(1))
                else -> TwitchReply(401, """{"message":"Invalid OAuth token"}""")
            }
        }.popular(1).getOrThrow()
        assertEquals(listOf("chan1"), live.map { it.login })
        assertEquals(3, asked.size)
    }

    @Test
    fun failuresSayWhy() = runBlocking {
        assertTrue(repository { TwitchReply(503, "") }.followedLive(1).exceptionOrNull() is IOException)
        assertTrue(repository { throw IOException("no network") }.followedLive(1).isFailure)
        assertTrue(repository { TwitchReply(200, "<html>") }.followedLive(1).isFailure)
        signedIn = false
        assertTrue(repository { page() }.followedLive(1).exceptionOrNull() is TwitchSignedOutException)
    }

    @Test
    fun aSearchKeepsItsOrderAndLeavesOutWhoWentOffline() = runBlocking {
        val found = repository {
            if (it.url.encodedPath.endsWith("search/channels")) page("""{"id":"3","broadcaster_login":"chan3","is_live":true}""", """{"id":"1"}""", """{"id":"7"}""")
            else page(stream(1), stream(3))
        }.search(1, "chan & co").getOrThrow()
        assertEquals(listOf("chan3", "chan1"), found.map { it.login })
        assertEquals("chan & co", asked.first().url.queryParameter("query"))
        assertEquals(listOf("3", "1", "7"), asked.last().url.queryParameterValues("user_id"))
    }

    @Test
    fun categoriesHaveAnUprightPicture() = runBlocking {
        val categories = repository { page("""{"id":"9","name":"Chess","box_art_url":"https://static-cdn.jtvnw.net/ttv-boxart/9-{width}x{height}.jpg","igdb_id":""}""") }
            .categories(1).getOrThrow()
        assertEquals(listOf(TwitchCategory("9", "Chess", "https://static-cdn.jtvnw.net/ttv-boxart/9-285x380.jpg")), categories)
    }

    @Test
    fun thePlayersPageNamesTheChannelAndKeepsTheVideosWidth() {
        val page = twitchPage("some_one", "example.com")
        assertTrue("channel:\"some_one\"" in page && "parent:[\"example.com\"]" in page)
        assertTrue("https://www.twitch.tv/embed/some_one/chat?parent=example.com" in page)
        assertTrue("min-width:400px" in page)
    }
}
