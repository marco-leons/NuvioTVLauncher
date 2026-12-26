package com.nuvio.tv.core.phonelink

import androidx.test.core.app.ApplicationProvider
import java.io.DataOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A TV and a phone on real sockets on this machine. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class PhoneLinkTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val tvIdentity = PhoneLinkIdentity.create()
    private val phoneIdentity = PhoneLinkIdentity.create()
    private val phones = PairedDevices(context.getSharedPreferences("tv", 0))
    private val fromPhone = mutableListOf<String>()
    private val fromTv = CompletableDeferred<String>()
    private var appShows = true
    private val server = PhoneLinkServer(
        tvIdentity, phones, "Living Room",
        welcome = { buildJsonObject { put("profile", "Ann") } },
        showApp = { appShows },
        onMessage = { type, body, from ->
            synchronized(fromPhone) { fromPhone += "$type ${body.text("n")} ${from.name}" }
            when (type) {
                "test.fail" -> throw PhoneLinkException("no_such_row")
                "test.crash" -> error("boom")
                "test.big" -> buildJsonObject { put("text", "x".repeat(PhoneLinkConnection.MESSAGE_LIMIT)) }
                else -> buildJsonObject { put("echo", body.text("n")) }
            }
        }
    )
    private val port = server.start(0)
    private val phone = dialer(phoneIdentity)

    private fun dialer(identity: PhoneLinkIdentity) = TvLinkDialer(identity, "Pixel") { type, _, from -> fromTv.complete("$type ${from.name}"); null }

    @After fun stop() = server.stop()

    private suspend fun pair(): PairedDevice = phone.startPairing("127.0.0.1", port).enter(server.prompt.value!!.code)

    private suspend fun codeOf(block: suspend () -> Unit): String {
        try { block() } catch (e: PhoneLinkException) { return e.code }
        fail("Nothing was thrown"); return ""
    }

    private fun wrong(code: String) = if (code == "000000") "000001" else "000000"

    @Test fun `pairs with the code, connects, and messages go both ways`() = runBlocking<Unit> {
        val pairing = phone.startPairing("127.0.0.1", port)
        assertEquals("Pixel", server.prompt.value!!.phoneName)
        assertEquals("Living Room", pairing.tv.name)
        val tv = pairing.enter(server.prompt.value!!.code)
        assertEquals(tvIdentity.id, tv.id)
        assertNull(server.prompt.value)
        assertNotNull(phones[phoneIdentity.id])

        val opened = phone.open(tv)
        assertEquals("Ann", opened.welcome.text("profile"))
        assertEquals("7", opened.connection.request("test.echo", buildJsonObject { put("n", "7") }).text("echo"))
        assertEquals(setOf(phoneIdentity.id), server.connected.value)
        assertTrue(server.send("test.news", JsonObject(emptyMap())))
        assertEquals("test.news Living Room", withTimeout(5_000) { fromTv.await() })
        opened.connection.close()
    }

    @Test fun `messages of one feature are handled in the order they were sent`() = runBlocking<Unit> {
        val link = phone.open(pair()).connection
        repeat(100) { assertTrue(link.send("test.key", buildJsonObject { put("n", "$it") })) }
        link.request("test.last")
        assertEquals((0 until 100).map { "test.key $it Pixel" }, synchronized(fromPhone) { fromPhone.take(100) })
    }

    @Test fun `errors come back as errors and leave the connection up`() = runBlocking<Unit> {
        val link = phone.open(pair()).connection
        assertEquals("no_such_row", codeOf { link.request("test.fail") })
        assertEquals(PhoneLinkException.FAILED, codeOf { link.request("test.crash") })
        assertEquals(PhoneLinkException.FAILED, codeOf { link.request("test.big") })
        val large = buildJsonObject { put("n", "y".repeat(300_000)) }
        assertEquals(300_000, link.request("test.echo", large).text("echo")!!.length)
    }

    @Test fun `a wrong code pairs nothing, and the TV shows another one`() = runBlocking<Unit> {
        val pairing = phone.startPairing("127.0.0.1", port)
        val first = server.prompt.value!!.code
        assertEquals(PhoneLinkException.WRONG_CODE, codeOf { pairing.enter(wrong(first)) })
        assertNull(phones[phoneIdentity.id])
        val second = server.prompt.value!!.code
        assertNotEquals(first, second)
        pairing.enter(second)
        assertNotNull(phones[phoneIdentity.id])
    }

    @Test fun `trying codes stops being answered`() = runBlocking<Unit> {
        val pairing = phone.startPairing("127.0.0.1", port)
        val answers = (1..12).map { codeOf { pairing.enter(wrong(server.prompt.value!!.code)) } }
        assertEquals(PhoneLinkException.WRONG_CODE, answers.first())
        assertEquals(PhoneLinkException.TOO_MANY_TRIES, answers.last())
        assertNull(phones[phoneIdentity.id])
    }

    @Test fun `a phone that isn't paired gets nothing`() = runBlocking<Unit> {
        val tv = PairedDevice(tvIdentity.id, "Living Room", "127.0.0.1", port)
        assertEquals(PhoneLinkException.NOT_PAIRED, codeOf { phone.open(tv) })
        assertEquals("Living Room", phone.lookUp("127.0.0.1", port).name)
        assertTrue(fromPhone.isEmpty())
        // Another phone being paired doesn't let this one in
        pair()
        assertEquals(PhoneLinkException.NOT_PAIRED, codeOf { dialer(PhoneLinkIdentity.create()).open(tv) })
    }

    @Test fun `another device at the TV's address is not taken for the TV`() = runBlocking<Unit> {
        val tv = pair().copy(id = PhoneLinkIdentity.create().id)
        assertEquals(PhoneLinkException.UNREACHABLE, codeOf { phone.open(tv) })
    }

    @Test fun `a device in between that passes the messages on can't pair`() {
        // It shows the phone its own certificate and the TV its own as well, and passes the rounds along unchanged.
        val between = PhoneLinkIdentity.create()
        val atPhone = PhoneLinkPairing(isTv = false, "123456", tvId = between.id, phoneId = phoneIdentity.id)
        val atTv = PhoneLinkPairing(isTv = true, "123456", tvId = tvIdentity.id, phoneId = between.id)
        val a1 = atPhone.round1(); val b1 = atTv.round1()
        atPhone.takeRound1(b1); atTv.takeRound1(a1)
        val a2 = atPhone.round2(); val b2 = atTv.round2()
        atPhone.takeRound2(b2); atTv.takeRound2(a2)
        assertEquals(PhoneLinkException.WRONG_CODE, runBlocking { codeOf { atTv.takeProof(atPhone.proof()) } })
    }

    @Test fun `no code is shown when Nuvio can't come to the screen`() = runBlocking<Unit> {
        appShows = false
        assertEquals(PhoneLinkException.NOT_ON_SCREEN, codeOf { phone.startPairing("127.0.0.1", port) })
        assertNull(server.prompt.value)
    }

    @Test fun `Back on the TV ends pairing`() = runBlocking<Unit> {
        val pairing = phone.startPairing("127.0.0.1", port)
        server.refusePairing()
        withTimeout(5_000) { pairing.closed.join() }
        assertFalse(pairing.isOpen)
    }

    @Test fun `a phone taken off the list is cut off and has to pair again`() = runBlocking<Unit> {
        val tv = pair()
        val link = phone.open(tv).connection
        phones.remove(phoneIdentity.id)
        server.disconnect(phoneIdentity.id)
        withTimeout(5_000) { link.closed.join() }
        assertEquals(PhoneLinkException.NOT_PAIRED, codeOf { phone.open(tv) })
    }

    @Test fun `a message over the limit ends the connection`() = runBlocking<Unit> {
        val socket = phoneIdentity.sockets { true }.open("127.0.0.1", port, 5_000)
        DataOutputStream(socket.outputStream).run { writeInt(PhoneLinkConnection.UNPAIRED_LIMIT + 1); flush() }
        val ended = async(kotlinx.coroutines.Dispatchers.IO) { runCatching { socket.inputStream.read() }.getOrDefault(-1) }
        assertEquals(-1, withTimeout(5_000) { ended.await() })
    }

    @Test fun `the identity is kept`() {
        val folder = context.cacheDir.resolve("identity").apply { mkdirs() }
        assertEquals(PhoneLinkIdentity.load(folder).id, PhoneLinkIdentity.load(folder).id)
    }
}
