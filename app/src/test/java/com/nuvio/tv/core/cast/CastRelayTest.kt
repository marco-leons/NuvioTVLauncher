package com.nuvio.tv.core.cast

import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CastRelayTest {
    @get:Rule val folder = TemporaryFolder()
    private val http = OkHttpClient()
    private val file = ByteArray(5_000) { (it % 251).toByte() }
    private val asked = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String?>>()
    private lateinit var provider: NanoHTTPD
    private var relay: CastRelay? = null

    @Before
    fun start() {
        provider = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                asked += session.uri to session.headers["referer"]
                if (session.headers["referer"] != "https://site.tv") return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "")
                return when (session.uri) {
                    "/live/list.m3u8" -> newFixedLengthResponse(Response.Status.OK, "text/plain", "#EXTM3U\n#EXTINF:4,\nseg1.ts\n")
                    "/live/seg1.ts" -> newFixedLengthResponse(Response.Status.OK, "video/mp2t", "segment")
                    "/subs" -> newFixedLengthResponse(Response.Status.OK, "text/plain", "1\n00:00:01,000 --> 00:00:02,000\nHi\n")
                    "/film.mp4" -> {
                        val from = session.headers["range"]?.removePrefix("bytes=")?.substringBefore('-')?.toInt()
                        if (from == null) newFixedLengthResponse(Response.Status.OK, "application/octet-stream", ByteArrayInputStream(file), file.size.toLong())
                        else newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, "application/octet-stream", ByteArrayInputStream(file, from, file.size - from), (file.size - from).toLong())
                            .apply { addHeader("Content-Range", "bytes $from-${file.size - 1}/${file.size}") }
                    }
                    else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "")
                }
            }
        }.apply { start(5_000, true) }
    }

    @After
    fun stop() { relay?.stop(); provider.stop() }

    private fun cast(path: String, type: String, subtitle: CastSubtitle? = null): CastRelay {
        val media = CastMedia(if (path.startsWith("file:")) path else "http://127.0.0.1:${provider.listeningPort}$path", type, HEADERS, subtitle = subtitle)
        return CastRelay(media, "127.0.0.1", http, folder.root).open().also { relay = it }
    }

    private fun <T> get(url: String, range: String? = null, read: (Response) -> T): T =
        http.newCall(Request.Builder().url(url).apply { if (range != null) header("Range", range) }.build()).execute().use(read)

    @Test
    fun `a film goes through with the provider's headers and ranges`() {
        val relay = cast("/film.mp4", CastTypes.MP4)
        get(relay.address) {
            assertEquals(200, it.code)
            assertEquals(CastTypes.MP4, it.header("Content-Type"))
            assertEquals("*", it.header("Access-Control-Allow-Origin"))
            assertArrayEquals(file, it.body.bytes())
        }
        get(relay.address, "bytes=4000-") {
            assertEquals(206, it.code)
            assertEquals("bytes 4000-4999/5000", it.header("Content-Range"))
            assertArrayEquals(file.copyOfRange(4000, 5000), it.body.bytes())
        }
        assertTrue(asked.all { it.second == "https://site.tv" })
    }

    @Test
    fun `a playlist's parts come through the relay too`() {
        val relay = cast("/live/list.m3u8", CastTypes.HLS)
        val list = get(relay.address) { assertEquals(CastTypes.HLS, it.header("Content-Type")); it.body.string() }
        val part = list.lines().first { it.startsWith("http") }
        assertFalse(part.contains("seg1"))
        assertEquals("segment", get(part) { it.body.string() })
    }

    @Test
    fun `nothing else is fetched`() {
        val relay = cast("/film.mp4", CastTypes.MP4)
        val root = relay.address.substringBefore("/f/")
        assertEquals(404, get("$root/f/0123456789") { it.code })
        assertEquals(404, get(relay.address.replace(root.substringAfterLast('/'), "0".repeat(32))) { it.code })
        assertEquals(0, asked.size)
    }

    @Test
    fun `subtitles come as webvtt`() {
        val relay = cast("/film.mp4", CastTypes.MP4, CastSubtitle("http://127.0.0.1:${provider.listeningPort}/subs", HEADERS))
        get(relay.subtitleAddress!!) {
            assertEquals(CastSubtitles.TYPE, it.header("Content-Type"))
            assertTrue(it.body.string().startsWith("WEBVTT"))
        }
    }

    @Test
    fun `a file on the phone can be read from any point`() {
        val saved = folder.newFile("rec.mp4").apply { writeBytes(file) }
        val relay = cast(saved.toURI().toString().replace("file:/", "file:///"), CastTypes.MP4)
        get(relay.address, "bytes=-100") {
            assertEquals(206, it.code)
            assertArrayEquals(file.copyOfRange(4900, 5000), it.body.bytes())
        }
        assertEquals(416, get(relay.address, "bytes=9000-") { it.code })
    }

    private companion object {
        val HEADERS = mapOf("Referer" to "https://site.tv")
    }
}
