package com.nuvio.tv.core.gaming.chess

import android.content.Context
import android.util.Base64
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import com.nuvio.tv.core.today.forUrl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import fi.iki.elonen.NanoHTTPD
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/** Each profile's own sign-in to Lichess. It is encrypted and stays on this TV. */
@Singleton
class LichessAccount @Inject constructor(@ApplicationContext context: Context, private val profiles: dagger.Lazy<ProfileManager>) : ProfileScopedCredentialStore {
    private val saved = ProtectedProfilePreferences(context, "launcher_lichess", "launcher_lichess_v1")
    private val changes = MutableStateFlow(0)
    @Volatile private var known: Pair<Int, String?>? = null

    val lichess = Lichess { token() }

    val signedIn: Flow<Boolean> get() = combine(profiles.get().activeProfileId, changes) { id, _ -> read(id) != null }.flowOn(Dispatchers.IO).distinctUntilChanged()

    private fun token(): String? = read(profiles.get().activeProfileId.value)

    @Synchronized
    private fun read(profile: Int): String? = known?.takeIf { it.first == profile }?.second ?: saved.read(profile).also { known = profile to it }

    @Synchronized
    private fun write(profile: Int, token: String?) {
        saved.write(profile, token)
        known = null
        changes.value++
    }

    /** Finishes [signIn] with the [code] that Lichess sent back. */
    suspend fun finish(signIn: LichessSignIn, code: String) {
        val profile = profiles.get().activeProfileId.value
        val token = lichess.signIn(code, signIn.verifier, signIn.back)
        withContext(Dispatchers.IO) { write(profile, token) }
    }

    suspend fun signOut() {
        val profile = profiles.get().activeProfileId.value
        runCatching { lichess.signOut() } // Without internet it is still gone from this TV
        withContext(Dispatchers.IO) { write(profile, null) }
    }

    override fun removeProfile(profileId: Int) = write(profileId, null)

    @Synchronized
    override fun clearAllProfiles() {
        saved.clear()
        known = null
        changes.value++
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface LichessAccountModule {
    @Binds @IntoSet
    fun store(account: LichessAccount): ProfileScopedCredentialStore
}

/**
 * One try to sign in: a page on lichess.org ([page]) that a phone opens from a code. When the player says yes there,
 * Lichess sends the phone on to [back], which is this TV. The code it brings is worth nothing without [verifier],
 * which never leaves the TV (OAuth with PKCE).
 */
class LichessSignIn(address: String, port: Int) {
    private val random = SecureRandom()
    val verifier = secret()
    val state = secret()
    val back = "http://$address:$port/lichess"
    val page: String = "${Lichess.SITE}/oauth?response_type=code&client_id=${Lichess.CLIENT}&redirect_uri=${back.forUrl()}" +
        "&scope=${Lichess.SCOPE.forUrl()}&code_challenge_method=S256&code_challenge=${challenge(verifier)}&state=$state"

    private fun secret() = encode(ByteArray(32).also(random::nextBytes))

    companion object {
        private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        internal fun challenge(verifier: String) = encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
    }
}

/** Waits on the home network for the phone to come back from Lichess, only while the code is on the screen. [thanks] is what the phone then shows. */
class LichessReturn private constructor(address: String, port: Int, private val thanks: String, private val onCode: (String) -> Unit) : NanoHTTPD(port) {
    val signIn = LichessSignIn(address, port)

    override fun serve(session: IHTTPSession): Response {
        val asked = session.parameters
        if (session.method != Method.GET || session.uri != "/lichess" || asked["state"]?.firstOrNull() != signIn.state) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
        }
        onCode(asked["code"]?.firstOrNull().orEmpty()) // Empty: they said no
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page(thanks))
    }

    private fun page(text: String) = "<!doctype html><meta name=viewport content=\"width=device-width\"><body style=\"font:20px sans-serif;margin:3em 1.5em;background:#111;color:#eee\">" +
        text.replace("&", "&amp;").replace("<", "&lt;")

    companion object {
        /** Null when no port is free. */
        fun open(address: String, thanks: String, onCode: (String) -> Unit): LichessReturn? = (8150..8159).firstNotNullOfOrNull { port ->
            runCatching { LichessReturn(address, port, thanks, onCode).also { it.start(SOCKET_READ_TIMEOUT, true) } }.getOrNull()
        }
    }
}
