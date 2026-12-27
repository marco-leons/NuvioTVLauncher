package com.nuvio.tv.core.anime

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import com.nuvio.tv.core.today.TodayHttp
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

private const val SOURCE = "https://raw.githubusercontent.com/Fribb/anime-lists/master/anime-list-mini.json"
private const val WEEK_MS = 7 * 24 * 60 * 60 * 1000L
private const val AGAIN_MS = 10 * 60 * 1000L

/** One anime as each site numbers it. 0 or null where a site doesn't have it. A series' [season] is TMDB's; 0 is its specials. */
internal data class AnimeId(val anilist: Int, val tmdb: Int, val series: Boolean, val season: Int?, val imdb: String?, val kitsu: Int, val mal: Int)

/**
 * Which TMDB title an anime on AniList is, from Fribb's anime-lists (ODbL). The list is read when the first anime is
 * asked for, at most once a week, and only the anime TMDB has are kept, in the TV's cache.
 */
@Singleton
class AnimeIds @Inject constructor(@ApplicationContext private val context: Context, private val http: TodayHttp) {
    private val file get() = File(context.cacheDir, "anime_ids.tsv")
    private val reading = Mutex()
    private var known: List<AnimeId>? = null
    private var triedAt = 0L

    /** Every anime TMDB has. Fails when the list was never read and can't be reached. */
    internal suspend fun all(now: Long = System.currentTimeMillis()): List<AnimeId> = reading.withLock {
        withContext(Dispatchers.IO) {
            val fresh = file.exists() && now - file.lastModified() < WEEK_MS
            if (fresh || now - triedAt < AGAIN_MS) (known ?: kept())?.let { known = it; return@withContext it }
            triedAt = now
            try {
                val list = http.bytes(SOURCE, secret = true).inputStream().use(::readAnimeIds)
                check(list.isNotEmpty()) { "No anime in the list" }
                val new = File(file.path + ".new")
                new.writeText(list.joinToString("\n", transform = ::line))
                new.renameTo(file)
                list.also { known = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Last week's list is still right for nearly everything.
                (known ?: kept())?.also { known = it } ?: throw e
            }
        }
    }

    private fun kept(): List<AnimeId>? = runCatching { file.readLines().mapNotNull(::animeId) }.getOrNull()?.takeIf { it.isNotEmpty() }
}

internal fun line(id: AnimeId) =
    listOf(id.anilist, id.tmdb, if (id.series) 1 else 0, id.season ?: "", id.imdb.orEmpty(), id.kitsu, id.mal).joinToString("\t")

internal fun animeId(line: String): AnimeId? {
    val parts = line.split('\t').takeIf { it.size == 7 } ?: return null
    return AnimeId(
        parts[0].toIntOrNull() ?: return null, parts[1].toIntOrNull() ?: return null, parts[2] == "1", parts[3].toIntOrNull(),
        parts[4].ifEmpty { null }, parts[5].toIntOrNull() ?: 0, parts[6].toIntOrNull() ?: 0
    )
}

/** The anime in anime-lists' own file that both AniList and TMDB have, read piece by piece: it is several megabytes. */
internal fun readAnimeIds(json: InputStream): List<AnimeId> = buildList {
    JsonReader(json.reader()).use { reader ->
        reader.beginArray()
        while (reader.hasNext()) reader.anime()?.let(::add)
        reader.endArray()
    }
}

private fun JsonReader.anime(): AnimeId? {
    var anilist = 0
    var kitsu = 0
    var mal = 0
    var tmdb = 0
    var series = false
    var season: Int? = null
    var imdb: String? = null
    fields { name ->
        when (name) {
            "anilist_id" -> anilist = number() ?: 0
            "kitsu_id" -> kitsu = number() ?: 0
            "mal_id" -> mal = number() ?: 0
            "imdb_id" -> imdb = first { if (peek() == JsonToken.STRING) nextString() else null.also { skipValue() } }
            "themoviedb_id" -> fields { kind ->
                first { number() }?.let { tmdb = it; series = kind == "tv" }
            }
            "season" -> fields { site -> if (site == "tmdb") season = number() else skipValue() }
            else -> skipValue()
        }
    }
    return if (anilist > 0 && tmdb > 0) AnimeId(anilist, tmdb, series, season, imdb, kitsu, mal) else null
}

/** Reads an object's fields; anything else in its place is passed over. */
private fun JsonReader.fields(read: JsonReader.(String) -> Unit) {
    if (peek() != JsonToken.BEGIN_OBJECT) return skipValue()
    beginObject()
    while (hasNext()) read(nextName())
    endObject()
}

private fun JsonReader.number(): Int? = if (peek() == JsonToken.NUMBER) nextInt() else null.also { skipValue() }

/** The first of a list, or the value itself where the file doesn't keep a list. */
private fun <T> JsonReader.first(read: JsonReader.() -> T?): T? {
    if (peek() != JsonToken.BEGIN_ARRAY) return read()
    var found: T? = null
    beginArray()
    while (hasNext()) if (found == null) found = read() else skipValue()
    endArray()
    return found
}
