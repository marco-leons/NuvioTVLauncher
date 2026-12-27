package com.nuvio.tv.core.today

import android.text.Html
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URI
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/** A site with news. [feed] is its RSS address, or [HACKER_NEWS]. */
@Serializable
data class NewsSite(val name: String, val feed: String) {
    companion object {
        const val HACKER_NEWS = "hackernews"
    }
}

/** [comments] is on Hacker News only: its number there and how many people wrote something. */
data class Headline(
    val title: String, val link: String, val site: String, val at: Instant? = null, val text: String = "", val picture: String? = null, val video: String? = null,
    val comments: Comments? = null
) {
    data class Comments(val id: String, val count: Int, val points: Int)
}

/** What someone wrote under a story. [deep]: an answer to the one before it. */
data class Comment(val by: String, val text: String, val deep: Boolean)

@Singleton
class News @Inject constructor(private val http: TodayHttp) {
    suspend fun headlines(site: NewsSite): List<Headline> =
        if (site.feed == NewsSite.HACKER_NEWS) hackerNews(JSONObject(http.text("https://hn.algolia.com/api/v1/search?tags=front_page&hitsPerPage=30")), site.name)
        else { val feed = http.bytes(site.feed); withContext(Dispatchers.Default) { read(feed, site.feed).second.map { it.copy(site = site.name) } } }

    suspend fun comments(of: Headline.Comments): List<Comment> {
        val answer = http.text("https://hn.algolia.com/api/v1/items/${of.id}")
        return withContext(Dispatchers.Default) { comments(JSONObject(answer)) }
    }

    /** The site at a [typed] address: its feed, the feed its page names, or a subreddit's ("r/androidtv"). Null when it has none. */
    suspend fun site(typed: String): NewsSite? {
        val address = address(typed) ?: return null
        val page = http.bytes(address)
        fun named(feed: Pair<String, List<Headline>>, at: String) = NewsSite(feed.first.ifBlank { URI(at).host.removePrefix("www.") }, at)
        runCatching { read(page, address) }.getOrNull()?.let { return named(it, address) }
        val feed = feedIn(String(page, Charsets.UTF_8), address) ?: return null
        return runCatching { read(http.bytes(feed), feed) }.getOrNull()?.let { named(it, feed) }
    }

    companion object {
        private const val MOST = 40
        private const val MOST_COMMENTS = 40

        internal fun address(typed: String): String? {
            val text = typed.trim()
            Regex("(?:.*reddit\\.com)?/?r/(\\w+)/?").matchEntire(text)?.let { return "https://www.reddit.com/r/${it.groupValues[1]}/.rss" }
            val whole = when {
                text.startsWith("https://", ignoreCase = true) -> text
                "://" in text -> "https://" + text.substringAfter("://")
                else -> "https://$text"
            }
            return whole.takeIf { runCatching { URI(it).host }.getOrNull()?.contains('.') == true }
        }

        /** The feed a page names in its head. */
        internal fun feedIn(html: String, page: String): String? = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html).map { it.value }
            .firstOrNull { Regex("application/(rss|atom)\\+xml", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            ?.let { Regex("href\\s*=\\s*[\"']([^\"']+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
            ?.let { secure(it.replace("&amp;", "&"), page) }

        /** A feed's name and its newest headlines. RSS 0.9 to 2.0 and Atom. Throws when [feed] is something else. */
        internal fun read(feed: ByteArray, address: String): Pair<String, List<Headline>> {
            val xml = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                setInput(ByteArrayInputStream(feed), null)
            }
            while (xml.next() != XmlPullParser.START_TAG) if (xml.eventType == XmlPullParser.END_DOCUMENT) throw IOException("Empty")
            if (xml.name.lowercase() !in setOf("rss", "feed", "rdf:rdf")) throw IOException("Not a feed")
            var name = ""
            val found = ArrayList<Headline>()
            while (found.size < MOST) {
                val event = try { xml.next() } catch (e: Exception) { if (found.isEmpty()) throw e else break } // Broken halfway: what came before is good
                if (event == XmlPullParser.END_DOCUMENT) break
                if (event != XmlPullParser.START_TAG) continue
                when (xml.name.lowercase()) {
                    "item", "entry" -> item(xml, address)?.let { found += it }
                    "title" -> if (name.isEmpty()) name = plain(inside(xml))
                    "image", "textinput", "author" -> inside(xml) // Has a title or name of its own
                }
            }
            return name to found
        }

        private fun item(xml: XmlPullParser, address: String): Headline? {
            var title = ""; var link = ""; var at: Instant? = null; var picture: String? = null; var wide = -1; var video: String? = null
            val texts = ArrayList<String>()
            val depth = xml.depth
            while (!(xml.next() == XmlPullParser.END_TAG && xml.depth == depth)) {
                if (xml.eventType == XmlPullParser.END_DOCUMENT) return null
                if (xml.eventType != XmlPullParser.START_TAG) continue
                fun has(key: String) = xml.getAttributeValue(null, key)?.ifBlank { null }
                when (xml.name.lowercase()) {
                    "title" -> title = plain(inside(xml))
                    "link" -> {
                        val href = has("href")
                        val other = has("rel") != null && has("rel") != "alternate"
                        val written = inside(xml).trim()
                        if (!other && link.isEmpty()) link = href ?: written
                    }
                    "guid" -> { val permanent = has("isPermaLink") != "false"; val id = inside(xml).trim(); if (link.isEmpty() && permanent && id.startsWith("http")) link = id }
                    "pubdate", "published", "updated", "dc:date" -> { val written = inside(xml); if (at == null) at = time(written) }
                    "description", "summary", "content", "content:encoded" -> texts += inside(xml)
                    "enclosure", "media:content", "media:thumbnail" -> {
                        val url = has("url")
                        val type = has("type").orEmpty()
                        val medium = has("medium").orEmpty()
                        val width = has("width")?.toIntOrNull() ?: 0
                        when {
                            url == null -> Unit
                            type.startsWith("video/") || medium == "video" -> if (type.isEmpty() || type == "video/mp4") video = video ?: secure(url, address)
                            type.startsWith("audio/") || medium == "audio" -> Unit
                            // The smallest that fills a card, or else the largest there is.
                            wide < 0 || wide < GOOD_WIDTH && width > wide || width in GOOD_WIDTH until wide -> { picture = secure(url, address); wide = width }
                        }
                    }
                }
            }
            if (title.isBlank()) return null
            val longest = texts.maxByOrNull { it.length }.orEmpty()
            if (picture == null) picture = Regex("<img\\b[^>]*?src\\s*=\\s*[\"']([^\"']+)", RegexOption.IGNORE_CASE).find(longest)?.groupValues?.get(1)?.let { secure(it.replace("&amp;", "&"), address) }
            return Headline(title, secure(link, address).orEmpty(), "", at, plain(longest).take(MAX_TEXT), picture, video)
        }

        /** All the text inside the tag [xml] is at, and past its end. */
        internal fun inside(xml: XmlPullParser): String {
            val text = StringBuilder()
            val depth = xml.depth
            while (!(xml.next() == XmlPullParser.END_TAG && xml.depth == depth)) {
                if (xml.eventType == XmlPullParser.END_DOCUMENT) break
                if (xml.eventType == XmlPullParser.TEXT) text.append(xml.text)
            }
            return text.toString()
        }

        internal fun hackerNews(answer: JSONObject, site: String): List<Headline> {
            val hits = answer.getJSONArray("hits")
            return (0 until hits.length()).map { hits.getJSONObject(it) }.mapNotNull { hit ->
                val id = hit.optString("objectID")
                val title = hit.optString("title").ifBlank { return@mapNotNull null }
                val link = if (hit.isNull("url")) "" else hit.optString("url")
                Headline(
                    title, link.ifBlank { "https://news.ycombinator.com/item?id=$id" }, site, time(hit.optString("created_at")),
                    if (hit.isNull("story_text")) "" else plain(hit.optString("story_text")).take(MAX_TEXT),
                    comments = Headline.Comments(id, hit.optInt("num_comments"), hit.optInt("points"))
                )
            }
        }

        /** Every thread's first comment with the first answer to it. */
        internal fun comments(item: JSONObject): List<Comment> {
            fun of(one: JSONObject, deep: Boolean) = Comment(one.optString("author"), if (one.isNull("text")) "" else plain(one.optString("text"), lines = true), deep).takeIf { it.text.isNotBlank() }
            val threads = item.optJSONArray("children") ?: return emptyList()
            return (0 until threads.length()).map { threads.getJSONObject(it) }.flatMap { thread ->
                val first = of(thread, deep = false) ?: return@flatMap emptyList()
                listOfNotNull(first, thread.optJSONArray("children")?.optJSONObject(0)?.let { of(it, deep = true) })
            }.take(MOST_COMMENTS)
        }

        internal fun time(written: String): Instant? = written.trim().let { text ->
            runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull() ?: runCatching { Instant.from(DateTimeFormatter.RFC_1123_DATE_TIME.parse(text)) }.getOrNull()
        }

        internal fun plain(html: String, lines: Boolean = false): String {
            // Android draws a picture in the text as this character.
            val text = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString().replace("\uFFFC", "")
            return if (lines) text.trim() else text.replace(Regex("\\s+"), " ").trim()
        }

        /** [link] as a whole address, over https. */
        private fun secure(link: String, page: String): String? =
            runCatching { URI(page).resolve(link.trim().replace(" ", "%20")).toString() }.getOrNull()?.takeIf { it.startsWith("http") }?.replaceFirst("http://", "https://")

        private const val GOOD_WIDTH = 480
        private const val MAX_TEXT = 1_500
    }
}
