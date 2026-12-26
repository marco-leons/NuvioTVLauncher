package com.nuvio.tv.core.phonelink

import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The code on the TV's screen while [phoneName] pairs. */
data class PhonePairingPrompt(val phoneName: String, val code: String)

/** The TV's end: takes phones in, pairs new ones with a code and passes a paired phone's messages on. */
class PhoneLinkServer(
    private val identity: PhoneLinkIdentity,
    private val paired: PairedDevices,
    private val tvName: String,
    /** What a phone is told when it connects: the open profile and what this TV can do. */
    private val welcome: () -> JsonObject,
    /** Gets this app on the screen, for the code; false when that isn't possible. */
    private val showApp: suspend () -> Boolean,
    private val onMessage: suspend (type: String, body: JsonObject, from: PhoneLinkPeer) -> JsonObject?,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val strangers = AtomicInteger()
    private val open = ConcurrentHashMap<String, PhoneLinkConnection>()
    private val connectedIds = MutableStateFlow<Set<String>>(emptySet())
    private val shownPrompt = MutableStateFlow<PhonePairingPrompt?>(null)
    private var socket: ServerSocket? = null
    private var desk: Desk? = null
    private val tries = ArrayDeque<Long>()

    val connected: StateFlow<Set<String>> = connectedIds
    val prompt: StateFlow<PhonePairingPrompt?> = shownPrompt

    /** Starts listening and returns the port. */
    fun start(port: Int = PORT): Int {
        val sockets = identity.sockets { true }.serverSocketFactory // Who it is gets checked in [serve]: a new phone has to be able to pair
        val server = (runCatching { sockets.createServerSocket(port) }.getOrNull() ?: sockets.createServerSocket(0)) as SSLServerSocket
        server.needClientAuth = true
        socket = server
        scope.launch {
            while (true) {
                val client = try { server.accept() as SSLSocket } catch (_: Exception) { if (server.isClosed) break else { delay(1_000); continue } }
                if (strangers.incrementAndGet() > STRANGERS_LIMIT) {
                    strangers.decrementAndGet()
                    runCatching { client.close() }
                } else launch { serve(client) }
            }
        }
        return server.localPort
    }

    fun stop() {
        runCatching { socket?.close() }
        open.values.forEach { it.close() }
        scope.cancel()
        shownPrompt.value = null
    }

    /** To every connected phone, or only the one with the id [to]; false when there is none. */
    fun send(type: String, body: JsonObject, to: String? = null): Boolean =
        (if (to == null) open.values.toList() else listOfNotNull(open[to])).map { it.send(type, body) }.any { it }

    fun disconnect(id: String) { open[id]?.close() }

    /** Back on the TV while the code shows: that phone isn't let in. */
    fun refusePairing() { synchronized(this) { desk }?.connection?.close() }

    /** A phone counts as a stranger until it is known to be paired, and only a few of those are let in at once. */
    private suspend fun serve(client: SSLSocket) {
        var stranger = true
        fun known() { if (stranger) { stranger = false; strangers.decrementAndGet() } }
        try {
            client.soTimeout = HANDSHAKE_MS
            client.startHandshake()
            val id = PhoneLinkIdentity.fingerprint(client.peerCertificate())
            lateinit var connection: PhoneLinkConnection
            connection = PhoneLinkConnection(client) { type, body ->
                val phone = paired[id]
                when {
                    type == "link.who" -> buildJsonObject { put("name", tvName) }
                    type.startsWith("pair.") -> pair(connection, id, type, body)
                    phone == null -> throw PhoneLinkException(PhoneLinkException.NOT_PAIRED)
                    type == "link.open" -> {
                        known()
                        connection.incomingLimit = PhoneLinkConnection.MESSAGE_LIMIT
                        val name = body.text("name")?.cleanName() ?: phone.name
                        if (name != phone.name) paired.put(phone.copy(name = name))
                        open.put(id, connection)?.takeIf { it !== connection }?.close() // The phone came back before its old connection was seen to be gone
                        connectedIds.value = open.keys.toSet()
                        welcome()
                    }
                    else -> onMessage(type, body, PhoneLinkPeer(id, phone.name))
                }
            }
            connection.start()
            // A stranger who does nothing doesn't keep the place taken.
            scope.launch { delay(PAIRING_MS); if (paired[id] == null) connection.close() }
            connection.closed.join()
            if (open.remove(id, connection)) connectedIds.value = open.keys.toSet()
            leaveDesk(connection)
        } catch (_: Exception) {
            // Not one of ours, or gone before the handshake was done
        } finally {
            known()
            runCatching { client.close() }
        }
    }

    // ---- Pairing: one phone at a time ----

    private class Desk(val connection: PhoneLinkConnection, val phoneName: String) {
        var code = PhoneLinkPairing.newCode()
        var pairing: PhoneLinkPairing? = null
        /** The phone has made its one guess at [code]. */
        var spent = false
    }

    private suspend fun pair(connection: PhoneLinkConnection, phoneId: String, type: String, body: JsonObject): JsonObject? {
        if (type == "pair.start") {
            countTry()
            val mine = Desk(connection, body.text("name")?.cleanName() ?: "?")
            synchronized(this) {
                if (desk?.connection?.let { it !== connection && it.isOpen } == true) throw PhoneLinkException(PhoneLinkException.TOO_MANY_TRIES)
                desk = mine
            }
            if (!showApp()) {
                leaveDesk(connection)
                throw PhoneLinkException(PhoneLinkException.NOT_ON_SCREEN)
            }
            if (connection.isOpen) shownPrompt.value = PhonePairingPrompt(mine.phoneName, mine.code)
            return buildJsonObject { put("name", tvName) }
        }
        val mine = synchronized(this) { desk }?.takeIf { it.connection === connection } ?: throw PhoneLinkException(PhoneLinkException.NOT_PAIRED)
        return when (type) {
            "pair.round1" -> {
                // One guess for each code: another try gets another code.
                if (mine.spent) renewCode(mine)
                val pairing = PhoneLinkPairing(isTv = true, mine.code, identity.id, phoneId)
                val answer = pairing.round1() // Made before the phone's is taken in: J-PAKE refuses it afterwards
                pairing.takeRound1(body)
                mine.pairing = pairing
                answer
            }
            "pair.round2" -> {
                val pairing = mine.pairing?.takeIf { !mine.spent } ?: throw PhoneLinkException(PhoneLinkException.FAILED)
                countTry()
                mine.spent = true
                val answer = pairing.round2()
                pairing.takeRound2(body)
                answer
            }
            "pair.confirm" -> {
                val pairing = mine.pairing?.takeIf { mine.spent } ?: throw PhoneLinkException(PhoneLinkException.FAILED)
                mine.pairing = null
                try {
                    pairing.takeProof(body.text("proof"))
                } catch (e: PhoneLinkException) {
                    renewCode(mine)
                    throw e
                }
                paired.put(PairedDevice(phoneId, mine.phoneName))
                synchronized(this) { tries.clear() }
                leaveDesk(connection)
                buildJsonObject { put("proof", pairing.proof()) }
            }
            else -> throw PhoneLinkException(PhoneLinkException.UNKNOWN_TYPE)
        }
    }

    private fun renewCode(mine: Desk) {
        mine.code = PhoneLinkPairing.newCode()
        mine.spent = false
        shownPrompt.value = PhonePairingPrompt(mine.phoneName, mine.code)
    }

    private fun leaveDesk(connection: PhoneLinkConnection) = synchronized(this) {
        if (desk?.connection === connection) {
            desk = null
            shownPrompt.value = null
        }
    }

    /** Keeps a device on the network from trying codes, or putting the code on the screen, over and over. */
    private fun countTry() = synchronized(this) {
        while (tries.isNotEmpty() && now() - tries.first() > TRIES_WINDOW_MS) tries.removeFirst()
        if (tries.size >= TRIES_LIMIT) throw PhoneLinkException(PhoneLinkException.TOO_MANY_TRIES)
        tries.addLast(now())
        Unit
    }

    companion object {
        /** Where the TV listens, unless something else has it: then any free port, which the network announcement names. */
        const val PORT = 47820
        private const val HANDSHAKE_MS = 10_000
        private const val PAIRING_MS = 4 * 60_000L
        private const val STRANGERS_LIMIT = 6
        private const val TRIES_LIMIT = 12
        private const val TRIES_WINDOW_MS = 5 * 60_000L
    }
}

/** A device's name as it may be shown: one short line. */
internal fun String.cleanName(): String? = filterNot { it.isISOControl() }.trim().take(40).ifEmpty { null }
