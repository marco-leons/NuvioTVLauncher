package com.nuvio.tv.core.web

import com.nuvio.tv.ui.screens.web.desktopAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WebSitesTest {
    @Test fun `what is typed is an address or a search`() {
        listOf(
            "nos.nl" to "https://nos.nl", " www.reddit.com/r/androidtv?a=b " to "https://www.reddit.com/r/androidtv?a=b", "HTTP://example.com" to "HTTP://example.com",
            "192.168.1.5:8080/x" to "http://192.168.1.5:8080/x", "example.com:8443" to "https://example.com:8443", "bücher.de" to "https://bücher.de",
            "the expanse" to "https://duckduckgo.com/?q=the%20expanse", "weather" to "https://duckduckgo.com/?q=weather",
            // Never a way into this device or another app.
            "file:///data/data" to "https://duckduckgo.com/?q=file%3A%2F%2F%2Fdata%2Fdata", "javascript:alert(1)" to "https://duckduckgo.com/?q=javascript%3Aalert(1)",
            "intent://x.com#Intent;end" to "https://duckduckgo.com/?q=intent%3A%2F%2Fx.com%23Intent%3Bend"
        ).forEach { (typed, address) -> assertEquals(address, webAddress(typed)) }
        assertEquals("reddit.com", hostOf("https://www.Reddit.com/r/all"))
        assertEquals("", hostOf(null))
    }

    @Test fun `shortcuts are added, taken off and put back`() {
        val telegram = BUILT_IN_SITES.keys.first { it.name == "Telegram" }
        val own = WebSite("NOS", "https://nos.nl/")
        val start = WebChoices()
        assertEquals(13, start.sites.size)
        assertEquals(own, start.with(own).with(own).sites.last())
        assertEquals(14, start.with(own).with(own).sites.size)
        assertFalse(start.with(own).without(own).has(own.address))
        val without = start.without(telegram)
        assertFalse(without.has(telegram.address))
        assertEquals(start, without.with(WebSite("Any name", telegram.address)))
    }

    @Test fun `a website belongs to its locked app`() {
        val locked = setOf("com.google.android.youtube.tv", "com.zhiliaoapp.musically", "com.netflix.ninja", "com.twitter.android", "org.jitsi.meet", "com.wbd.stream", "a_folder")
        listOf(
            "m.youtube.com" to "com.google.android.youtube.tv", "youtu.be" to "com.google.android.youtube.tv", "youtube.co.uk" to "com.google.android.youtube.tv",
            "tiktok.com" to "com.zhiliaoapp.musically", "netflix.com" to "com.netflix.ninja", "x.com" to "com.twitter.android", "meet.jit.si" to "org.jitsi.meet", "play.hbomax.com" to "com.wbd.stream"
        ).forEach { (host, app) -> assertEquals(host, app, lockedAppOf(host, locked)) }
        listOf("google.com", "music.apple.com", "reddit.com", "localhost", "", "192.168.1.5").forEach { assertNull(it, lockedAppOf(it, locked)) }
        assertNull(lockedAppOf("youtube.com", emptySet()))
    }

    @Test fun `a TV asks for the site for computers`() {
        val tv = "Mozilla/5.0 (Linux; Android 14; Google TV Streamer Build/UTT; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/143.0.7499.34 Mobile Safari/537.36"
        val desktop = desktopAgent(tv)
        assertTrue(desktop, "Chrome/143.0.0.0" in desktop && "Android" !in desktop && "Mobile" !in desktop)
        assertEquals("odd", desktopAgent("odd"))
    }
}
