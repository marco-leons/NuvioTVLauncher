package com.nuvio.tv.core.gaming

import android.app.Application
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.gaming.moonlight.GamingPc
import com.nuvio.tv.core.gaming.moonlight.MoonlightBook
import com.nuvio.tv.core.gaming.moonlight.MoonlightIdentity
import com.nuvio.tv.core.gaming.moonlight.MoonlightPcs
import com.nuvio.tv.core.gaming.moonlight.ScreenMode
import com.nuvio.tv.core.gaming.moonlight.StreamDisplay
import com.nuvio.tv.core.gaming.retro.RetroControls
import com.nuvio.tv.core.gaming.retro.RetroLibrary
import com.nuvio.tv.core.gaming.retro.RetroPlayers
import com.nuvio.tv.core.gaming.retro.RetroSaves
import com.nuvio.tv.core.gaming.retro.RetroSystem
import com.nuvio.tv.launcher.PinnedDownload
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Gaming page's parts that need no screen: downloads, the games folder, controllers, and the PC's answers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GamingTest {
    @get:Rule val folder = TemporaryFolder()

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test fun `a part is taken out of a bigger file and checked`() {
        val bytes = ByteArray(50_000) { (it * 31 % 251).toByte() }
        val packed = ByteArrayOutputStream().also { DeflaterOutputStream(it, Deflater(9, true)).use { out -> out.write(bytes) } }.toByteArray()
        val server = MockWebServer().apply { start() }
        fun part(sum: String) = PinnedDownload("part.so", server.url("/a.aar").toString(), bytes.size.toLong(), sum, 7, packed.size.toLong())
        // A host that ignores the range sends everything
        val whole = ByteArray(7) + packed + ByteArray(9)
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/b"))
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(whole)))
        val good = part(sha(bytes))
        assertNull(good.fetch(folder.root) {})
        assertTrue(good.isIn(folder.root))
        assertArrayEquals(bytes, File(folder.root, "part.so").readBytes())
        assertEquals("bytes=7-${7 + packed.size - 1}", server.takeRequest().getHeader("Range"))
        // Something else than what was pinned is not kept
        File(folder.root, "part.so").delete()
        server.enqueue(MockResponse().setResponseCode(206).setBody(Buffer().write(packed)))
        assertNotNull(part(sha(ByteArray(1))).fetch(folder.root) {})
        assertFalse(good.isIn(folder.root))
        server.shutdown()
    }

    @Test fun `the games in a folder`() {
        val snes = folder.newFolder("SNES")
        File(snes, "Super_Game (Europe) [!].sfc").writeText("a")
        File(snes, "readme.txt").writeText("a")
        val disc = folder.newFolder("PlayStation")
        listOf("Quest (Disc 1).cue", "Quest (Disc 1).bin", "Quest (Disc 2).cue").forEach { File(disc, it).writeText("a") }
        File(disc, "Quest.m3u").writeText("Quest (Disc 1).cue\nQuest (Disc 2).cue\n")
        ZipOutputStream(File(folder.root, "Hop.zip").outputStream()).use { it.putNextEntry(ZipEntry("../hop.gb")); it.write(byteArrayOf(1, 2, 3)); it.closeEntry() }
        ZipOutputStream(File(folder.root, "Photos.zip").outputStream()).use { it.putNextEntry(ZipEntry("a.jpg")); it.write(1); it.closeEntry() }
        val games = RetroLibrary.scan(folder.root)
        assertEquals(listOf("Super Game" to RetroSystem.SNES, "Hop" to RetroSystem.GAME_BOY, "Quest" to RetroSystem.PLAYSTATION), games.map { it.name to it.system })
        val cache = File(folder.root, "cache")
        val ready = RetroLibrary.ready(games[1], cache)
        assertEquals(cache, ready.parentFile)
        assertArrayEquals(byteArrayOf(1, 2, 3), ready.readBytes())
        assertEquals(games[0].file, RetroLibrary.ready(games[0], cache))
        val saves = RetroSaves(File(folder.root, "saves"), games[0])
        assertFalse(saves.own.write(ByteArray(0)))
        assertTrue(saves.own.write(byteArrayOf(9)) && saves.own.write(byteArrayOf(8)) && saves.left.write(byteArrayOf(7)))
        assertArrayEquals(byteArrayOf(8), saves.own.read())
        saves.delete()
        assertFalse(saves.own.exists || saves.left.exists)
    }

    @Test fun `controllers and the remote`() {
        assertEquals(KeyEvent.KEYCODE_BUTTON_A, RetroControls.button(KeyEvent.KEYCODE_DPAD_CENTER, fromGamepad = false))
        assertEquals(KeyEvent.KEYCODE_BUTTON_B, RetroControls.button(KeyEvent.KEYCODE_BUTTON_A, fromGamepad = true))
        assertNull(RetroControls.button(KeyEvent.KEYCODE_VOLUME_UP, fromGamepad = false))
        assertEquals(1f to 0f, RetroControls.arrows(0f, 0f, 0.8f, 0.2f, ownStick = false))
        assertEquals(0f to 0f, RetroControls.arrows(0f, 0f, 0.8f, 0.2f, ownStick = true))
        val players = RetroPlayers()
        assertEquals(listOf(0, 0, 1, 0), listOf(players.of(9, true), players.of(1, false), players.of(12, true), players.of(9, true)))
    }

    @Test fun `the TV's picture for a game`() {
        fun mode(id: Int, height: Int, rate: Float) = ScreenMode(id, height * 16 / 9, height, rate)
        val hd = mode(1, 1080, 60f)
        val slow = mode(2, 1080, 50f)
        val film = mode(3, 2160, 23.976f)
        val big = mode(4, 2160, 59.94f)
        val fast = mode(5, 1080, 120f)
        val all = listOf(hd, slow, film, big, fast)
        assertEquals(hd, StreamDisplay.mode(slow, all, 1920, 1080, 60))
        assertEquals(hd, StreamDisplay.mode(hd, all, 1920, 1080, 60))
        assertEquals(big, StreamDisplay.mode(hd, all, 3840, 2160, 60))
        assertEquals(fast, StreamDisplay.mode(hd, all, 1920, 1080, 120))
        assertEquals(slow, StreamDisplay.mode(slow, listOf(slow), 1920, 1080, 60))
    }

    @Test fun `a PC's address`() {
        assertEquals("192.168.1.20" to 47989, MoonlightPcs.address(" http://192.168.1.20/ ")?.let { it.address to it.port })
        assertEquals("pc.local" to 5000, MoonlightPcs.address("pc.local:5000")?.let { it.address to it.port })
        assertEquals("fe80::1", MoonlightPcs.address("fe80::1")?.address)
        listOf("", "my pc", "a/b", "pc:abc", "pc:99999").forEach { assertNull(it, MoonlightPcs.address(it)) }
    }

    @Test fun `a PC with Sunshine is found and remembered`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val server = MockWebServer()
        val answer = """<?xml version="1.0" encoding="utf-8"?><root status_code="200"><hostname>Den</hostname><appversion>7.1.431.-1</appversion><GfeVersion>3.23.0.74</GfeVersion><uniqueid>abc</uniqueid>
            <HttpsPort>47984</HttpsPort><ExternalPort>47989</ExternalPort><mac>00:00:00:00:00:00</mac><LocalIP>192.168.1.20</LocalIP><ServerCodecModeSupport>259</ServerCodecModeSupport><PairStatus>0</PairStatus><currentgame>0</currentgame><state>SUNSHINE_SERVER_FREE</state></root>"""
        repeat(3) { server.enqueue(MockResponse().setBody(answer)) }
        server.start()
        val pc = MoonlightPcs(context, MoonlightIdentity(folder.newFolder())).at("${server.hostName}:${server.port}")
        assertEquals("Den", pc.name)
        assertEquals("abc", pc.id)
        assertNull(pc.mac)
        assertFalse(pc.paired)
        MoonlightBook.save(context, pc)
        MoonlightBook.save(context, pc.copy(name = "Attic"))
        assertEquals(listOf("Attic"), MoonlightBook.pcs(context).value.map { it.name })
        MoonlightBook.remove(context, pc)
        assertEquals(emptyList<GamingPc>(), MoonlightBook.pcs(context).value)
        server.shutdown()
    }

    @Test fun `the TV's own certificate stays the same and can be read back`() {
        val place = folder.newFolder()
        val one = MoonlightIdentity(place)
        val text = one.pemEncodedClientCertificate.decodeToString()
        assertTrue(text.startsWith("-----BEGIN CERTIFICATE-----\n") && text.trimEnd().endsWith("-----END CERTIFICATE-----"))
        assertFalse('\r' in text)
        assertEquals(one.clientCertificate, MoonlightIdentity(place).clientCertificate)
        val pc = GamingPc("a", "a", "h", 1, certificate = one.encodeBase64String(one.clientCertificate.encoded))
        assertEquals(one.clientCertificate, pc.trusted())
    }
}
