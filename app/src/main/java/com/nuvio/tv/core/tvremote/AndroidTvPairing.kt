package com.nuvio.tv.core.tvremote

import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkIdentity
import com.nuvio.tv.core.phonelink.open
import com.nuvio.tv.core.phonelink.peerCertificate
import java.io.IOException
import java.math.BigInteger
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pairs with the remote service every Google TV and Android TV has, the one the Google TV app's remote uses. The TV
 * shows six characters; both ends hash them with the two certificates.
 */
internal class AndroidTvPairing private constructor(private val socket: SSLSocket, private val identity: PhoneLinkIdentity) {
    /** The TV's certificate, to know it by from now on. */
    val tvId: String = PhoneLinkIdentity.fingerprint(socket.peerCertificate())

    /** Sends the code. Throws [PhoneLinkException.WRONG_CODE]: the TV has closed it then, so start again. */
    suspend fun enter(code: String) = withContext(Dispatchers.IO) {
        val secret = secret(code, identity.certificate, socket.peerCertificate()) ?: throw PhoneLinkException(PhoneLinkException.WRONG_CODE)
        try {
            say { message(SECRET) { bytes(1, secret) } }
            hear(SECRET_ACK)
        } finally {
            close()
        }
    }

    fun close() { runCatching { socket.close() } }

    private fun begin(phoneName: String) {
        say { message(REQUEST) { text(1, "atvremote"); text(2, phoneName) } }
        hear(REQUEST_ACK)
        say { message(OPTIONS) { message(1) { number(1, HEXADECIMAL); number(2, CODE_LENGTH) }; number(3, INPUT) } }
        hear(OPTIONS)
        say { message(CONFIGURATION) { message(1) { number(1, HEXADECIMAL); number(2, CODE_LENGTH) }; number(2, INPUT) } }
        hear(CONFIGURATION_ACK)
        socket.soTimeout = CODE_MS
    }

    private fun say(content: ProtoWriter.() -> Unit) {
        socket.outputStream.write(ProtoWriter().number(1, 2).number(2, OK).apply(content).framed())
        socket.outputStream.flush()
    }

    private fun hear(expected: Int) {
        val answer = try { ProtoMessage.read(socket.inputStream) } catch (e: IOException) { throw PhoneLinkException(PhoneLinkException.UNREACHABLE) }
        when (answer.number(2)) {
            OK -> if (expected !in answer) throw PhoneLinkException(PhoneLinkException.FAILED)
            BAD_SECRET -> throw PhoneLinkException(PhoneLinkException.WRONG_CODE)
            else -> throw PhoneLinkException(PhoneLinkException.FAILED)
        }
    }

    companion object {
        const val CODE_LENGTH = 6
        private const val PORT = 6467
        private const val REACH_MS = 5_000
        private const val CODE_MS = 15_000

        // Fields and values of the pairing messages
        private const val REQUEST = 10
        private const val REQUEST_ACK = 11
        private const val OPTIONS = 20
        private const val CONFIGURATION = 30
        private const val CONFIGURATION_ACK = 31
        private const val SECRET = 40
        private const val SECRET_ACK = 41
        private const val OK = 200
        private const val BAD_SECRET = 402
        private const val HEXADECIMAL = 3
        private const val INPUT = 1

        /** Has the TV at [host] show its code. Throws [PhoneLinkException.UNREACHABLE] on a TV without this service. */
        suspend fun start(identity: PhoneLinkIdentity, host: String, phoneName: String, port: Int = PORT): AndroidTvPairing = withContext(Dispatchers.IO) {
            val socket = try { identity.sockets { true }.open(host, port, REACH_MS) } catch (e: IOException) { throw PhoneLinkException(PhoneLinkException.UNREACHABLE) }
            try {
                AndroidTvPairing(socket, identity).also { it.begin(phoneName) }
            } catch (e: Throwable) {
                runCatching { socket.close() }
                throw if (e is IOException) PhoneLinkException(PhoneLinkException.UNREACHABLE) else e
            }
        }

        /** What proves [code]; null when it can't be the one on the TV (its first two characters check the rest). */
        fun secret(code: String, phone: X509Certificate, tv: X509Certificate): ByteArray? {
            if (!Regex("[0-9a-fA-F]{$CODE_LENGTH}").matches(code)) return null
            val bytes = code.chunked(2).map { it.toInt(16).toByte() }
            val hash = MessageDigest.getInstance("SHA-256").run {
                for (certificate in listOf(phone, tv)) {
                    val key = certificate.publicKey as? RSAPublicKey ?: return null
                    update(key.modulus.magnitude())
                    update(key.publicExponent.magnitude())
                }
                update(byteArrayOf(bytes[1], bytes[2]))
                digest()
            }
            return hash.takeIf { it[0] == bytes[0] }
        }

        /** Without the zero Java puts in front of a number whose first bit is set. */
        private fun BigInteger.magnitude(): ByteArray = toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
    }
}
