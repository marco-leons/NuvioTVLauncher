package com.nuvio.tv.core.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Website sign-ins, kept apart for each Nuvio profile. Android's web view can do that itself since 2024; on a TV with an
 * older one the sites forget who was signed in when another profile opens a website. Main thread only.
 */
object WebProfiles {
    private const val PREFS = "launcher_web_profiles"
    private const val OWNER = "owner"
    private const val USED = "used"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun used(context: Context): Set<String> = prefs(context).getStringSet(USED, null).orEmpty()

    private fun separate() = runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)
    private fun nameOf(profile: Int) = "nuvio_$profile"

    /** Gives [view], which hasn't been used yet, the sign-ins of [profile], then runs [ready]. */
    fun prepare(context: Context, view: WebView, profile: Int, ready: () -> Unit) {
        val prefs = prefs(context)
        prefs.edit().putStringSet(USED, used(context) + "$profile").apply()
        if (separate()) {
            WebViewCompat.setProfile(view, nameOf(profile))
            return ready()
        }
        val owner = prefs.getInt(OWNER, 0)
        val take = { prefs.edit().putInt(OWNER, profile).apply(); ready() }
        if (owner == 0 || owner == profile) take() else clear(CookieManager.getInstance(), WebStorage.getInstance(), take)
    }

    /** The cookies [view]'s sites have. */
    fun cookies(view: WebView): CookieManager = if (separate()) WebViewCompat.getProfile(view).cookieManager else CookieManager.getInstance()

    /** Signs [profile] out of every website and removes what they saved. Does nothing for one that never opened a website. */
    fun signOut(context: Context, profile: Int, done: () -> Unit = {}) {
        if ("$profile" !in used(context)) return done()
        val finished = { prefs(context).edit().putStringSet(USED, used(context) - "$profile").apply(); done() }
        if (separate()) {
            val store = ProfileStore.getInstance()
            // Android doesn't delete one that a website used since the app started; then it is emptied.
            if (runCatching { store.deleteProfile(nameOf(profile)) }.isSuccess) return finished()
            store.getProfile(nameOf(profile))?.let { clear(it.cookieManager, it.webStorage, finished) } ?: finished()
        } else if (prefs(context).getInt(OWNER, 0) == profile) clear(CookieManager.getInstance(), WebStorage.getInstance(), finished)
        else finished()
    }

    private fun clear(cookies: CookieManager, storage: WebStorage, done: () -> Unit) {
        storage.deleteAllData()
        cookies.removeAllCookies { cookies.flush(); done() }
    }

    internal fun usedBy(context: Context): List<Int> = used(context).mapNotNull { it.toIntOrNull() }
}

/** A profile that is removed takes its shortcuts and sign-ins with it. */
@Singleton
class WebProfileData @Inject constructor(@param:ApplicationContext private val context: Context) : ProfileScopedCredentialStore {
    private val main = Handler(Looper.getMainLooper())

    override fun removeProfile(profileId: Int) {
        WebSites.forget(context, profileId)
        main.post { WebProfiles.signOut(context, profileId) }
    }

    override fun clearAllProfiles() {
        WebSites.forgetAll(context)
        main.post { WebProfiles.usedBy(context).forEach { WebProfiles.signOut(context, it) } }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface WebModule {
    @Binds
    @IntoSet
    fun data(data: WebProfileData): ProfileScopedCredentialStore
}
