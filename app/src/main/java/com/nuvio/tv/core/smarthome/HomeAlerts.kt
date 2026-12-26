package com.nuvio.tv.core.smarthome

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ExperimentalSwitch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Alerts also show over other apps, which needs Nuvio's accessibility service. */
val ALERTS_OVER_APPS = ExperimentalSwitch("smart_alerts_over_apps", R.string.smart_alerts_over_apps, R.string.smart_alerts_over_apps_sub)

/** A topic on [server] whose alerts this TV shows. [camera]: the link of the camera they open. [added] is in seconds. */
@Serializable
data class AlertTopic(val name: String, val server: String = NTFY, val camera: String? = null, val added: Long = System.currentTimeMillis() / 1000) {
    /** Its page, where alerts can be sent and read. */
    val link: String get() = "$server/$name"

    companion object {
        const val NTFY = "https://ntfy.sh"
    }
}

/** An alert that came in. [topic] is the topic's [AlertTopic.link]; [at] is in seconds. */
@Serializable
data class HomeAlert(val id: String, val topic: String, val title: String, val text: String, val at: Long)

/** [last]: the newest alert's id for each server, where listening goes on after a break. */
@Serializable
data class AlertBook(val topics: List<AlertTopic> = emptyList(), val alerts: List<HomeAlert> = emptyList(), val last: Map<String, String> = emptyMap()) {
    /** With [alert] on top, or null when it is here already. */
    fun plus(server: String, alert: HomeAlert): AlertBook? =
        if (last[server] == alert.id || alerts.any { it.id == alert.id }) null
        else copy(alerts = (listOf(alert) + alerts).take(KEPT), last = last + (server to alert.id))

    /** Another camera for a topic that is here already keeps its place. */
    fun with(topic: AlertTopic) = copy(topics = if (topics.any { it.link == topic.link }) topics.map { if (it.link == topic.link) topic else it } else topics + topic)

    /** A server without topics is forgotten: added again later, it starts afresh. */
    fun without(topic: AlertTopic): AlertBook {
        val left = topics.filterNot { it.link == topic.link }
        return copy(topics = left, alerts = alerts.filterNot { it.topic == topic.link }, last = last.filterKeys { server -> left.any { it.server == server } })
    }
}

/** How many alerts the page keeps. */
private const val KEPT = 30

/**
 * The topics this TV listens to and the alerts that came in, for every profile. Whoever knows a topic's name can read
 * it, so like the cameras this stays in the app's own storage on this TV: never synced, shared or backed up.
 */
object HomeAlerts {
    private const val PREFS = "launcher_home_alerts"
    private const val KEY = "book"
    private val json = Json { ignoreUnknownKeys = true }
    private var state: MutableStateFlow<AlertBook>? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    private fun state(context: Context): MutableStateFlow<AlertBook> = state ?: MutableStateFlow(
        prefs(context).getString(KEY, null)?.let { runCatching { json.decodeFromString<AlertBook>(it) }.getOrNull() } ?: AlertBook()
    ).also { state = it }

    fun book(context: Context): StateFlow<AlertBook> = state(context).asStateFlow()

    /** Saves what [change] makes of the book; false when it makes nothing. */
    @Synchronized
    fun update(context: Context, change: (AlertBook) -> AlertBook?): Boolean {
        val new = change(state(context).value) ?: return false
        prefs(context).edit().putString(KEY, json.encodeToString(AlertBook.serializer(), new)).apply()
        state(context).value = new
        return true
    }

    /** Whether the accessibility service is kept on for this. */
    fun needsService(context: Context): Boolean = ALERTS_OVER_APPS.on(context).value
}

/** The topic in what was typed: its name, or its whole address on another server. Null when it can't be one. */
internal fun topicFrom(typed: String): AlertTopic? {
    val text = typed.trim().trimEnd('/')
    val name = text.substringAfterLast('/')
    if (!NAME.matches(name)) return null
    if ('/' !in text) return AlertTopic(name)
    val server = text.substringBeforeLast('/').let { if ("://" in it) it else "https://$it" }
    return if (server.toHttpUrlOrNull() == null) null else AlertTopic(name, server)
}

/** A topic nobody can guess: on ntfy.sh the name is all that keeps others out. */
internal fun newTopic(): AlertTopic {
    val random = java.security.SecureRandom()
    return AlertTopic("tv-" + String(CharArray(12) { LETTERS[random.nextInt(LETTERS.length)] }))
}

private val NAME = Regex("[-_A-Za-z0-9]{1,64}")
/** Without the ones that look alike, for typing it over. */
private const val LETTERS = "abcdefghjkmnpqrstuvwxyz23456789"
