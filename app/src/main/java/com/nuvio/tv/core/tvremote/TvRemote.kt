package com.nuvio.tv.core.tvremote

import android.content.Context
import android.view.KeyEvent
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkIdentity
import com.nuvio.tv.core.phonelink.TvLink
import com.nuvio.tv.core.phonelink.TvLinkState
import com.nuvio.tv.core.phonelink.deviceName
import com.nuvio.tv.core.phonelink.text
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.Closeable
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Whether the remote also works in the TV's other apps, through Google's remote service on the TV. */
enum class EverywhereState { UNKNOWN, NOT_PAIRED, CONNECTED, UNREACHABLE }

/** A text box open on the TV. [inNuvio]: Nuvio's own, which the phone fills exactly; [text] is null for a password. */
data class RemoteTextBox(val key: String, val text: String?, val secret: Boolean, val numbers: Boolean, val action: Int, val label: String, val inNuvio: Boolean, internal val number: Int)

data class RemoteState(
    /** Nuvio is on the TV's screen; false: another app is. */
    val nuvioInFront: Boolean = true,
    val everywhere: EverywhereState = EverywhereState.UNKNOWN,
    /** Without [everywhere]: the arrows and OK still work in other apps on this TV. */
    val arrowsOverOthers: Boolean = false,
    val box: RemoteTextBox? = null,
) {
    /** Another app is open and most buttons do nothing in it. */
    val limited: Boolean get() = !nuvioInFront && everywhere != EverywhereState.CONNECTED && !arrowsOverOthers
}

/**
 * The phone's remote. Buttons go through Google's remote service on the TV once the phone is paired with it, as those
 * work in every app; until then to Nuvio over [TvLink]. Text for Nuvio's own boxes always goes to Nuvio.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class TvRemote @Inject constructor(
    @ApplicationContext private val context: Context,
    private val link: TvLink,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("tv_remote", Context.MODE_PRIVATE)
    private val shown = MutableStateFlow(RemoteState())
    private val pairings = MutableStateFlow(0)
    private val identity by lazy { PhoneLinkIdentity.load(context.noBackupFilesDir) }
    @Volatile private var service: AndroidTvRemote? = null
    private var users = 0
    private var work: Job? = null
    private var repeating: Job? = null
    /** What the phone typed into another app's box so far: only the difference is sent. */
    private var typedElsewhere = "" to ""

    val state: StateFlow<RemoteState> = shown

    /** Keeps the remote connected while a page shows it. */
    @Synchronized
    fun open(): Closeable {
        if (users++ == 0) work = scope.launch { run() }
        var ended = false
        return Closeable {
            synchronized(this) {
                if (!ended) {
                    ended = true
                    if (--users == 0) { work?.cancel(); work = null; repeating?.cancel() }
                }
            }
        }
    }

    private suspend fun run() = link.hold("remote").use {
        coroutineScope {
            launch { link.messages("remote").collect { if (it.type == "remote.state") take(it.body) } }
            launch { link.state.map { it is TvLinkState.Connected }.distinctUntilChanged().collectLatest { connected -> if (connected) watch() } }
            launch {
                combine(link.state, pairings) { now, pairing -> Triple(now.tvId(), now.host(), pairing) }.distinctUntilChanged()
                    .collectLatest { (id, host, _) -> if (id != null && host != null) keepEverywhere(id, host) else shown.update { it.copy(everywhere = EverywhereState.UNKNOWN) } }
            }
        }
    }

    private suspend fun watch() {
        while (true) {
            try { take(link.request("remote.watch")) } catch (_: PhoneLinkException) { /* The next one tries again */ }
            delay(TvRemoteFeature.WATCH_MS)
        }
    }

    private fun take(news: JsonObject) {
        val box = (news["text"] as? JsonObject)?.let {
            val number = it["box"]?.jsonPrimitive?.intOrNull ?: 0
            RemoteTextBox(
                "nuvio$number", it.text("text"), it.flag("secret"), it.flag("numbers"), it["action"]?.jsonPrimitive?.intOrNull ?: 0, "", inNuvio = true, number
            )
        }
        val here = news.flag("nuvio")
        shown.update { it.copy(nuvioInFront = here, arrowsOverOthers = news.flag("overOthers"), box = if (here) box else it.box?.takeUnless { old -> old.inNuvio }) }
    }

    // ---- Google's remote service ----

    private suspend fun keepEverywhere(tvId: String, host: String) {
        val serviceId = prefs.getString(tvId, null)
        if (serviceId == null) { shown.update { it.copy(everywhere = EverywhereState.NOT_PAIRED) }; return }
        var wait = 500L
        while (true) {
            try {
                val open = AndroidTvRemote.open(identity, host, serviceId)
                try {
                    service = open
                    wait = 500L
                    shown.update { it.copy(everywhere = EverywhereState.CONNECTED) }
                    coroutineScope {
                        val news = launch {
                            open.state.map { it.box }.distinctUntilChanged().collect { box ->
                                shown.update {
                                    if (it.nuvioInFront) it
                                    else it.copy(box = box?.let { RemoteTextBox("other${it.number}", it.text, secret = false, numbers = false, action = 0, it.label, inNuvio = false, it.number) })
                                }
                            }
                        }
                        open.closed.join()
                        news.cancel()
                    }
                } finally {
                    service = null
                    open.close()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: PhoneLinkException) {
                if (e.code == PhoneLinkException.NOT_PAIRED) {
                    prefs.edit().remove(tvId).apply()
                    shown.update { it.copy(everywhere = EverywhereState.NOT_PAIRED) }
                    return
                }
            }
            shown.update { it.copy(everywhere = EverywhereState.UNREACHABLE) }
            delay(wait)
            wait = (wait * 2).coerceAtMost(15_000L)
        }
    }

    /** Has the TV show Google's code; give what was typed to [finishEverywhere]. */
    internal suspend fun startEverywhere(): AndroidTvPairing {
        val host = link.state.value.host() ?: throw PhoneLinkException(PhoneLinkException.UNREACHABLE)
        return AndroidTvPairing.start(identity, host, deviceName(context))
    }

    internal suspend fun finishEverywhere(pairing: AndroidTvPairing, code: String) {
        val tvId = link.state.value.tvId() ?: throw PhoneLinkException(PhoneLinkException.UNREACHABLE)
        pairing.enter(code)
        prefs.edit().putString(tvId, pairing.tvId).apply()
        pairings.update { it + 1 }
    }

    // ---- Buttons ----

    fun tap(code: Int) {
        service?.let { if (it.key(code)) return }
        link.send("remote.key", key(code, "tap"))
    }

    /** Turns the TV off; false when this TV doesn't let Nuvio do that without Google's service. */
    suspend fun power(): Boolean {
        if (service?.key(KeyEvent.KEYCODE_POWER) == true) return true
        return try { link.request("remote.key", key(KeyEvent.KEYCODE_POWER, "tap")); true } catch (e: PhoneLinkException) { e.code != TvRemoteFeature.OTHER_APP }
    }

    /** A finger went down on a button; [up] ends it. */
    fun down(code: Int) {
        repeating?.cancel()
        val open = service ?: run { link.send("remote.key", key(code, "down")); return }
        if (code !in REPEATING) { open.key(code, AndroidTvRemote.Press.DOWN); return }
        // The service doesn't repeat a held button by itself
        open.key(code)
        repeating = scope.launch {
            delay(FIRST_REPEAT_MS)
            while (true) {
                open.key(code)
                delay(REPEAT_MS)
            }
        }
    }

    fun up(code: Int) {
        val wasRepeating = repeating != null
        repeating?.cancel()
        repeating = null
        val open = service
        if (open == null) link.send("remote.key", key(code, "up"))
        else if (!wasRepeating) open.key(code, AndroidTvRemote.Press.UP)
    }

    /** Runs one of Button Mapper's actions on the TV (a `ButtonAction.storageKey`): opens a page, Quick Settings, an app. */
    suspend fun perform(action: String) { link.request("remote.open", buildJsonObject { put("action", action) }) }

    // ---- Text ----

    /** Makes the text in [box] on the TV [text]. */
    fun type(box: RemoteTextBox, text: String) {
        if (box.inNuvio) {
            link.send("remote.text", buildJsonObject { put("box", box.number); put("text", text) })
            return
        }
        val open = service ?: return
        val before = if (typedElsewhere.first == box.key) typedElsewhere.second else box.text.orEmpty()
        typedElsewhere = box.key to text
        val same = before.commonPrefixWith(text).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it } // Not half an emoji
        repeat(before.codePointCount(same.length, before.length)) { open.key(KeyEvent.KEYCODE_DEL) }
        open.type(text.substring(same.length))
    }

    /** The keyboard's last key: Search, Next or Done. */
    fun done(box: RemoteTextBox) {
        if (box.inNuvio) link.send("remote.done", buildJsonObject { put("box", box.number) })
        else service?.key(KeyEvent.KEYCODE_ENTER)
    }

    private fun key(code: Int, press: String) = buildJsonObject { put("code", code); put("press", press) }
    private fun JsonObject.flag(key: String) = this[key]?.jsonPrimitive?.booleanOrNull == true

    private companion object {
        const val FIRST_REPEAT_MS = 400L
        const val REPEAT_MS = 110L
        val REPEATING = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
        )
    }
}

private fun TvLinkState.tv() = when (this) {
    is TvLinkState.Connected -> tv
    is TvLinkState.Connecting -> tv
    is TvLinkState.Reconnecting -> tv
    is TvLinkState.NotPaired, TvLinkState.Off -> null
}
private fun TvLinkState.tvId() = tv()?.id
private fun TvLinkState.host() = tv()?.host
