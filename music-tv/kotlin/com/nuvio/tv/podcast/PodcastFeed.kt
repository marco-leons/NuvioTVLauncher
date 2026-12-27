package com.nuvio.tv.podcast

import android.util.Xml
import com.nuvio.tv.core.today.News
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.InputStream

/** What a podcast's feed says: a line about the show and its episodes, the newest first. */
class PodcastFeed(val about: String, val episodes: List<PodcastEpisode>) {
    companion object {
        /** A daily show of many years has thousands; these are its newest. */
        private const val MOST = 400
        private const val MAX_ABOUT = 2_000

        /** Reads the feed of the podcast with number [showId]. Throws when [input] isn't one. */
        fun read(input: InputStream, showId: String): PodcastFeed {
            val xml = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                setInput(input, null)
            }
            while (xml.next() != XmlPullParser.START_TAG) if (xml.eventType == XmlPullParser.END_DOCUMENT) throw IOException("Empty")
            if (xml.name.lowercase() != "rss") throw IOException("Not a podcast")
            var about = ""
            val found = ArrayList<PodcastEpisode>()
            try {
                while (found.size < MOST && xml.next() != XmlPullParser.END_DOCUMENT) {
                    if (xml.eventType != XmlPullParser.START_TAG) continue
                    when (xml.name.lowercase()) {
                        "item" -> episode(xml, showId)?.let { found += it }
                        "description", "itunes:summary" -> News.inside(xml).let { if (about.isEmpty()) about = News.plain(it).take(MAX_ABOUT) }
                        "image", "itunes:owner" -> News.inside(xml) // Has tags of its own
                    }
                }
            } catch (e: Exception) {
                if (found.isEmpty()) throw e // Broken halfway: what came before is good
            }
            return PodcastFeed(about, found.distinctBy { it.id }.sortedByDescending { it.publishedMs })
        }

        private fun episode(xml: XmlPullParser, showId: String): PodcastEpisode? {
            var title = ""; var id = ""; var audio = ""; var published = 0L; var duration = 0L; var art: String? = null
            val texts = ArrayList<String>()
            val depth = xml.depth
            while (!(xml.next() == XmlPullParser.END_TAG && xml.depth == depth)) {
                if (xml.eventType == XmlPullParser.END_DOCUMENT) return null
                if (xml.eventType != XmlPullParser.START_TAG) continue
                when (xml.name.lowercase()) {
                    "title" -> title = News.plain(News.inside(xml))
                    "guid" -> id = News.inside(xml).trim()
                    "pubdate" -> published = News.time(News.inside(xml))?.toEpochMilli() ?: 0L
                    "itunes:duration" -> duration = length(News.inside(xml))
                    "itunes:image" -> art = xml.getAttributeValue(null, "href")?.trim()?.takeIf { it.startsWith("http") }
                    "description", "itunes:summary", "content:encoded" -> texts += News.inside(xml)
                    "enclosure" -> {
                        val url = xml.getAttributeValue(null, "url")?.trim().orEmpty()
                        val type = xml.getAttributeValue(null, "type").orEmpty()
                        if (audio.isEmpty() && url.startsWith("http") && !type.startsWith("image/") && !type.startsWith("application/pdf")) audio = url
                    }
                }
            }
            if (title.isBlank() || audio.isEmpty()) return null
            return PodcastEpisode(
                PodcastEpisode.idOf(showId, id.ifEmpty { audio }), title, audio, published, duration,
                News.plain(texts.maxByOrNull { it.length }.orEmpty(), lines = true).take(MAX_ABOUT), art
            )
        }

        /** "1:02:03", "45:10" or a number of seconds, in milliseconds; 0 when it is none of these. */
        internal fun length(written: String): Long {
            val parts = written.trim().split(':').map { it.toDoubleOrNull() ?: return 0L }
            if (parts.size > 3) return 0L
            return (parts.fold(0.0) { sum, part -> sum * 60 + part } * 1000).toLong().coerceAtLeast(0L)
        }
    }
}
