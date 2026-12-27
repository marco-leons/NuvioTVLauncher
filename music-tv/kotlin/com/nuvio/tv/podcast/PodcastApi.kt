package com.nuvio.tv.podcast

import android.net.Uri
import com.nuvio.tv.core.today.TodayHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Finds podcasts in Apple's public directory and reads their episodes from the podcasts' own feeds. Neither needs an
 * account or a key.
 */
object PodcastApi {
    private const val APPLE = "https://itunes.apple.com"
    private const val CHART_SIZE = 50
    private const val FEEDS_KEPT = 8
    private const val FEED_FRESH_MS = 20 * 60_000L

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .build()

    private class Kept(val feed: PodcastFeed, val atMs: Long)
    private val feeds = android.util.LruCache<String, Kept>(FEEDS_KEPT)

    /** The most played podcasts in [country], of one [genre] or of all. */
    suspend fun popular(country: String, genre: PodcastGenre? = null): List<PodcastShow> {
        val part = genre?.let { "/genre=${it.id}" }.orEmpty()
        return chart(ask("$APPLE/${country.lowercase()}/rss/toppodcasts/limit=$CHART_SIZE$part/json"))
    }

    suspend fun search(query: String, limit: Int): List<PodcastShow> =
        shows(ask("$APPLE/search?media=podcast&limit=$limit&term=${Uri.encode(query.trim())}"))

    /** [show] with its feed's address, which the charts leave out. */
    suspend fun withFeed(show: PodcastShow): PodcastShow {
        if (show.feedUrl.isNotBlank()) return show
        val feed = shows(ask("$APPLE/lookup?id=${Uri.encode(show.id)}")).firstOrNull()?.feedUrl
        return show.copy(feedUrl = feed ?: throw IOException("Apple has no feed for ${show.id}"))
    }

    suspend fun feed(show: PodcastShow): PodcastFeed {
        feeds.get(show.id)?.takeIf { System.currentTimeMillis() - it.atMs < FEED_FRESH_MS }?.let { return it.feed }
        val from = withFeed(show).feedUrl
        return get(from) { response -> PodcastFeed.read(response.body!!.byteStream(), show.id) }.also { feeds.put(show.id, Kept(it, System.currentTimeMillis())) }
    }

    /** What Apple answers. It refuses a question now and then that it answers a moment later. */
    private suspend fun ask(url: String): JSONObject {
        val text = try {
            get(url) { it.body?.string().orEmpty() }
        } catch (e: IOException) {
            delay(1_000)
            get(url) { it.body?.string().orEmpty() }
        }
        return JSONObject(text)
    }

    private suspend fun <T> get(url: String, read: (Response) -> T): T = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).header("User-Agent", TodayHttp.USER_AGENT).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            read(response)
        }
    }

    /** Apple's chart. With one podcast in it, the entry isn't in a list. */
    internal fun chart(answer: JSONObject): List<PodcastShow> {
        val feed = answer.optJSONObject("feed") ?: return emptyList()
        val entries = feed.optJSONArray("entry") ?: JSONArray(listOfNotNull(feed.optJSONObject("entry")))
        return entries.objects().mapNotNull { entry ->
            fun label(key: String) = entry.optJSONObject(key)?.optString("label")?.trim().orEmpty()
            val id = entry.optJSONObject("id")?.optJSONObject("attributes")?.optString("im:id").orEmpty()
            val art = entry.optJSONArray("im:image")?.objects()?.lastOrNull()?.optString("label")
            if (id.isEmpty() || label("im:name").isEmpty()) null else PodcastShow(id, label("im:name"), label("im:artist"), large(art))
        }.distinctBy { it.id }
    }

    /** Search results and lookups. A podcast without a feed can't be played, so it is left out. */
    internal fun shows(answer: JSONObject): List<PodcastShow> = answer.optJSONArray("results")?.objects().orEmpty().mapNotNull { one ->
        val feed = one.optString("feedUrl")
        val title = one.optString("collectionName").trim()
        if (title.isEmpty() || !feed.startsWith("http")) null
        else PodcastShow(one.optLong("collectionId").toString(), title, one.optString("artistName").trim(), large(one.optString("artworkUrl600").ifBlank { one.optString("artworkUrl100") }), feed)
    }.distinctBy { it.id }

    /** Apple draws a cover at the size its address ends with. */
    private fun large(art: String?): String? = art?.takeIf { it.startsWith("http") }?.replace(Regex("/\\d+x\\d+bb\\.(?:png|jpg)$"), "/600x600bb.jpg")

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
}
