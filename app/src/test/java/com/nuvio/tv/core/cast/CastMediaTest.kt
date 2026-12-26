package com.nuvio.tv.core.cast

import com.nuvio.tv.R
import com.nuvio.tv.core.party.PartyMedia
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CastMediaTest {
    private fun bytes(vararg parts: Any) = parts.fold(ByteArray(0)) { all, part -> all + if (part is String) part.toByteArray(Charsets.ISO_8859_1) else byteArrayOf((part as Int).toByte()) }

    @Test
    fun `the name of a file says what it is`() {
        assertEquals(CastTypes.HLS, CastTypes.of("https://a.tv/live/one.m3u8?token=x.mp4"))
        assertEquals("video/x-matroska", CastTypes.of("https://a.tv/play/123", "Film.2024.mkv"))
        assertNull(CastTypes.of("http://a.tv/user/pass/1234"))
        assertThrows(CastFailure::class.java) { CastTypes.of("https://a.tv/play/123", "Old.avi") }
    }

    @Test
    fun `the first bytes say what it is when the name does not`() {
        assertEquals(CastTypes.HLS, CastTypes.of(bytes("#EXTM3U\n#EXT-X-VERSION:3"), "text/plain"))
        assertEquals(CastTypes.DASH, CastTypes.of(bytes("<?xml version=\"1.0\"?><MPD type=\"static\">"), null))
        assertEquals(CastTypes.TS, CastTypes.of(ByteArray(400).also { it[0] = 0x47; it[188] = 0x47 }, "application/octet-stream"))
        assertEquals(CastTypes.MP4, CastTypes.of(bytes(0, 0, 0, 24, "ftypisom"), null))
        assertEquals("video/x-matroska", CastTypes.of(bytes(0x1A, 0x45, 0xDF, 0xA3, "....matroska"), null))
        assertEquals("video/webm", CastTypes.of(bytes(0x1A, 0x45, 0xDF, 0xA3, "....webm"), null))
        assertEquals("audio/mpeg", CastTypes.of(bytes("....."), "audio/mpeg; charset=x"))
        assertNull(CastTypes.of(bytes("<html>"), "text/html"))
    }

    @Test
    fun `what only plays inside the app is refused before anything is fetched`() {
        fun refusal(url: String, own: Boolean = false) = assertThrows(CastFailure::class.java) { runBlocking { CastProbe.media(url, emptyMap(), "x.avi".takeIf { own }, ownServer = own) } }.messageRes
        assertEquals(R.string.cast_error_phone_only, refusal("http://127.0.0.1:8090/stream/film.mkv"))
        assertEquals(R.string.cast_error_phone_only, refusal("rtmp://a.tv/live"))
        assertEquals(R.string.cast_error_format, refusal("http://127.0.0.1:8090/x", own = true))
    }

    @Test
    fun `a live transport stream is cut into HLS, a recorded one is not`() = runBlocking {
        assertTrue(CastProbe.media("http://a.tv/1.ts", emptyMap(), live = true).rawTs)
        assertFalse(CastProbe.media("http://a.tv/1.ts", emptyMap()).rawTs)
    }

    @Test
    fun `srt becomes webvtt, with its delay and without its placing codes`() {
        val srt = "\uFEFF1\r\n00:00:01,500 --> 00:00:03,000\r\n{\\an8}Hi there\r\n\r\n2\r\n01:00:00,000 --> 01:00:01,250\r\nBye\r\n"
        assertEquals(
            "WEBVTT\n\n1\n00:00:02.000 --> 00:00:03.500\nHi there\n\n2\n01:00:00.500 --> 01:00:01.750\nBye\n",
            CastSubtitles.toWebVtt(srt.toByteArray(), 500)
        )
        assertEquals("WEBVTT\n\n00:00:01.000 --> 00:00:02.000 line:0\nHé", CastSubtitles.toWebVtt("WEBVTT\n\n00:01.000 --> 00:02.000 line:0\nHé".toByteArray(charset("windows-1252"))))
        assertFalse(CastSubtitles.canShow("https://a.tv/x.ass?y=1"))
        assertTrue(CastSubtitles.canShow("https://a.tv/download/123"))
    }

    @Test
    fun `a target reaches the other device whole`() {
        val targets = listOf(
            PlayTarget.Video(PartyMedia(type = "series", metaId = "tt1", metaType = "series", season = 1, episode = 2), positionMs = 5),
            PlayTarget.Live("key", "One", "http://a.tv/1", mapOf("Referer" to "x")),
            PlayTarget.SportsEvent("e1"),
            PlayTarget.NuTube("abc", "Title", positionMs = 9),
            PlayTarget.Music(listOf(PlayTarget.Track("s1", "Song")), 0, 7),
        )
        targets.forEach { assertEquals(it, Json.decodeFromString<PlayTarget>(Json.encodeToString<PlayTarget>(it))) }
        assertEquals(42L, (targets[3].at(42) as PlayTarget.NuTube).positionMs)
        assertEquals(targets[1], targets[1].at(42))
    }

    @Test
    fun `a place is handed over once, and only to its own video`() {
        HandedOverPlace.leave("a", 10)
        assertNull(HandedOverPlace.take("b"))
        assertNull(HandedOverPlace.take("a"))
        HandedOverPlace.leave("a", 10)
        assertEquals(10L, HandedOverPlace.take("a"))
        assertNull(HandedOverPlace.take("a"))
    }
}
