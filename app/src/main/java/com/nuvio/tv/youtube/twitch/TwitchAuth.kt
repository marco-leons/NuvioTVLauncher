package com.nuvio.tv.youtube.twitch

import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.FormBody
import okhttp3.Request

/** Where the sign-ins are kept, one per Nuvio profile. */
internal interface TwitchAccountStorage {
    fun read(profileId: Int): String?
    fun write(profileId: Int, value: String?)
    fun clear()
}

/**
 * Signing in to Twitch with a code typed on a phone, and keeping that sign-in working. Each Nuvio profile has its own,
 * on this device only: a refresh token works once, so two devices sharing one would sign each other out.
 *
 * Every refresh goes through [account], one at a time for each profile. Nothing else may use the refresh token.
 */
class TwitchAuth internal constructor(
    private val http: TwitchHttp,
    private val storage: TwitchAccountStorage,
    private val clock: () -> Long = System::currentTimeMillis
) : ProfileScopedCredentialStore {
    private val accounts = MutableStateFlow<Map<Int, TwitchAccount?>>(emptyMap())
    private val locks = ConcurrentHashMap<Int, Mutex>()

    /** Whether [profileId] is signed in to Twitch on this device. */
    fun signedIn(profileId: Int): Flow<Boolean> = login(profileId).map { it != null }.distinctUntilChanged()

    /** The Twitch name [profileId] is signed in with, or null. */
    fun login(profileId: Int): Flow<String?> = flow {
        withContext(Dispatchers.IO) { saved(profileId) }
        emitAll(accounts.map { it[profileId]?.login }.distinctUntilChanged())
    }

    /** Asks Twitch for a code to show. */
    suspend fun requestCode(): TwitchCode {
        val reply = post("device", "scopes" to SCOPES)
        if (!reply.ok) throw IOException("Twitch gave no code (${reply.code})")
        val code = TwitchJson.decodeFromString<DeviceCodeReply>(reply.body)
        return TwitchCode(code.deviceCode, code.userCode, code.verificationUri, code.interval, code.expiresIn)
    }

    /** Waits until [code] is approved and saves the sign-in for [profileId]. False when the code ran out first. */
    suspend fun awaitApproval(profileId: Int, code: TwitchCode): Boolean {
        val until = clock() + code.expiresInSeconds * 1000L
        var wait = code.intervalSeconds.coerceAtLeast(1) * 1000L
        while (clock() < until) {
            delay(wait)
            // The network coming and going doesn't end the wait; the code is good until it runs out.
            val reply = try {
                post("token", "scopes" to SCOPES, "device_code" to code.deviceCode, "grant_type" to DEVICE_GRANT)
            } catch (_: IOException) {
                continue
            }
            when {
                reply.ok -> {
                    val tokens = TwitchJson.decodeFromString<TokenReply>(reply.body)
                    val who = whoIs(tokens.accessToken)
                    locked(profileId) { save(profileId, accountOf(tokens, who.userId, who.login)) }
                    return true
                }
                "slow" in reply.message.lowercase() -> wait += 5_000L
                reply.code == 429 || reply.code >= 500 || reply.message.equals(PENDING, ignoreCase = true) -> Unit
                else -> return false
            }
        }
        return false
    }

    /**
     * [profileId]'s sign-in, refreshed when it has run out or Twitch turned [rejected] down. Null when signed out, also
     * when Twitch no longer accepts the refresh token. Throws an IOException when Twitch can't be asked.
     */
    internal suspend fun account(profileId: Int, rejected: String? = null): TwitchAccount? = locked(profileId) {
        val saved = saved(profileId) ?: return@locked null
        val now = clock()
        when {
            saved.accessToken == rejected || now >= saved.expiresAtMs - EXPIRY_MARGIN_MS -> refresh(profileId, saved)
            // Twitch asks every app to check a sign-in once an hour.
            now - saved.checkedAtMs >= CHECK_EVERY_MS -> {
                val reply = validate(saved.accessToken)
                when {
                    reply.ok -> saved.copy(checkedAtMs = now).also { save(profileId, it) }
                    reply.code == 401 -> refresh(profileId, saved)
                    else -> saved
                }
            }
            else -> saved
        }
    }

    /** Signs [profileId] out here, and tells Twitch the sign-in is no longer used. */
    suspend fun signOut(profileId: Int) {
        val old = locked(profileId) { saved(profileId).also { save(profileId, null) } } ?: return
        runCatching { post("revoke", "token" to old.accessToken) }
    }

    private suspend fun refresh(profileId: Int, old: TwitchAccount): TwitchAccount? {
        val reply = post("token", "grant_type" to "refresh_token", "refresh_token" to old.refreshToken)
        if (reply.code == 400 || reply.code == 401) {
            save(profileId, null)
            return null
        }
        if (!reply.ok) throw IOException("Twitch didn't refresh the sign-in (${reply.code})")
        return accountOf(TwitchJson.decodeFromString(reply.body), old.userId, old.login).also { save(profileId, it) }
    }

    private suspend fun whoIs(accessToken: String): ValidateReply {
        var last: IOException? = null
        repeat(3) { attempt ->
            if (attempt > 0) delay(1_000L)
            try {
                val reply = validate(accessToken)
                if (reply.ok) return TwitchJson.decodeFromString(reply.body)
                last = IOException("Twitch didn't say who signed in (${reply.code})")
            } catch (e: IOException) {
                last = e
            }
        }
        throw checkNotNull(last)
    }

    private fun accountOf(tokens: TokenReply, userId: String, login: String): TwitchAccount {
        val now = clock()
        return TwitchAccount(tokens.accessToken, tokens.refreshToken, userId, login, now + tokens.expiresIn * 1000L, now)
    }

    private suspend fun validate(accessToken: String): TwitchReply =
        http.send(Request.Builder().url("$ID_URL/validate").header("Authorization", "OAuth $accessToken").build())

    private suspend fun post(path: String, vararg fields: Pair<String, String>): TwitchReply {
        val form = FormBody.Builder().add("client_id", CLIENT_ID)
        fields.forEach { (name, value) -> form.add(name, value) }
        return http.send(Request.Builder().url("$ID_URL/$path").post(form.build()).build())
    }

    /** Not stopped halfway: a refresh Twitch has answered must be saved, since the old token no longer works. */
    private suspend fun <T> locked(profileId: Int, block: suspend () -> T): T =
        locks.getOrPut(profileId) { Mutex() }.withLock { withContext(NonCancellable + Dispatchers.IO) { block() } }

    private fun saved(profileId: Int): TwitchAccount? {
        accounts.value.let { if (profileId in it) return it[profileId] }
        val read = storage.read(profileId)?.let { runCatching { TwitchJson.decodeFromString<TwitchAccount>(it) }.getOrNull() }
        accounts.update { if (profileId in it) it else it + (profileId to read) }
        return accounts.value[profileId]
    }

    private fun save(profileId: Int, account: TwitchAccount?) {
        storage.write(profileId, account?.let { TwitchJson.encodeToString(it) })
        accounts.update { it + (profileId to account) }
    }

    override fun removeProfile(profileId: Int) = save(profileId, null)

    override fun clearAllProfiles() {
        storage.clear()
        accounts.update { known -> known.mapValues { null } }
    }

    internal companion object {
        /** The app's id at Twitch. Not a secret: every request shows it. */
        const val CLIENT_ID = "as8ce13o3mdrx48nf2p23d5vyayixk"
        const val SCOPES = "user:read:follows"
        const val ID_URL = "https://id.twitch.tv/oauth2"
        const val DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code"
        const val PENDING = "authorization_pending"
        const val EXPIRY_MARGIN_MS = 60_000L
        const val CHECK_EVERY_MS = 60 * 60 * 1000L
    }
}
