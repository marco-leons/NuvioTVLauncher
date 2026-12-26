package com.nuvio.tv.core.badges

import android.content.Context
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.domain.model.WatchedItem
import com.nuvio.tv.domain.repository.WatchProgressRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val DAY_MS = 24L * 60 * 60 * 1000
/** A show that still runs, a film without a series and a film series can all change; a show that ended doesn't. */
private const val KEEP_MS = 14 * DAY_MS
private const val LOOKUPS_AT_ONCE = 3
private val ENDED = setOf("Ended", "Canceled")

/** Works out the badges of the profile in use from what it watched. TMDB's part is kept, so only new titles are looked up. */
@Singleton
class BadgeFinder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tmdbApi: TmdbApi,
    private val tmdbService: TmdbService,
    private val progress: WatchProgressRepository
) {
    private val finding = Mutex()
    private val lookups = Semaphore(LOOKUPS_AT_ONCE)
    private val file = File(context.filesDir, "badges/titles.json")

    suspend fun find(): List<Badge> = find(progress.watchedItems.first())

    suspend fun find(watched: List<WatchedItem>): List<Badge> = withContext(Dispatchers.IO) {
        finding.withLock {
            val kept = Kept(runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject()))
            val shows = watchedEpisodes(watched).entries.mapAtOnce { (id, seen) ->
                val tmdb = tmdbId(id, "tv") ?: return@mapAtOnce null
                show(kept, tmdb)?.let { showBadge(tmdb, it, seen) }
            }
            val films = watched.filter { it.contentType.equals("movie", ignoreCase = true) && it.episode == null }
                .map { it.contentId }.distinct().mapAtOnce { tmdbId(it, "movie") }.toSet()
            val series = films.mapAtOnce { film -> seriesOf(kept, film) }.distinct().mapAtOnce { filmSeries(kept, it) }
            kept.save()
            (shows.distinctBy { it.id } + series.mapNotNull { filmBadge(it, films) }).sortedBy { it.name.lowercase() }
        }
    }

    private suspend fun <T, R : Any> Collection<T>.mapAtOnce(block: suspend (T) -> R?): List<R> = coroutineScope {
        map { async { lookups.withPermit { answerOf { block(it) } } } }.awaitAll().filterNotNull()
    }

    private suspend fun tmdbId(id: String, type: String): Int? = tmdbService.ensureTmdbId(id, type)?.toIntOrNull()

    private suspend fun show(kept: Kept, id: Int): ShowFacts? = kept.of("tv:$id", { it.optBoolean("ended") }) {
        tmdbApi.getTvDetails(id, BuildConfig.TMDB_API_KEY).body()?.let { show ->
            ShowFacts(show.name.orEmpty(), show.status in ENDED, show.seasons.orEmpty().filter { (it.seasonNumber ?: 0) > 0 }.sumOf { it.episodeCount ?: 0 }).toJson()
        }
    }?.toShowFacts()

    /** The id of the series a film is in, or null. */
    private suspend fun seriesOf(kept: Kept, film: Int): Int? = kept.of("film:$film", { it.optInt("in") > 0 }) {
        tmdbApi.getMovieDetails(film, BuildConfig.TMDB_API_KEY).body()?.let { JSONObject().put("in", it.belongsToCollection?.id ?: 0) }
    }?.optInt("in")?.takeIf { it > 0 }

    private suspend fun filmSeries(kept: Kept, id: Int): FilmSeries? = kept.of("films:$id", { false }) {
        tmdbApi.getCollectionDetails(id, BuildConfig.TMDB_API_KEY).body()?.let { series ->
            val today = LocalDate.now().toString()
            val (out, coming) = series.parts.orEmpty().partition { !it.releaseDate.isNullOrBlank() && it.releaseDate <= today }
            FilmSeries(id, series.name.orEmpty(), out.mapTo(HashSet()) { it.id }, coming.isNotEmpty()).toJson()
        }
    }?.toFilmSeries()

    /** One title that can't be looked up now leaves out its own badge, not the others. */
    private suspend fun <R> answerOf(ask: suspend () -> R?): R? = try {
        ask()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    private inner class Kept(private val all: JSONObject) {
        private var changed = false

        suspend fun of(key: String, forGood: (JSONObject) -> Boolean, ask: suspend () -> JSONObject?): JSONObject? {
            val old = synchronized(all) { all.optJSONObject(key) }
            if (old != null && (forGood(old) || System.currentTimeMillis() - old.optLong("at") in 0 until KEEP_MS)) return old
            val new = answerOf(ask) ?: return old
            synchronized(all) { all.put(key, new.put("at", System.currentTimeMillis())); changed = true }
            return new
        }

        fun save() {
            if (changed) runCatching { file.apply { parentFile?.mkdirs() }.writeText(all.toString()) }
        }
    }
}
