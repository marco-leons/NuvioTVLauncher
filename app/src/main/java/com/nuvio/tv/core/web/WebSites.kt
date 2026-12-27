package com.nuvio.tv.core.web

import android.content.Context
import android.net.Uri
import androidx.annotation.DrawableRes
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ActiveProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A shortcut on the Web page. */
@Serializable
data class WebSite(val name: String, val address: String)

/** What a built-in shortcut looks like. Without one a site shows its first letter. */
class WebSiteLook(@param:DrawableRes val icon: Int, val color: Long)

/** The shortcuts everyone starts with. The names are the same in every language. */
val BUILT_IN_SITES: Map<WebSite, WebSiteLook> = linkedMapOf(
    WebSite("WhatsApp", "https://web.whatsapp.com/") to WebSiteLook(R.drawable.launcher_web_whatsapp, 0xFF25D366),
    WebSite("Telegram", "https://web.telegram.org/") to WebSiteLook(R.drawable.launcher_web_telegram, 0xFF26A5E4),
    WebSite("Discord", "https://discord.com/app") to WebSiteLook(R.drawable.launcher_web_discord, 0xFF5865F2),
    WebSite("Instagram", "https://www.instagram.com/") to WebSiteLook(R.drawable.launcher_web_instagram, 0xFFFF0069),
    WebSite("TikTok", "https://www.tiktok.com/") to WebSiteLook(R.drawable.launcher_web_tiktok, 0xFF000000),
    WebSite("Reddit", "https://www.reddit.com/") to WebSiteLook(R.drawable.launcher_web_reddit, 0xFFFF4500),
    WebSite("X", "https://x.com/") to WebSiteLook(R.drawable.launcher_web_x, 0xFF000000),
    WebSite("Bluesky", "https://bsky.app/") to WebSiteLook(R.drawable.launcher_web_bluesky, 0xFF1185FE),
    WebSite("Mastodon", "https://mastodon.social/explore") to WebSiteLook(R.drawable.launcher_web_mastodon, 0xFF6364FF),
    WebSite("Vimeo", "https://vimeo.com/watch") to WebSiteLook(R.drawable.launcher_web_vimeo, 0xFF1AB7EA),
    WebSite("Apple Music", "https://music.apple.com/") to WebSiteLook(R.drawable.launcher_web_apple_music, 0xFFFA243C),
    WebSite("Strava", "https://www.strava.com/login") to WebSiteLook(R.drawable.launcher_web_strava, 0xFFFC4C02),
    WebSite("Jitsi Meet", "https://meet.jit.si/") to WebSiteLook(R.drawable.launcher_web_jitsi, 0xFF17A0DB)
)

/** What a profile did with its shortcuts: the ones it added, and the addresses of the built-in ones it took off. */
@Serializable
data class WebChoices(val own: List<WebSite> = emptyList(), val hidden: Set<String> = emptySet()) {
    val sites: List<WebSite> get() = BUILT_IN_SITES.keys.filter { it.address !in hidden } + own

    fun has(address: String) = sites.any { it.address == address }

    fun with(site: WebSite): WebChoices = when {
        has(site.address) -> this
        site.address in hidden -> copy(hidden = hidden - site.address)
        else -> copy(own = own + site)
    }

    fun without(site: WebSite): WebChoices = if (site in own) copy(own = own - site) else copy(hidden = hidden + site.address)
}

/** Each profile's shortcuts. They stay on this TV. */
object WebSites {
    private const val PREFS = "launcher_web_sites"
    private val json = Json { ignoreUnknownKeys = true }
    private val flows = HashMap<Int, MutableStateFlow<WebChoices>>()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    private fun flow(context: Context, profile: Int) = flows.getOrPut(profile) {
        MutableStateFlow(prefs(context).getString("$profile", null)?.let { runCatching { json.decodeFromString<WebChoices>(it) }.getOrNull() } ?: WebChoices())
    }

    /** The shortcuts of the profile in use. */
    fun choices(context: Context): StateFlow<WebChoices> = flow(context, ActiveProfile.id).asStateFlow()

    fun update(context: Context, change: (WebChoices) -> WebChoices) {
        val profile = ActiveProfile.id
        val new = change(flow(context, profile).value)
        prefs(context).edit().putString("$profile", json.encodeToString(WebChoices.serializer(), new)).apply()
        flow(context, profile).value = new
    }

    fun forget(context: Context, profile: Int) {
        prefs(context).edit().remove("$profile").apply()
        flow(context, profile).value = WebChoices()
    }

    @Synchronized
    fun forgetAll(context: Context) {
        prefs(context).edit().clear().apply()
        flows.values.forEach { it.value = WebChoices() }
    }
}

private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")
private val HOST = Regex("""^[\p{L}\p{N}-]+(\.[\p{L}\p{N}-]+)+(:\d{1,5})?([/?#].*)?$""")
private val AT_HOME = Regex("""^(10|127|192\.168|172\.(1[6-9]|2\d|3[01]))\..*""")

/** The address someone means with [typed]: a website, or else a search for it. Only http and https can be opened. */
fun webAddress(typed: String): String {
    val text = typed.trim()
    return when {
        text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true) -> text
        !SCHEME.matches(text) && HOST.matches(text) -> (if (AT_HOME.matches(text)) "http://" else "https://") + text
        else -> "https://duckduckgo.com/?q=" + Uri.encode(text)
    }
}

/** "reddit.com" for "https://www.reddit.com/r/all". */
fun hostOf(address: String?): String = runCatching { Uri.parse(address).host }.getOrNull().orEmpty().lowercase().removePrefix("www.")
