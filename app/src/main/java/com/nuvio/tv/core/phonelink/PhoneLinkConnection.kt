package com.nuvio.tv.core.phonelink

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * One open connection, the same at both ends. A message is its length (four bytes) and then JSON: `type`, `body`, and
 * an `id` when it wants an answer, which comes back as `re` with a `body` or an `error`. An empty message every
 * [PING_MS] keeps the connection known to be alive; [SILENCE_MS] without any ends it.
 */
class PhoneLinkConnection(
    private val socket: Socket,
    /** Answers one message; messages of one feature (the part of the type before the dot) come one at a time. */
    private val onMessage: suspend (type: String, body: JsonObject) -> JsonObject?,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val outgoing = Channel<ByteArray>(OUTGOING_LIMIT)
    private val waiting = ConcurrentHashMap<Long, CompletableDeferred<JsonObject>>()
    private val lanes = ConcurrentHashMap<String, Channel<JsonObject>>()
    private val ids = AtomicLong()
    private val end = CompletableDeferred<Unit>()

    /** The largest message taken in: small until the other end is known to be a paired device. */
    @Volatile var incomingLimit = UNPAIRED_LIMIT

    val isOpen: Boolean get() = !end.isCompleted

    /** Ends when the connection does. */
    val closed: Job get() = end

    fun start() {
        socket.tcpNoDelay = true
        socket.soTimeout = SILENCE_MS
        scope.launch { ending { write() } }
        scope.launch { ending { read() } }
        scope.launch {
            while (true) {
                delay(PING_MS)
                outgoing.trySend(EMPTY)
            }
        }
    }

    /** Sends without waiting for an answer; false when it couldn't be sent. */
    fun send(type: String, body: JsonObject = NO_BODY): Boolean = put(buildJsonObject {
        put("type", type)
        put("body", body)
    })

    /** Sends and waits for the answer; throws a [PhoneLinkException] when there is none. */
    suspend fun request(type: String, body: JsonObject = NO_BODY, timeoutMs: Long = ANSWER_MS): JsonObject {
        val id = ids.incrementAndGet()
        val answer = CompletableDeferred<JsonObject>()
        waiting[id] = answer
        try {
            val sent = put(buildJsonObject {
                put("type", type)
                put("id", id)
                put("body", body)
            })
            if (!sent) throw PhoneLinkException(PhoneLinkException.UNREACHABLE)
            // [close] can have run between the two lines above
            if (!isOpen) answer.completeExceptionally(PhoneLinkException(PhoneLinkException.UNREACHABLE))
            return withTimeoutOrNull(timeoutMs) { answer.await() } ?: throw PhoneLinkException(PhoneLinkException.TIMEOUT)
        } finally {
            waiting.remove(id)
        }
    }

    fun close() {
        if (!end.complete(Unit)) return
        runCatching { socket.close() }
        outgoing.close()
        waiting.values.forEach { it.completeExceptionally(PhoneLinkException(PhoneLinkException.UNREACHABLE)) }
        scope.cancel()
    }

    private fun put(message: JsonObject): Boolean {
        val bytes = message.toString().encodeToByteArray()
        require(bytes.size <= MESSAGE_LIMIT) { "A message of ${bytes.size} bytes is over the limit of $MESSAGE_LIMIT" }
        return outgoing.trySend(bytes).isSuccess
    }

    private suspend fun ending(work: suspend () -> Unit) {
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A lost connection, or a peer that doesn't speak this: either way it is over.
        } finally {
            close()
        }
    }

    private suspend fun write() {
        val out = DataOutputStream(socket.getOutputStream().buffered())
        for (bytes in outgoing) {
            out.writeInt(bytes.size)
            out.write(bytes)
            out.flush()
        }
    }

    private fun read() {
        val input = DataInputStream(socket.getInputStream().buffered())
        while (isOpen) {
            val size = input.readInt()
            if (size == 0) continue
            if (size < 0 || size > incomingLimit) throw IOException("A message of $size bytes")
            val bytes = ByteArray(size).also(input::readFully)
            take(Json.parseToJsonElement(bytes.decodeToString()).jsonObject)
        }
    }

    private fun take(message: JsonObject) {
        val answered = message["re"]?.jsonPrimitive?.longOrNull
        if (answered != null) {
            val waiter = waiting.remove(answered) ?: return
            val error = message["error"] as? JsonObject
            if (error == null) waiter.complete(message["body"] as? JsonObject ?: NO_BODY)
            else waiter.completeExceptionally(PhoneLinkException(error.text("code") ?: PhoneLinkException.FAILED, error.text("message").orEmpty()))
            return
        }
        val prefix = message.text("type")?.substringBefore('.') ?: return
        if (lanes.size >= LANES_LIMIT && !lanes.containsKey(prefix)) throw IOException("Too many kinds of messages")
        val lane = lanes.getOrPut(prefix) {
            Channel<JsonObject>(LANE_LIMIT).also { lane -> scope.launch { for (next in lane) answer(next) } }
        }
        if (!lane.trySend(message).isSuccess) throw IOException("Messages come in faster than they can be handled")
    }

    private suspend fun answer(message: JsonObject) {
        val type = message.text("type") ?: return
        val id = message["id"]?.jsonPrimitive?.longOrNull
        val result = try {
            Result.success(onMessage(type, message["body"] as? JsonObject ?: NO_BODY) ?: NO_BODY)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        if (id == null) return
        val reply = result.fold(
            onSuccess = { body -> buildJsonObject { put("re", id); put("body", body) } },
            onFailure = { e ->
                buildJsonObject {
                    put("re", id)
                    put("error", buildJsonObject {
                        put("code", (e as? PhoneLinkException)?.code ?: PhoneLinkException.FAILED)
                        put("message", e.message.orEmpty().take(200))
                    })
                }
            }
        )
        // An answer over the limit is this end's mistake: say so instead of leaving the other one waiting.
        runCatching { put(reply) }.onFailure {
            put(buildJsonObject {
                put("re", id)
                put("error", buildJsonObject { put("code", PhoneLinkException.FAILED); put("message", it.message.orEmpty()) })
            })
        }
    }

    companion object {
        /** The largest message either end may send, in bytes. */
        const val MESSAGE_LIMIT = 512 * 1024
        internal const val UNPAIRED_LIMIT = 16 * 1024
        const val ANSWER_MS = 10_000L
        private const val PING_MS = 8_000L
        private const val SILENCE_MS = 25_000
        private const val OUTGOING_LIMIT = 256
        private const val LANE_LIMIT = 256
        private const val LANES_LIMIT = 32
        private val EMPTY = ByteArray(0)
        val NO_BODY = JsonObject(emptyMap())
    }
}

/** The text at [key], null when there is none. */
fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
