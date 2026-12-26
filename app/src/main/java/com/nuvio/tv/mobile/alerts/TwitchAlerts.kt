package com.nuvio.tv.mobile.alerts

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.youtube.twitch.TwitchAuth
import com.nuvio.tv.youtube.twitch.TwitchRepository
import com.nuvio.tv.youtube.twitch.TwitchStream
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import org.json.JSONObject

/** Notifies when a Twitch channel you follow goes live. Twitch is asked by the phone itself: see [PhoneAlertRefreshJob]. */
@Singleton
internal class TwitchAlerts @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profiles: ProfileManager,
    private val auth: TwitchAuth,
    private val twitch: TwitchRepository,
) {
    private val prefs = context.getSharedPreferences("phone_alerts_twitch", Context.MODE_PRIVATE)

    /** Whether the open profile is signed in to Twitch on this phone. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val signedIn: Flow<Boolean> = profiles.resolvedActiveProfileId.filterNotNull().flatMapLatest(auth::signedIn)

    /** Asks who is live and notifies about who wasn't before. The first look only takes note. */
    suspend fun check(now: Long = System.currentTimeMillis()) {
        val profile = profiles.currentPersistedActiveProfileId()
        if (!PhoneAlerts.isOn(context, PhoneAlerts.Kind.TWITCH) || !auth.signedIn(profile).first()) return forget()
        val live = twitch.followedLive(profile).getOrNull() ?: return
        val account = "$profile ${auth.login(profile).first()}"
        val seen = if (prefs.getString(ACCOUNT, null) == account) decode(prefs.getString(SEEN, null)) else null
        prefs.edit().putString(ACCOUNT, account).putString(SEEN, encode(seen(seen.orEmpty(), live, now))).apply()
        if (seen != null) wentLive(seen, live, now).forEach(::notify)
    }

    fun forget() = prefs.edit().clear().apply()

    private fun notify(stream: TwitchStream) = PhoneAlertNotifier.show(
        context, "twitch|${stream.login}",
        context.withAppLocale().getString(R.string.phone_alerts_live, stream.displayName),
        listOf(stream.title, stream.category).filter { it.isNotBlank() }.joinToString(" · "),
        "nuvio://nutube/twitch/" + URLEncoder.encode(stream.login, "UTF-8")
    )

    /** The stream a channel was last seen with, and when. */
    data class Seen(val stream: String, val at: Long)

    companion object {
        private const val ACCOUNT = "account"
        private const val SEEN = "seen"
        /** A stream that drops and comes back gets a new id; within this time it is still the same one. */
        const val BACK_MS = 45 * 60_000L
        private const val KEEP_MS = 3 * 24 * 3_600_000L

        fun wentLive(seen: Map<String, Seen>, live: List<TwitchStream>, now: Long): List<TwitchStream> = live.filter { stream ->
            val last = seen[stream.login]
            last == null || (last.stream != stream.id && now - last.at > BACK_MS)
        }

        fun seen(seen: Map<String, Seen>, live: List<TwitchStream>, now: Long): Map<String, Seen> =
            seen.filterValues { now - it.at < KEEP_MS } + live.associate { it.login to Seen(it.id, now) }

        fun encode(seen: Map<String, Seen>): String =
            JSONObject().apply { seen.forEach { (login, s) -> put(login, JSONObject().put("id", s.stream).put("at", s.at)) } }.toString()

        fun decode(raw: String?): Map<String, Seen> = runCatching {
            val all = JSONObject(raw ?: return emptyMap())
            all.keys().asSequence().associateWith { all.getJSONObject(it).let { s -> Seen(s.getString("id"), s.getLong("at")) } }
        }.getOrDefault(emptyMap())
    }
}
