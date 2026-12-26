package com.nuvio.tv.data.repository

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.launcher.ExperimentalSwitch
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Marks the anime episodes that aren't part of the story, on the show's page. */
val MARK_FILLER = ExperimentalSwitch("mark_filler", R.string.mark_filler, R.string.mark_filler_sub)

/**
 * Which episodes of an anime are filler, from Jikan: the free, open reader of MyAnimeList (no key, 3 requests a
 * second). Simkl finds the show there, and which of its episodes a season's episode is.
 */
@Singleton
class AnimeFiller @Inject constructor(private val http: OkHttpClient, private val simkl: SimklIdResolver) {
    /** An episode's number on MyAnimeList, and whether it is filler; by the show's id and the page of the list. */
    private val pages = ConcurrentHashMap<String, Set<Int>>()
    private val seasons = ConcurrentHashMap<String, Set<Int>>()
    private val asking = Mutex()

    /** The filler among [episodes] (their numbers in [season]) of the show with [showId]: tt…, kitsu:… or mal:…. Empty when it isn't an anime. */
    suspend fun of(showId: String, season: Int, episodes: List<Int>): Set<Int> = asking.withLock {
        val key = "$showId|$season|${episodes.size}"
        seasons[key]?.let { return it }
        try {
            find(showId, season, episodes).also { seasons[key] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "No filler for this show: ${e.javaClass.simpleName}")
            emptySet()
        }
    }

    private suspend fun find(showId: String, season: Int, episodes: List<Int>): Set<Int> {
        if (episodes.isEmpty() || season < 1) return emptySet()
        if (showId.startsWith("mal:")) return filler(showId.removePrefix("mal:"), episodes.associateWith { it })
        val ids = when {
            showId.startsWith("tt") -> simkl.resolveIdsForImdbEpisode(showId, season, episodes.first())
            showId.startsWith("kitsu:") -> simkl.resolveIds("kitsu", showId.removePrefix("kitsu:"))
            else -> null
        }
        val mal = ids?.mal?.takeIf { ids.type == "anime" } ?: return emptySet()
        // Kitsu keeps a list for each season, like MyAnimeList, so the numbers are the same there.
        if (showId.startsWith("kitsu:")) return filler(mal, episodes.associateWith { it })
        return filler(mal, animeNumbers(simkl.getEpisodeMapping(ids.simklId, ids.type), season, episodes, ownSeason = ids.tvdbSeason ?: 1))
    }

    /** [numbers]: each episode of the season to its number on MyAnimeList. */
    private suspend fun filler(malId: String, numbers: Map<Int, Int>): Set<Int> {
        if (malId.toLongOrNull() == null) return emptySet()
        val found = numbers.values.map(::pageOf).distinct().sorted().flatMapTo(HashSet()) { page -> page(malId, page) }
        return numbers.filterValues { it in found }.keys
    }

    private suspend fun page(malId: String, page: Int): Set<Int> {
        val key = "$malId|$page"
        pages[key]?.let { return it }
        delay(BETWEEN_REQUESTS_MS)
        val text = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url("https://api.jikan.moe/v4/anime/$malId/episodes?page=$page").build()).execute().use {
                check(it.isSuccessful) { "HTTP ${it.code}" }
                it.body?.string().orEmpty()
            }
        }
        return readFiller(text).also { pages[key] = it }
    }

    companion object {
        private const val TAG = "AnimeFiller"
        private const val PAGE_SIZE = 100
        private const val BETWEEN_REQUESTS_MS = 400L

        internal fun pageOf(episode: Int): Int = (episode - 1).coerceAtLeast(0) / PAGE_SIZE + 1

        internal fun readFiller(json: String): Set<Int> {
            val list = JSONObject(json).optJSONArray("data") ?: return emptySet()
            return (0 until list.length()).map(list::getJSONObject).filter { it.optBoolean("filler") }.mapTo(HashSet()) { it.optInt("mal_id") }
        }

        /** Without a [mapping] for it, an episode keeps its number, but only in the season the list is about ([ownSeason]): elsewhere it would mark the wrong ones. */
        internal fun animeNumbers(mapping: List<SimklIdResolver.EpisodeMapping>, season: Int, episodes: List<Int>, ownSeason: Int): Map<Int, Int> {
            val known = mapping.filter { it.tvdbSeason == season }.associate { it.tvdbEpisode to it.animeEpisode }
            return episodes.mapNotNull { episode ->
                (known[episode] ?: episode.takeIf { known.isEmpty() && season == ownSeason })?.let { episode to it }
            }.toMap()
        }

        /** The show an episode's id belongs to: "tt123:1:4" is tt123, "kitsu:12:4" is kitsu:12. */
        internal fun showIdOf(episodeId: String): String? = when {
            episodeId.startsWith("tt") -> episodeId.substringBefore(':')
            episodeId.startsWith("kitsu:") || episodeId.startsWith("mal:") -> episodeId.split(':').take(2).joinToString(":")
            else -> null
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface AnimeFillerEntryPoint {
    fun animeFiller(): AnimeFiller
}

/** The episode numbers of this season's filler, as soon as they are known; empty while [MARK_FILLER] is off. */
@Composable
fun rememberFiller(season: List<Video>): Set<Int> {
    val context: Context = LocalContext.current
    val on by remember { MARK_FILLER.on(context) }.collectAsState()
    if (!on) return emptySet()
    val filler by produceState(emptySet<Int>(), season) {
        value = emptySet()
        val first = season.firstOrNull { it.season != null } ?: return@produceState
        val show = AnimeFiller.showIdOf(first.id) ?: return@produceState
        value = EntryPointAccessors.fromApplication(context.applicationContext, AnimeFillerEntryPoint::class.java).animeFiller()
            .of(show, first.season ?: return@produceState, season.mapNotNull { it.episode })
    }
    return filler
}
