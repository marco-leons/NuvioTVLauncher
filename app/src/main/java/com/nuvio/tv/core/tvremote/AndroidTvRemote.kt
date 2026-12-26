package com.nuvio.tv.core.tvremote

import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkIdentity
import com.nuvio.tv.core.phonelink.open
import java.io.IOException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The remote service every Google TV and Android TV has, spoken to directly (the protocol of the Google TV app's
 * remote, as worked out by the open-source androidtvremote2). Its keys work in every app on the TV, and its text goes
 * into the box any app has open. One object is one connection.
 */
internal class AndroidTvRemote private constructor(private val socket: SSLSocket) {
    /** What the TV tells: the text box open in some app (null: none), and which app is in front. */
    data class State(val box: Box? = null, val app: String = "", val on: Boolean = true)
    data class Box(val number: Int, val text: String, val label: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val outgoing = Channel<ByteArray>(128)
    private val ready = CompletableDeferred<Unit>()
    private val end = CompletableDeferred<Unit>()
    private val known = MutableStateFlow(State())
    private var imeCounter = 0
    private var fieldCounter = 0
    private var boxes = 0

    val state: StateFlow<State> = known
    val closed: Job get() = end
    val isOpen: Boolean get() = !end.isCompleted

    fun key(code: Int, press: Press = Press.TAP): Boolean = say { message(KEY) { number(1, code); number(2, press.value) } }

    enum class Press(val value: Int) { DOWN(1), UP(2), TAP(3) }

    /** Types [text] where the cursor is, as if it came from the TV's own keyboard. */
    fun type(text: String): Boolean = text.isEmpty() || say {
        message(BATCH_EDIT) {
            number(1, imeCounter)
            number(2, fieldCounter)
            message(3) {
                number(1, 1)
                message(2) { number(1, text.length); number(2, text.length); text(3, text) }
            }
        }
    }

    fun close() {
        if (!end.complete(Unit)) return
        runCatching { socket.close() }
        outgoing.close()
        scope.cancel()
    }

    private fun say(content: ProtoWriter.() -> Unit): Boolean = outgoing.trySend(ProtoWriter().apply(content).framed()).isSuccess

    private fun start() {
        socket.soTimeout = SILENCE_MS // The TV asks for a sign of life every 5 seconds
        scope.launch { ending { for (bytes in outgoing) { socket.outputStream.write(bytes); socket.outputStream.flush() } } }
        scope.launch { ending { while (isOpen) hear(ProtoMessage.read(socket.inputStream)) } }
    }

    private suspend fun ending(work: suspend () -> Unit) {
        try { work() } catch (_: IOException) { /* The TV is gone */ } finally { close() }
    }

    private fun hear(message: ProtoMessage) {
        when {
            CONFIGURE in message -> say {
                message(CONFIGURE) {
                    number(1, FEATURES and (message.message(CONFIGURE)?.number(1) ?: 0))
                    message(2) { number(3, 1); text(4, "1"); text(5, "atvremote"); text(6, "1.0.0") }
                }
            }
            SET_ACTIVE in message -> say { message(SET_ACTIVE) { number(1, FEATURES) } }
            PING in message -> say { message(PONG) { number(1, message.message(PING)?.number(1) ?: 0) } }
            START in message -> { known.update { it.copy(on = message.message(START)?.number(1) == 1) }; ready.complete(Unit) }
            APP_IN_FRONT in message -> {
                val news = message.message(APP_IN_FRONT) ?: return
                val app = news.message(1)
                imeCounter = app?.number(1) ?: 0
                known.update { it.copy(app = app?.text(12).orEmpty()) }
                box(news.message(2), opened = false)
            }
            SHOW_KEYBOARD in message -> box(message.message(SHOW_KEYBOARD)?.message(2), opened = true)
            BATCH_EDIT in message -> message.message(BATCH_EDIT)?.let { edit ->
                if (imeCounter == 0) imeCounter = edit.number(1)
                if (fieldCounter == 0) fieldCounter = edit.number(2)
            }
        }
    }

    /** [status] is the box in the app in front. The TV only says that a box closed by naming no box with the next app. */
    private fun box(status: ProtoMessage?, opened: Boolean) {
        fieldCounter = status?.number(1) ?: 0
        if (!opened) { if (status == null || fieldCounter == 0) known.update { it.copy(box = null) }; return }
        known.update { it.copy(box = Box(++boxes, status?.text(2).orEmpty(), status?.text(6).orEmpty())) }
    }

    companion object {
        private const val PORT = 6466
        private const val REACH_MS = 5_000
        private const val SILENCE_MS = 16_000

        // Fields of the remote's messages
        private const val CONFIGURE = 1
        private const val SET_ACTIVE = 2
        private const val PING = 8
        private const val PONG = 9
        private const val KEY = 10
        private const val APP_IN_FRONT = 20
        private const val BATCH_EDIT = 21
        private const val SHOW_KEYBOARD = 22
        private const val START = 40

        /** Signs of life, keys, text and power: what this remote uses of the service. */
        private const val FEATURES = 1 or 2 or 4 or 32

        /** Connects to the TV known as [tvId]. NOT_PAIRED when it doesn't know this phone (any more). */
        suspend fun open(identity: PhoneLinkIdentity, host: String, tvId: String, port: Int = PORT): AndroidTvRemote = withContext(Dispatchers.IO) {
            val socket = try {
                identity.sockets { PhoneLinkIdentity.fingerprint(it) == tvId }.open(host, port, REACH_MS)
            } catch (e: SSLException) {
                // It is there but refuses this phone, or it is another TV than the one paired with
                throw PhoneLinkException(PhoneLinkException.NOT_PAIRED)
            } catch (e: IOException) {
                throw PhoneLinkException(PhoneLinkException.UNREACHABLE)
            }
            val remote = AndroidTvRemote(socket)
            remote.start()
            val answered = withTimeoutOrNull(REACH_MS.toLong()) {
                select { remote.ready.onAwait { true }; remote.end.onAwait { false } }
            }
            if (answered != true) {
                remote.close()
                // The service takes the connection and hangs up at once on a phone it doesn't know
                throw PhoneLinkException(if (answered == false) PhoneLinkException.NOT_PAIRED else PhoneLinkException.UNREACHABLE)
            }
            remote
        }
    }
}
