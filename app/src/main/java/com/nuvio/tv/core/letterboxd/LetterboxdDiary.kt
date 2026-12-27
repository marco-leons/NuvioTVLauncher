package com.nuvio.tv.core.letterboxd

import android.util.Xml
import com.nuvio.tv.R
import com.nuvio.tv.core.homerows.MdbListTitle
import com.nuvio.tv.core.today.TodayHttp
import com.nuvio.tv.launcher.ExperimentalSwitch
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import javax.inject.Inject
import javax.inject.Singleton

/** Add Row has a page for Letterboxd. */
val LETTERBOXD = ExperimentalSwitch("letterboxd_lists", R.string.letterboxd_lists, R.string.letterboxd_lists_sub)

private val NAME = Regex("[A-Za-z0-9_]{1,40}")
private val LINK = Regex("""letterboxd\.com/([A-Za-z0-9_]{1,40})""", RegexOption.IGNORE_CASE)

internal fun isLetterboxdName(text: String): Boolean = NAME.matches(text)

/** The profile meant by a typed name or a pasted address, or null when it can't be one. */
internal fun letterboxdName(text: String): String? =
    LINK.find(text)?.groupValues?.get(1) ?: text.trim().removePrefix("@").takeIf(::isLetterboxdName)

/** What somebody watched last, from the feed Letterboxd has for every public profile. It holds about fifty films. */
@Singleton
class LetterboxdDiary @Inject constructor(private val http: TodayHttp) {
    /** The films in the diary of the profile called [name], the newest first and each once. Fails when there is no such profile. */
    suspend fun watched(name: String): List<MdbListTitle> = readLetterboxdFeed(http.text("https://letterboxd.com/${name.lowercase()}/rss/"))
}

/** An entry names its film by TMDB's id; the lists that are in the feed too name none. */
internal fun readLetterboxdFeed(xml: String): List<MdbListTitle> {
    val parser = Xml.newPullParser().apply { setInput(StringReader(xml)) }
    val found = LinkedHashSet<MdbListTitle>()
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        if (parser.eventType != XmlPullParser.START_TAG) continue
        val series = when (parser.name.substringAfter(':')) {
            "movieId" -> false
            "tvId" -> true
            else -> continue
        }
        parser.nextText().trim().toIntOrNull()?.takeIf { it > 0 }?.let { found += MdbListTitle(it, series) }
    }
    return found.toList()
}
