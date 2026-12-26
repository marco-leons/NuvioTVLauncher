package com.nuvio.tv.core.phonelink

import java.io.IOException
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The phone's end: opens connections to a TV and pairs with it. */
class TvLinkDialer(
    private val identity: PhoneLinkIdentity,
    private val phoneName: String,
    private val onMessage: suspend (type: String, body: JsonObject, from: PhoneLinkPeer) -> JsonObject?,
) {
    class Opened(val connection: PhoneLinkConnection, val welcome: JsonObject)

    /**
     * Connects to the paired [tv]. Throws [PhoneLinkException.NOT_PAIRED] when the TV no longer knows this phone;
     * whatever else answers at that address (another TV took it over) counts as not reached.
     */
    suspend fun open(tv: PairedDevice): Opened = withContext(Dispatchers.IO) {
        val host = tv.host ?: throw PhoneLinkException(PhoneLinkException.UNREACHABLE)
        val socket = reaching { identity.sockets { PhoneLinkIdentity.fingerprint(it) == tv.id }.open(host, tv.port, CONNECT_MS) }
        val peer = PhoneLinkPeer(tv.id, tv.name)
        val connection = PhoneLinkConnection(socket) { type, body -> onMessage(type, body, peer) }
        connection.incomingLimit = PhoneLinkConnection.MESSAGE_LIMIT
        connection.start()
        openedWith(connection)
    }

    private suspend fun openedWith(connection: PhoneLinkConnection): Opened = try {
        Opened(connection, connection.request("link.open", buildJsonObject { put("name", phoneName) }, CONNECT_MS.toLong()))
    } catch (e: Throwable) {
        connection.close()
        throw e
    }

    /** The TV at [host], for one that isn't found by itself; throws when nothing of ours answers there. */
    suspend fun lookUp(host: String, port: Int = PhoneLinkServer.PORT): PairedDevice = withContext(Dispatchers.IO) {
        val socket = reaching { identity.sockets { true }.open(host, port, CONNECT_MS) }
        val connection = stranger(socket)
        try {
            val name = connection.request("link.who").text("name")?.cleanName() ?: host
            PairedDevice(PhoneLinkIdentity.fingerprint(socket.peerCertificate()), name, host, port)
        } finally {
            connection.close()
        }
    }

    /** Asks the TV at [host] to show a code. The [TvPairing] takes the code; close it when pairing is given up. */
    suspend fun startPairing(host: String, port: Int): TvPairing = withContext(Dispatchers.IO) {
        val socket = reaching { identity.sockets { true }.open(host, port, CONNECT_MS) }
        val connection = stranger(socket)
        try {
            val name = connection.request("pair.start", buildJsonObject { put("name", phoneName) }).text("name")?.cleanName() ?: host
            TvPairing(connection, identity.id, PairedDevice(PhoneLinkIdentity.fingerprint(socket.peerCertificate()), name, host, port))
        } catch (e: Throwable) {
            connection.close()
            throw e
        }
    }

    private fun stranger(socket: SSLSocket) =
        PhoneLinkConnection(socket) { _, _ -> throw PhoneLinkException(PhoneLinkException.NOT_PAIRED) }.also { it.start() }

    private inline fun reaching(open: () -> SSLSocket): SSLSocket = try {
        open()
    } catch (e: IOException) {
        throw PhoneLinkException(PhoneLinkException.UNREACHABLE, e.message.orEmpty())
    }

    private companion object { const val CONNECT_MS = 5_000 }
}

/** Pairing with [tv], which is showing its code. */
class TvPairing internal constructor(private val connection: PhoneLinkConnection, private val phoneId: String, val tv: PairedDevice) {
    /** False once the TV closed it (Back was pressed there, or it took too long). */
    val isOpen: Boolean get() = connection.isOpen
    val closed get() = connection.closed

    /** Tries [code]. After [PhoneLinkException.WRONG_CODE] the TV shows a new one to try. */
    suspend fun enter(code: String): PairedDevice = withContext(Dispatchers.Default) {
        val pairing = PhoneLinkPairing(isTv = false, code, tv.id, phoneId)
        pairing.takeRound1(connection.request("pair.round1", pairing.round1(), SLOW_MS))
        // This end's half is made before the TV's comes in: J-PAKE wants both sent
        val mine = pairing.round2()
        pairing.takeRound2(connection.request("pair.round2", mine, SLOW_MS))
        val answer = connection.request("pair.confirm", buildJsonObject { put("proof", pairing.proof()) }, SLOW_MS)
        pairing.takeProof(answer.text("proof"))
        close()
        tv
    }

    fun close() = connection.close()

    /** The sums take a slow TV a few seconds. */
    private companion object { const val SLOW_MS = 30_000L }
}
