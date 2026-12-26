package com.nuvio.tv.core.tvremote

import android.view.KeyEvent
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkIdentity
import com.nuvio.tv.core.phonelink.peerCertificate
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

/** Google's remote service, played by a socket on this machine that answers as a TV does. */
class AndroidTvRemoteTest {
    private val tv = PhoneLinkIdentity.create()
    private val phone = PhoneLinkIdentity.create()
    private val heard = LinkedBlockingQueue<ProtoMessage>()
    private val servers = mutableListOf<SSLServerSocket>()

    @After fun stop() = servers.forEach { it.close() }

    /** Serves one connection; what the phone says also goes to [heard]. */
    private fun serve(answer: (SSLSocket, ProtoMessage?) -> Unit): Int {
        val server = tv.sockets { true }.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        server.needClientAuth = true
        servers += server
        thread(isDaemon = true) {
            runCatching {
                val socket = server.accept() as SSLSocket
                socket.startHandshake()
                answer(socket, null)
                while (true) ProtoMessage.read(socket.inputStream).let { heard += it; answer(socket, it) }
            }
        }
        return server.localPort
    }

    private fun SSLSocket.say(content: ProtoWriter.() -> Unit) = outputStream.run { write(ProtoWriter().apply(content).framed()); flush() }
    private fun next() = checkNotNull(heard.poll(5, TimeUnit.SECONDS)) { "The phone said nothing" }

    private suspend fun codeOf(block: suspend () -> Unit): String {
        try { block() } catch (e: PhoneLinkException) { return e.code }
        fail("Nothing was thrown"); return ""
    }

    @Test fun `messages are written as protocol buffers`() {
        val bytes = ProtoWriter().number(1, 150).text(2, "testing").message(10) { number(1, 3) }.framed()
        // The two examples of the protocol buffers documentation, then a field with a field in it
        assertArrayEquals(byteArrayOf(16, 0x08, 0x96.toByte(), 0x01, 0x12, 0x07, 0x74, 0x65, 0x73, 0x74, 0x69, 0x6e, 0x67, 0x52, 0x02, 0x08, 0x03), bytes)
        val read = ProtoMessage.read(bytes.inputStream())
        assertEquals(150, read.number(1))
        assertEquals("testing", read.text(2))
        assertEquals(3, read.message(10)!!.number(1))
    }

    /** What the TV works out: the hash over both keys and the code's last four characters; its first byte is the code's first two. */
    private fun hash(phoneKey: RSAPublicKey, tvKey: RSAPublicKey, last: String): ByteArray {
        fun hex(text: String) = text.let { if (it.length % 2 == 0) it else "0$it" }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return MessageDigest.getInstance("SHA-256").digest(
            hex(phoneKey.modulus.toString(16)) + hex(phoneKey.publicExponent.toString(16)) + hex(tvKey.modulus.toString(16)) + hex(tvKey.publicExponent.toString(16)) + hex(last)
        )
    }

    private fun pairingTv(code: (String) -> Unit) = serve { socket, message ->
        when {
            message == null -> Unit
            10 in message -> socket.say { number(1, 2); number(2, 200); message(11) { text(1, "TV") } }
            20 in message -> socket.say { number(1, 2); number(2, 200); message(20) { number(3, 1) } }
            30 in message -> {
                val expected = hash(socket.peerCertificate().publicKey as RSAPublicKey, tv.certificate.publicKey as RSAPublicKey, "BC1D")
                code("%02X".format(expected[0]) + "BC1D")
                socket.say { number(1, 2); number(2, 200); message(31) { } }
            }
            40 in message -> socket.say { number(1, 2); number(2, 200); message(41) { } }
        }
    }

    @Test fun `pairs with the code on the TV`() = runBlocking {
        val shown = LinkedBlockingQueue<String>()
        val pairing = AndroidTvPairing.start(phone, "127.0.0.1", "Pixel", pairingTv { shown += it })
        assertEquals("Pixel", next().message(10)!!.text(2))
        next(); next()
        val code = shown.take()
        pairing.enter(code.lowercase())
        assertEquals(tv.id, pairing.tvId)
        assertNotNull(next().message(40))
    }

    @Test fun `a mistyped code is refused without asking the TV`() = runBlocking {
        val shown = LinkedBlockingQueue<String>()
        val pairing = AndroidTvPairing.start(phone, "127.0.0.1", "Pixel", pairingTv { shown += it })
        val code = shown.take()
        val wrong = (if (code.startsWith("00")) "01" else "00") + code.drop(2)
        assertEquals(PhoneLinkException.WRONG_CODE, codeOf { pairing.enter(wrong) })
        assertNull(AndroidTvPairing.secret("12345", phone.certificate, tv.certificate))
    }

    private fun remoteTv(more: (SSLSocket, ProtoMessage) -> Unit = { _, _ -> }) = serve { socket, message ->
        when {
            message == null -> socket.say { message(1) { number(1, 622) } }
            1 in message -> socket.say { message(2) { number(1, 622) } }
            2 in message -> socket.say { message(40) { number(1, 1) } }
            else -> more(socket, message)
        }
    }

    @Test fun `connects, presses keys and answers signs of life`() = runBlocking {
        val port = remoteTv { socket, message -> if (10 in message) socket.say { message(8) { number(1, 77) } } }
        val remote = AndroidTvRemote.open(phone, "127.0.0.1", tv.id, port)
        next(); next()
        remote.key(KeyEvent.KEYCODE_DPAD_CENTER, AndroidTvRemote.Press.DOWN)
        next().message(10)!!.let { assertEquals(KeyEvent.KEYCODE_DPAD_CENTER, it.number(1)); assertEquals(1, it.number(2)) }
        assertEquals(77, next().message(9)!!.number(1))
        remote.close()
    }

    @Test fun `types into the box another app opened`() = runBlocking {
        val port = remoteTv { socket, message ->
            if (10 in message) {
                socket.say { message(20) { message(1) { number(1, 5); text(12, "com.example.tv") }; message(2) { number(1, 0) } } }
                socket.say { message(22) { message(2) { number(1, 9); text(2, "ab"); text(6, "Search") } } }
            }
        }
        val remote = AndroidTvRemote.open(phone, "127.0.0.1", tv.id, port)
        next(); next()
        remote.key(KeyEvent.KEYCODE_DPAD_CENTER)
        next()
        val state = withTimeout(5_000) { remote.state.first { it.box != null } }
        assertEquals("com.example.tv", state.app)
        assertEquals("ab", state.box!!.text)
        assertEquals("Search", state.box!!.label)
        remote.type("é!")
        val edit = next().message(21)!!
        assertEquals(5, edit.number(1))
        assertEquals(9, edit.number(2))
        assertEquals("é!", edit.message(3)!!.message(2)!!.text(3))
        remote.close()
    }

    @Test fun `a TV that hangs up doesn't know this phone`() = runBlocking {
        val port = serve { socket, _ -> socket.close() }
        assertEquals(PhoneLinkException.NOT_PAIRED, codeOf { AndroidTvRemote.open(phone, "127.0.0.1", tv.id, port) })
    }

    @Test fun `another device at the TV's address gets no keys`() = runBlocking {
        val port = remoteTv()
        assertEquals(PhoneLinkException.NOT_PAIRED, codeOf { AndroidTvRemote.open(phone, "127.0.0.1", phone.id, port) })
    }
}
