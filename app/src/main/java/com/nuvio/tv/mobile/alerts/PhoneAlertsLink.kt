package com.nuvio.tv.mobile.alerts

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import com.nuvio.tv.MainActivity
import com.nuvio.tv.core.launcher.HomeForegroundDelivery
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkFeature
import com.nuvio.tv.core.phonelink.PhoneLinkHost
import com.nuvio.tv.core.phonelink.PhoneLinkPeer
import com.nuvio.tv.core.phonelink.TvLink
import com.nuvio.tv.core.phonelink.text
import com.nuvio.tv.mobile.MobileMode
import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The phone's notifications over the connection to the TV. The phone asks `alerts.get` for what the TV's open profile
 * follows (`fresh`: read the games again first), the TV sends `alerts.changed` when that changes, and `alerts.open` opens
 * a notification's `link` on the TV. The lists travel by source, so one the TV hasn't worked out yet is left out and the
 * phone keeps what it has.
 */
@Singleton
internal class PhoneAlertsLink @Inject constructor(
    @ApplicationContext private val context: Context,
    private val host: Provider<PhoneLinkHost>,
    private val tv: Provider<TvLink>,
) : PhoneLinkFeature {
    override val prefix = "alerts"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var planning: Job? = null

    override suspend fun onMessage(type: String, body: JsonObject, from: PhoneLinkPeer): JsonObject? {
        val onPhone = MobileMode.isPhoneDevice(context)
        when {
            type == "alerts.changed" && onPhone -> take(body)
            type == "alerts.get" && !onPhone -> return planned(fresh = body.text("fresh") == "true")
            type == "alerts.open" && !onPhone -> open(body.text("link").orEmpty())
            else -> throw PhoneLinkException(PhoneLinkException.UNKNOWN_TYPE)
        }
        return null
    }

    // ---- The phone ----

    /** Asks the TV for its list; false when it couldn't be asked, and the phone goes on with what it has. */
    suspend fun sync(fresh: Boolean = false): Boolean {
        val link = tv.get()
        PhoneAlerts.useTv(context, link.selectedId.value)
        if (link.selectedId.value == null) return false
        return try {
            take(link.request("alerts.get", buildJsonObject { put("fresh", fresh.toString()) }, timeoutMs = GAMES_MS + 10_000))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private fun take(body: JsonObject) = AlertSource.entries.forEach { source ->
        body.text(source.name)?.let { PhoneAlerts.replace(context, source, PhoneAlert.decode(it), PhoneAlerts.Plan.TV) }
    }

    /** Opens [link] on the TV; false when the TV is off or can't show it. */
    suspend fun openOnTv(link: String): Boolean = try {
        tv.get().request("alerts.open", buildJsonObject { put("link", link) })
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    // ---- The TV ----

    private suspend fun planned(fresh: Boolean): JsonObject {
        val first = planning == null
        if (first) planning = scope.launch { planAlerts(context, { saved() }, ::keep) }
        if (fresh) withTimeoutOrNull(GAMES_MS) { refreshGames(context, { saved() }, ::keep) }
        else if (first) delay(FIRST_MS)
        return bySource(saved(), PhoneAlerts.sources(context, PhoneAlerts.Plan.TV))
    }

    /** Kept on the TV as well, so a restart doesn't tell the phone that nothing is coming. */
    private fun saved() = PhoneAlerts.plan(context, PhoneAlerts.Plan.TV)

    private fun keep(source: AlertSource, alerts: List<PhoneAlert>) {
        if (PhoneAlerts.replace(context, source, alerts, PhoneAlerts.Plan.TV)) host.get().send("alerts.changed", bySource(alerts, listOf(source)))
    }

    private fun bySource(alerts: List<PhoneAlert>, sources: Collection<AlertSource>) = buildJsonObject {
        sources.forEach { source -> put(source.name, PhoneAlert.encode(alerts.filter { it.source == source })) }
    }

    private suspend fun open(link: String) {
        if (LINKS.none(link::startsWith)) throw PhoneLinkException(PhoneLinkException.FAILED)
        withContext(Dispatchers.Main) {
            wake()
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(link), context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
            // Android can refuse to bring an app to the front that isn't the TV's launcher.
            withTimeoutOrNull(SHOWN_MS) { while (!HomeForegroundDelivery.isResumed) delay(100); true }
                ?: throw PhoneLinkException(PhoneLinkException.NOT_ON_SCREEN)
        }
    }

    @Suppress("DEPRECATION") // The only way to turn the screen on from outside a page
    private fun wake() {
        val power = context.getSystemService(PowerManager::class.java) ?: return
        if (power.isInteractive) return
        runCatching {
            power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "nuvio:phone-alert").acquire(WAKE_MS)
        }
    }

    private companion object {
        /** All a phone may open here: what its notifications are about. */
        val LINKS = listOf("nuvio://livetv/channel/", "nuvio://livetv/game/", "nuvio://nutube/twitch/")
        const val GAMES_MS = 20_000L
        const val FIRST_MS = 3_000L
        const val SHOWN_MS = 5_000L
        const val WAKE_MS = 10_000L
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface PhoneAlertsModule {
    @Binds
    @IntoSet
    fun alerts(feature: PhoneAlertsLink): PhoneLinkFeature
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface PhoneAlertsEntryPoint {
    fun phoneAlertsLink(): PhoneAlertsLink
    fun tvLink(): TvLink
    fun twitchAlerts(): TwitchAlerts
}
