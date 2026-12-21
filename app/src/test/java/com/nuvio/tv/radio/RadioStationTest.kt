package com.nuvio.tv.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading Radio Browser's station list, and a station's trip through Music's player and back. */
class RadioStationTest {

    private val sample = """
        [
          {"stationuuid":"a1b2","name":" Radio One ","url":"http://example.com/raw","url_resolved":"https://example.com/live.mp3",
           "favicon":"https://example.com/logo.png","country":"Netherlands","countrycode":"NL","tags":"pop, rock,,news",
           "codec":"MP3","bitrate":128},
          {"stationuuid":"c3d4","name":"Fallback FM","url":"http://example.com/stream","url_resolved":"","favicon":"","tags":""},
          {"stationuuid":"a1b2","name":"Repeat","url_resolved":"https://example.com/other"},
          {"stationuuid":"","name":"No id","url_resolved":"https://example.com/x"},
          {"stationuuid":"e5f6","name":"Not a stream","url_resolved":"rtmp://example.com/x"}
        ]
    """.trimIndent()

    @Test
    fun `reads usable stations and drops broken ones and repeats`() {
        val stations = RadioStation.listFromJson(sample)
        assertEquals(listOf("a1b2", "c3d4"), stations.map { it.id })
        val first = stations[0]
        assertEquals("Radio One", first.name)
        assertEquals("https://example.com/live.mp3", first.streamUrl)
        assertEquals(listOf("pop", "rock", "news"), first.tags)
        assertEquals("Netherlands · pop · rock", first.subtitle)
        assertEquals(128, first.bitrate)
    }

    @Test
    fun `falls back to the plain url and keeps no blank logo`() {
        val second = RadioStation.listFromJson(sample)[1]
        assertEquals("http://example.com/stream", second.streamUrl)
        assertNull(second.logoUrl)
        assertEquals("", second.subtitle)
    }

    @Test
    fun `a stored station reads back the same`() {
        val station = RadioStation.listFromJson(sample)[0]
        assertEquals(station, RadioStation.fromJson(station.toJson()))
    }

    @Test
    fun `garbage gives no stations`() {
        assertTrue(RadioStation.listFromJson("not json").isEmpty())
    }

    @Test
    fun `a station plays as a radio song`() {
        val song = RadioStation.listFromJson(sample)[0].toSong()
        assertTrue(RadioStation.isRadio(song))
        assertEquals("https://example.com/live.mp3", song.localUri)
        assertFalse(RadioStation.isRadio(song.copy(videoId = "dQw4w9WgXcQ")))
        assertFalse(RadioStation.isRadio(null))
    }

    @Test
    fun `stations of one brand sit together, the biggest first`() {
        fun st(name: String, votes: Int) = RadioStation(id = name, name = name, streamUrl = "https://x/$name", votes = votes)
        val ordered = RadioOrder.grouped(
            listOf(st("Sky Radio 80s Hits", 10), st("Radio 538", 300), st("Sky Radio", 500), st("Tiny FM", 1), st("538 Dance", 5))
        ).map { it.name }
        assertEquals(listOf("Sky Radio", "Sky Radio 80s Hits", "Radio 538", "538 Dance", "Tiny FM"), ordered)
        assertEquals("538", RadioOrder.brand("Radio 538"))
        assertEquals("npo", RadioOrder.brand("NPO Radio 2"))
    }
}
