package com.nuvio.tv.songfilter

import android.net.Uri
import android.util.LruCache
import com.nuvio.tv.core.today.TodayHttp
import com.nuvio.tv.music.LISTENBRAINZ_SERVER
import com.nuvio.tv.music.spotifyweb.SpotifyTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/** No songs fit the filters. */
internal class NoSongsFound : Exception()

/** No artist has the name that was typed. */
internal class UnknownArtist : Exception()

/**
 * Finds songs for [SongFilters]. MusicBrainz knows the artists of a genre, country and time, and ListenBrainz how often
 * artists and songs are listened to, which artists are alike and which songs people gave a mood. Neither needs an
 * account or a key. The songs are then looked up on YouTube Music like a Spotify playlist's.
 */
internal object SongFinder {
    private const val MUSICBRAINZ = "https://musicbrainz.org/ws/2"
    /** MusicBrainz takes one question a second. */
    private const val MUSICBRAINZ_PAUSE_MS = 1_100L
    private const val TRIES = 5
    private const val RETRY_MS = 1_000L

    private const val ARTISTS_A_PAGE = 100
    private const val ARTISTS_USED = 20
    private const val SONGS_AN_ARTIST = 40
    /** With a decade to find, most of an artist's songs go. */
    private const val SONGS_FOR_DECADE = 100
    private const val SIMILAR_ARTISTS = 25
    /** The most songs ListenBrainz tells about at once. */
    private const val AT_ONCE = 1000
    private const val SONGS_SHOWN = 60
    private const val SHOWN_AN_ARTIST = 4

    /** An artist with this many listeners on ListenBrainz isn't known by few any more. */
    private const val GEM_ARTIST_LISTENERS = 20_000
    private const val GEM_SONG_LISTENERS = 1_000
    private const val HEARD_LISTENERS = 10

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .build()
    private val musicBrainzTurn = Mutex()
    private val artistsKept = LruCache<String, String>(20)

    private val GUESTS = Regex(" feat| ft\\.| & | and |, | with ", RegexOption.IGNORE_CASE)
    /** Other versions of songs: live, remixed, unfinished. */
    private val VERSION = Regex("[(\\[–-].*\\b(live|remix(ed)?|mix|demo|edit|dub|instrumental|acoustic|karaoke|version|a cappella|bonus beats|take \\d+|rough|rehearsal|excerpts?)\\b", RegexOption.IGNORE_CASE)

    /** A song ListenBrainz named, and how many of its people listen to it. */
    internal class Found(val id: String, val heard: Int)

    suspend fun find(filters: SongFilters): List<SpotifyTrack> = withContext(Dispatchers.IO) {
        val ids = when {
            filters.artist != null -> songsLike(artistId(filters.artist), filters)
            filters.mood != null -> songsTagged(filters)
            else -> songsBy(artists(filters), filters)
        }
        val found = listened(ids.distinct(), filters)
        if (found.isEmpty()) throw NoSongsFound()
        // The most listened to first, so those are the ones kept when there are too many to ask about.
        val known = found.sortedByDescending { it.heard }.take(AT_ONCE)
        val about = post("$LISTENBRAINZ_SERVER/1/metadata/recording/", JSONObject().put("recording_mbids", JSONArray(known.map { it.id })).put("inc", "artist release tag"))
        pick(known, JSONObject(about), filters).ifEmpty { throw NoSongsFound() }
    }

    /** The songs of [found] that fit [filters], going by what ListenBrainz says [about] them. */
    internal fun pick(found: List<Found>, about: JSONObject, filters: SongFilters): List<SpotifyTrack> {
        // Artists were looked up by country and genre already, unless the songs came from a mood or an artist.
        val checkArtist = filters.artist != null || filters.mood != null
        val byArtist = HashMap<String, Int>()
        val seen = HashSet<String>()
        // Hidden gems are any that fit, the others each artist's most listened to.
        val fitting = (if (filters.known == SongKnown.GEMS) found.shuffled() else found).mapNotNull { one ->
            val song = about.optJSONObject(one.id) ?: return@mapNotNull null
            val recording = song.optJSONObject("recording") ?: return@mapNotNull null
            val credit = song.optJSONObject("artist") ?: return@mapNotNull null
            val release = song.optJSONObject("release")
            val title = recording.optString("name").trim()
            val artist = credit.optString("name").trim()
            // "[unknown]" and the like are MusicBrainz's own words.
            if (title.isEmpty() || artist.isEmpty() || title.startsWith("[") || artist.startsWith("[") || VERSION.containsMatchIn(title)) return@mapNotNull null
            if (filters.decade != null && year(recording, release) !in filters.decade..filters.decade + 9) return@mapNotNull null
            if (checkArtist && filters.country != null && !isFrom(credit, filters.country)) return@mapNotNull null
            if (checkArtist && filters.genre != null && !isArtistOf(song, filters.genre)) return@mapNotNull null
            if (filters.artist != null && filters.mood != null && filters.mood.tag !in tags(song, "artist", "recording", "release_group")) return@mapNotNull null
            // "One feat. Two" and "One & Two" are One's songs too.
            val main = artist.split(GUESTS).first().lowercase()
            if (!seen.add("$title|$main".lowercase())) return@mapNotNull null
            if (byArtist.merge(main, 1, Int::plus)!! > SHOWN_AN_ARTIST) return@mapNotNull null
            SpotifyTrack("lb:${one.id}", title, artist, release?.optString("name")?.ifBlank { null }, recording.optInt("length"), cover(release))
        }
        return (if (filters.known == null) fitting.take(SONGS_SHOWN * 2).shuffled() else fitting).take(SONGS_SHOWN)
    }

    /** When the song first came out: a compilation it is on can be from much later. */
    private fun year(recording: JSONObject, release: JSONObject?): Int =
        listOfNotNull(recording.optString("first_release_date").take(4).toIntOrNull(), release?.optInt("year")?.takeIf { it > 0 }).minOrNull() ?: 0

    private fun isFrom(credit: JSONObject, country: String): Boolean {
        val names = setOf(Locale("", country).getDisplayCountry(Locale.ENGLISH)) + if (country == "GB") listOf("England", "Scotland", "Wales", "Northern Ireland") else emptyList()
        return credit.optJSONArray("artists").objects().any { it.optString("area") in names }
    }

    private fun tags(song: JSONObject, vararg of: String): Set<String> {
        val all = song.optJSONObject("tag") ?: return emptySet()
        return of.flatMap { kind -> all.optJSONArray(kind).objects().map { it.optString("tag") } }.toSet()
    }

    private fun cover(release: JSONObject?): String? {
        val id = release?.optLong("caa_id")?.takeIf { it > 0 } ?: return null
        return "https://coverartarchive.org/release/${release.optString("caa_release_mbid")}/$id-250.jpg"
    }

    // ---- where the songs come from ----

    /** Songs by the artist with [id] and by artists like it. */
    private suspend fun songsLike(id: String, filters: SongFilters): List<String> =
        radio(id, similar = SIMILAR_ARTISTS, filters)

    /** Songs people gave the mood, and the genre when there is one. */
    private suspend fun songsTagged(filters: SongFilters): List<String> = coroutineScope {
        val tags = listOfNotNull(filters.genre?.tag, filters.mood?.tag).joinToString("&") { "tag=${Uri.encode(it)}" }
        // Two halves are twice as many songs, for the ones that go when only a decade or country is left.
        val halves = if (filters.decade != null || filters.country != null) listOf(0 to 50, 50 to 100) else listOf(0 to 100)
        halves.map { (from, to) ->
            async { JSONArray(get("$LISTENBRAINZ_SERVER/1/lb-radio/tags?$tags&operator=AND&pop_begin=$from&pop_end=$to&count=$AT_ONCE")).objects().map { it.optString("recording_mbid") } }
        }.awaitAll().flatten()
    }

    /** The songs with [ids] and how many people listen to each. */
    private suspend fun listened(ids: List<String>, filters: SongFilters): List<Found> {
        val heard = ids.chunked(AT_ONCE).flatMap { some ->
            JSONArray(post("$LISTENBRAINZ_SERVER/1/popularity/recording", JSONObject().put("recording_mbids", JSONArray(some)))).objects()
                .map { Found(it.optString("recording_mbid"), it.optInt("total_user_count")) }
        }
        return when {
            // Songs by little known artists are that already; of the others only the ones few people listen to.
            filters.known == SongKnown.GEMS -> heard.filter { it.heard > 0 && (it.heard <= GEM_SONG_LISTENERS || (filters.mood == null && filters.artist == null)) }
            // Songs nobody listens to are often live versions and mistakes; they are only used when there is little else.
            else -> heard.filter { it.heard >= HEARD_LISTENERS }.ifEmpty { heard }
        }
    }

    private suspend fun songsBy(artists: List<String>, filters: SongFilters): List<String> = coroutineScope {
        val gate = Semaphore(4)
        val answers = artists.map { id -> async { gate.withPermit { runCatchingIo { radio(id, similar = 1, filters, only = id) } } } }.awaitAll()
        // One artist that can't be read is no loss; all of them is a failure.
        if (answers.isNotEmpty() && answers.all { it.isFailure }) throw answers.first().exceptionOrNull()!!
        answers.flatMap { it.getOrNull().orEmpty() }
    }

    private suspend fun runCatchingIo(block: suspend () -> List<String>): Result<List<String>> =
        try { Result.success(block()) } catch (e: IOException) { Result.failure(e) }

    /** Songs of the artist with [id] and of [similar] ones, or of that artist [only]. */
    private suspend fun radio(id: String, similar: Int, filters: SongFilters, only: String? = null): List<String> {
        val songs = if (filters.decade != null) SONGS_FOR_DECADE else SONGS_AN_ARTIST
        // Each artist's best known songs; hidden gems can be any.
        val from = if (filters.known == SongKnown.GEMS) 0 else if (filters.decade != null) 40 else 80
        val to = if (filters.artist != null && filters.known == SongKnown.GEMS) 40 else 100
        val answer = JSONObject(get("$LISTENBRAINZ_SERVER/1/lb-radio/artist/$id?mode=easy&max_similar_artists=$similar&max_recordings_per_artist=$songs&pop_begin=$from&pop_end=$to"))
        return (if (only != null) listOf(only) else answer.keys().asSequence().toList())
            .flatMap { answer.optJSONArray(it).objects() }
            .map { it.optString("recording_mbid") }
    }

    // ---- MusicBrainz's artists ----

    private suspend fun artistId(name: String): String {
        val answer = JSONObject(musicBrainz("artist:\"${name.replace("\"", "")}\"", 0, limit = 1))
        return answer.optJSONArray("artists").objects().firstOrNull()?.optString("id") ?: throw UnknownArtist()
    }

    /** The artists whose songs are used: the best known of those that fit, or for hidden gems ones few people know. */
    private suspend fun artists(filters: SongFilters): List<String> {
        val query = query(filters)
        val ids = LinkedHashSet<String>()
        var count = Int.MAX_VALUE
        // Less known artists are further down, when there are that many.
        for (page in if (filters.known == SongKnown.GEMS) listOf(3, 0) else listOf(0, 1)) {
            if (page > 0 && page * ARTISTS_A_PAGE >= count) break
            val answer = try {
                JSONObject(musicBrainz(query, page * ARTISTS_A_PAGE, ARTISTS_A_PAGE))
            } catch (e: IOException) {
                if (ids.isEmpty()) throw e else break // Fewer artists are enough
            }
            count = answer.optInt("count")
            ids += answer.optJSONArray("artists").objects().filter { isMostly(it, filters.genre) }.map { it.optString("id") }
        }
        if (ids.isEmpty()) return emptyList()
        val listeners = JSONArray(post("$LISTENBRAINZ_SERVER/1/popularity/artist", JSONObject().put("artist_mbids", JSONArray(ids.toList())))).objects()
            .associate { it.optString("artist_mbid") to it.optInt("total_user_count") }
        val byListeners = ids.sortedByDescending { listeners[it] ?: 0 }
        return when (filters.known) {
            SongKnown.HITS -> byListeners.take(ARTISTS_USED)
            SongKnown.GEMS -> byListeners.filter { (listeners[it] ?: 0) in HEARD_LISTENERS..GEM_ARTIST_LISTENERS }.shuffled().take(ARTISTS_USED)
            null -> byListeners.take(ARTISTS_USED * 3).shuffled().take(ARTISTS_USED)
        }
    }

    /** What is asked of MusicBrainz's artist search. An artist with any tag at all is one people know. */
    internal fun query(filters: SongFilters): String = listOfNotNull(
        filters.genre?.let { "tag:\"${it.tag}\"" } ?: "tag:[* TO *]",
        filters.country?.let { "country:$it" },
        // Old enough to have made music then; without a genre or country, not much older either.
        filters.decade?.let { "begin:[${if (filters.genre == null && filters.country == null) it - 20 else "*"} TO ${it + 9}]" }
    ).joinToString(" AND ")

    /** Whether [genre] is one of the main tags of [artist], not one that a single person gave it. */
    internal fun isMostly(artist: JSONObject, genre: SongGenre?): Boolean {
        if (genre == null) return true
        return isMain(genre, artist.optJSONArray("tags").objects().associate { it.optString("name") to it.optInt("count") })
    }

    private fun isMain(genre: SongGenre, counts: Map<String, Int>): Boolean = (counts[genre.tag] ?: 0) * 3 >= (counts.values.maxOrNull() ?: 1)

    /** [isMostly] for one of the artists of a [song] ListenBrainz tells about. */
    private fun isArtistOf(song: JSONObject, genre: SongGenre): Boolean =
        song.optJSONObject("tag")?.optJSONArray("artist").objects().groupBy { it.optString("artist_mbid") }.values
            .any { tags -> isMain(genre, tags.associate { it.optString("tag") to it.optInt("count") }) }

    private suspend fun musicBrainz(query: String, offset: Int, limit: Int): String = musicBrainzTurn.withLock {
        val url = "$MUSICBRAINZ/artist?fmt=json&limit=$limit&offset=$offset&query=${Uri.encode(query)}"
        artistsKept.get(url) ?: get(url).also { artistsKept.put(url, it); delay(MUSICBRAINZ_PAUSE_MS) }
    }

    // ---- asking ----

    private suspend fun get(url: String): String = ask(Request.Builder().url(url))

    private suspend fun post(url: String, body: JSONObject): String =
        ask(Request.Builder().url(url).post(body.toString().toRequestBody("application/json".toMediaType())))

    /** Asks again after a moment when the server is too busy, which both say often. */
    private suspend fun ask(request: Request.Builder): String {
        val ready = request.header("User-Agent", TodayHttp.USER_AGENT).build()
        repeat(TRIES) { attempt ->
            try {
                http.newCall(ready).execute().use { answer ->
                    if (answer.isSuccessful) return answer.body!!.string()
                    if (answer.code != 429 && answer.code < 500) throw Refused(answer.code)
                    if (attempt == TRIES - 1) throw IOException("HTTP ${answer.code}")
                }
            } catch (e: IOException) {
                if (e is Refused || attempt == TRIES - 1) throw e
            }
            delay(RETRY_MS * (attempt + 1))
        }
        throw IOException("No answer")
    }

    private class Refused(code: Int) : IOException("HTTP $code")

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}
