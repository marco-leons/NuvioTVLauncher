package com.nuvio.tv.core.phonelink

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.Closeable
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** A TV the phone knows: [paired] with it, or [nearby] on the network, or both. */
data class LinkedTv(val id: String, val name: String, val host: String?, val port: Int, val paired: Boolean, val nearby: Boolean)

/** How things are with the chosen TV. */
sealed interface TvLinkState {
    /** No TV was chosen, or nothing needs the connection now. */
    data object Off : TvLinkState
    data class Connecting(val tv: LinkedTv) : TvLinkState
    /** [features]: the message prefixes this TV's version understands. */
    data class Connected(val tv: LinkedTv, val profileId: Int?, val profileName: String, val features: Set<String>) : TvLinkState
    /** The TV can't be reached (any more); it is tried again by itself. */
    data class Reconnecting(val tv: LinkedTv) : TvLinkState
    /** The TV took this phone off its list: pair again. */
    data class NotPaired(val tv: LinkedTv) : TvLinkState
}

/** Something the TV sent by itself. */
data class TvMessage(val type: String, val body: JsonObject)

/**
 * The phone's end of the connection to the TV. It is open while something holds it ([hold]) and comes back by itself.
 * Messages the TV sends go to the [PhoneLinkFeature] of their prefix if the phone has one, and to [messages].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class TvLink @Inject constructor(
    @ApplicationContext private val context: Context,
    private val features: Provider<Set<@JvmSuppressWildcards PhoneLinkFeature>>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("phone_link_phone", Context.MODE_PRIVATE)
    private val paired by lazy { PairedDevices(context) }
    private val finder by lazy { TvFinder(context) }
    private val byPrefix by lazy { features.get().associateBy { it.prefix } }
    private val dialer by lazy { TvLinkDialer(PhoneLinkIdentity.load(context.noBackupFilesDir), deviceName(context), ::take) }
    private val incoming = MutableSharedFlow<TvMessage>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val holds = MutableStateFlow<Set<Any>>(emptySet())
    private val chosen = MutableStateFlow(prefs.getString(CHOSEN, null))
    private val pairings = MutableStateFlow(0)
    private val linkState = MutableStateFlow<TvLinkState>(TvLinkState.Off)
    @Volatile private var connection: PhoneLinkConnection? = null

    val state: StateFlow<TvLinkState> = linkState

    /** The paired TVs, then the others on the network (those only while something [search]es). */
    val tvs: StateFlow<List<LinkedTv>> by lazy {
        combine(paired.all, finder.found) { known, found ->
            known.map { tv -> found.firstOrNull { it.id == tv.id }.let { LinkedTv(tv.id, it?.name ?: tv.name, it?.host ?: tv.host, it?.port ?: tv.port, paired = true, nearby = it != null) } } +
                found.filter { tv -> known.none { it.id == tv.id } }.map { LinkedTv(it.id, it.name, it.host, it.port, paired = false, nearby = true) }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    }

    init {
        scope.launch {
            combine(holds, chosen, pairings) { held, id, pairing -> id.takeIf { held.isNotEmpty() } to pairing }
                .transformLatest { wanted ->
                    if (wanted.first == null) delay(LINGER_MS) // Going from one page to the next keeps it
                    emit(wanted)
                }
                .distinctUntilChanged()
                .collectLatest { (id, _) ->
                    if (id == null) linkState.value = TvLinkState.Off
                    else try { keepConnected(id) } finally { drop() }
                }
        }
    }

    /** What the TV sends by itself whose type starts with [prefix] and a dot. */
    fun messages(prefix: String): Flow<TvMessage> = incoming.filter { it.type.startsWith("$prefix.") }

    /** Keeps the connection to the chosen TV open until the result is closed, also with the app in the background. */
    fun hold(tag: String): Closeable {
        val key = Any()
        holds.update { it + key }
        Log.d(TAG, "Held by $tag")
        return Closeable { holds.update { it - key } }
    }

    /** Looks for TVs on the network until the result is closed. */
    fun search(): AutoCloseable = finder.search()

    /** The TV everything goes to from now on; it is remembered. */
    fun select(id: String) {
        prefs.edit().putString(CHOSEN, id).apply()
        chosen.value = id
    }

    val selectedId: StateFlow<String?> = chosen

    fun forget(id: String) {
        paired.remove(id)
        if (chosen.value == id) {
            prefs.edit().remove(CHOSEN).apply()
            chosen.value = null
        }
    }

    /** Sends to the connected TV; false when there is none. */
    fun send(type: String, body: JsonObject = PhoneLinkConnection.NO_BODY): Boolean = connection?.send(type, body) == true

    /**
     * Sends and waits for the TV's answer. Works from anywhere: it opens the connection to the TV used last if it has
     * to, and gives up after a few seconds ([PhoneLinkException.UNREACHABLE], or NOT_PAIRED).
     */
    suspend fun request(type: String, body: JsonObject = PhoneLinkConnection.NO_BODY, timeoutMs: Long = PhoneLinkConnection.ANSWER_MS): JsonObject =
        hold(type).use {
            if (chosen.value == null) throw PhoneLinkException(PhoneLinkException.NOT_PAIRED)
            val settled = withTimeoutOrNull(REACH_MS) { linkState.first { it is TvLinkState.Connected || it is TvLinkState.NotPaired } }
            if (settled is TvLinkState.NotPaired) throw PhoneLinkException(PhoneLinkException.NOT_PAIRED)
            val open = connection?.takeIf { settled != null } ?: throw PhoneLinkException(PhoneLinkException.UNREACHABLE)
            open.request(type, body, timeoutMs)
        }

    // ---- Pairing ----

    /** Asks [tv] to show its code; give what was typed to [finishPairing]. */
    suspend fun startPairing(tv: LinkedTv): TvPairing =
        dialer.startPairing(tv.host ?: throw PhoneLinkException(PhoneLinkException.UNREACHABLE), tv.port)

    /** Tries [code]; once it is right the TV is remembered and chosen. */
    suspend fun finishPairing(pairing: TvPairing, code: String) {
        val tv = pairing.enter(code)
        paired.put(tv)
        pairings.update { it + 1 } // Also starts over with a TV that was already chosen but had dropped this phone
        select(tv.id)
    }

    /** The TV at an address typed in by hand, for a network where TVs aren't found by themselves. */
    suspend fun lookUp(address: String): LinkedTv {
        val host = address.trim().substringBefore(':')
        val port = address.trim().substringAfter(':', "").toIntOrNull() ?: PhoneLinkServer.PORT
        return dialer.lookUp(host, port).let { LinkedTv(it.id, it.name, it.host, it.port, paired = paired[it.id] != null, nearby = true) }
    }

    // ---- The connection ----

    private suspend fun keepConnected(id: String) {
        var failures = 0
        var searching: AutoCloseable? = null
        try {
            while (true) {
                val known = paired[id]
                if (known == null) { linkState.value = TvLinkState.Off; return }
                val found = finder.found.value.firstOrNull { it.id == id }
                val tv = if (found != null) known.copy(name = found.name, host = found.host, port = found.port) else known
                val shown = LinkedTv(tv.id, tv.name, tv.host, tv.port, paired = true, nearby = found != null)
                if (failures == 0) linkState.value = TvLinkState.Connecting(shown)
                try {
                    val opened = dialer.open(tv)
                    if (tv != known) paired.put(tv)
                    failures = 0
                    searching?.close()
                    searching = null
                    connection = opened.connection
                    linkState.value = connected(shown, opened.welcome)
                    try { opened.connection.closed.join() } finally { drop(); opened.connection.close() }
                    linkState.value = TvLinkState.Reconnecting(shown)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: PhoneLinkException) {
                    if (e.code == PhoneLinkException.NOT_PAIRED) { linkState.value = TvLinkState.NotPaired(shown); return }
                    linkState.value = TvLinkState.Reconnecting(shown)
                }
                // The TV may have another address by now
                if (searching == null) searching = finder.search()
                val wait = RETRY_MS[failures.coerceAtMost(RETRY_MS.lastIndex)]
                failures++
                withTimeoutOrNull(wait) { finder.found.first { list -> list.any { it.id == id && (it.host != tv.host || it.port != tv.port) } } }
            }
        } finally {
            searching?.close()
        }
    }

    private fun connected(tv: LinkedTv, welcome: JsonObject) = TvLinkState.Connected(
        tv,
        profileId = welcome["profileId"]?.jsonPrimitive?.intOrNull,
        profileName = welcome.text("profile").orEmpty(),
        features = (welcome["features"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }?.toSet().orEmpty()
    )

    private fun drop() {
        connection?.close()
        connection = null
    }

    private suspend fun take(type: String, body: JsonObject, from: PhoneLinkPeer): JsonObject? {
        if (type == "link.profile") {
            linkState.update { now -> (now as? TvLinkState.Connected)?.let { it.copy(profileId = body["profileId"]?.jsonPrimitive?.intOrNull, profileName = body.text("profile").orEmpty()) } ?: now }
            return null
        }
        incoming.tryEmit(TvMessage(type, body))
        return byPrefix[type.substringBefore('.')]?.onMessage(type, body, from)
    }

    private companion object {
        const val TAG = "PhoneLink"
        const val CHOSEN = "chosen_tv"
        const val LINGER_MS = 4_000L
        const val REACH_MS = 7_000L
        val RETRY_MS = longArrayOf(500, 1_000, 2_000, 4_000, 8_000, 15_000)
    }
}
