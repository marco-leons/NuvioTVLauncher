package com.nuvio.tv.core.discover

import android.content.Context
import com.nuvio.tv.core.ratinglimit.ratingLimitGateOrNull
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.core.tracking.TrackingListStatus
import com.nuvio.tv.data.local.DiscoverStore
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.model.DiscoverPick
import com.nuvio.tv.domain.model.DiscoverRating
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.TmdbCollectionFilters
import com.nuvio.tv.domain.model.discoverNormalizedName
import com.nuvio.tv.domain.repository.LibraryRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject
import kotlin.random.Random

/** Pick for me's first question. [minutes] is null for a whole evening, which has room for anything. */
enum class DiscoverSpareTime(val minutes: Int?) { HALF_HOUR(30), HOUR(60), HOUR_AND_HALF(90), TWO_HOURS(120), EVENING(null) }

/** How well a title suits a mood: its genres and its subjects, or its genres alone. */
enum class DiscoverMoodFit { CLOSE, LOOSE, NONE }

private const val TIME_SLACK = 5
private const val EVENING_MINUTES = 150.0
private const val SHUFFLE = .6
private const val BATCH = 24
/** With only loose fits so far, this many titles are looked at before settling for them. */
private const val LOOK_AT_LEAST = 60
private const val FACTS_FILE = "lists"

/** A film's length, or one episode of a series. A length nobody knows only suits a whole evening. */
internal fun discoverFitsTime(minutes: Int?, time: DiscoverSpareTime): Boolean {
    val most = time.minutes ?: return true
    return minutes != null && minutes in 1..most + TIME_SLACK
}

/** [filters] is the mood's own row. Its rating and vote limits don't count: the person put these titles on a list. */
internal fun discoverMoodFit(filters: TmdbCollectionFilters?, genres: List<Int>, keywords: Set<Int>): DiscoverMoodFit {
    filters ?: return DiscoverMoodFit.NONE
    fun ids(text: String?) = text.orEmpty().split(',', '|').mapNotNull { it.toIntOrNull() }
    val own = genres.map(::discoverCanonicalGenre).toSet()
    if (ids(filters.withoutGenres).any { discoverCanonicalGenre(it) in own } || ids(filters.withoutKeywords).any { it in keywords }) return DiscoverMoodFit.NONE
    val wantsGenres = !filters.withGenres.isNullOrBlank()
    val genresFit = filters.withGenres.orEmpty().split(',').all { any -> any.isBlank() || ids(any).any { discoverCanonicalGenre(it) in own } }
    val subjects = ids(filters.withKeywords)
    return when {
        !genresFit -> DiscoverMoodFit.NONE
        subjects.isEmpty() || subjects.any { it in keywords } -> DiscoverMoodFit.CLOSE
        wantsGenres -> DiscoverMoodFit.LOOSE
        else -> DiscoverMoodFit.NONE
    }
}

data class DiscoverListPick(val pick: DiscoverPick, val minutes: Int?, val close: Boolean, val score: Double)

/** What looking at a few titles gave: how many TMDB could answer for, and which of them fit. */
class DiscoverListLook(val answered: Int, val fitting: List<DiscoverListPick>)

/** Goes through the titles a few at a time, only until there are three to show, and on from there for three more. */
class DiscoverListSearch<T>(titles: List<T>, private val look: suspend (List<T>) -> DiscoverListLook) {
    private val waiting = ArrayDeque(titles)
    private val spare = ArrayList<DiscoverListPick>()
    private var looked = 0
    private var answered = 0

    /** No title could be looked up at all, so nothing found says nothing about the lists. */
    val failed: Boolean get() = looked > 0 && answered == 0
    val hasMore: Boolean get() = waiting.isNotEmpty() || spare.isNotEmpty()

    private fun enough() = spare.count { it.close } >= DISCOVER_PICKS_SHOWN || (spare.size >= DISCOVER_PICKS_SHOWN && looked >= LOOK_AT_LEAST)

    suspend fun next(): List<DiscoverListPick> {
        while (waiting.isNotEmpty() && !enough()) {
            val some = List(minOf(BATCH, waiting.size)) { waiting.removeFirst() }
            val found = look(some)
            looked += some.size
            answered += found.answered
            spare += found.fitting
            // Without a connection the rest would fail as well.
            if (failed) break
        }
        val best = spare.sortedWith(compareByDescending<DiscoverListPick> { it.close }.thenByDescending { it.score }).take(DISCOVER_PICKS_SHOWN)
        spare -= best.toSet()
        return best
    }
}

private fun LibraryEntry.allIds(): List<String> = listOfNotNull(id, imdbId, tmdbId?.let { "tmdb:$it" })

/** Finished, dropped and Not for me titles are left out; what is only started stays. */
internal fun discoverListCandidates(
    entries: List<LibraryEntry>,
    doneLists: Set<String>,
    watchedIds: Set<String>,
    notForMeIds: Set<String>,
    notForMeNames: Set<String>
): List<LibraryEntry> = entries
    .filterNot { entry ->
        entry.listKeys.any(doneLists::contains) || discoverNormalizedName(entry.name) in notForMeNames ||
            entry.allIds().any { it in watchedIds || it in notForMeIds }
    }
    .distinctBy { it.imdbId ?: it.id }

/** Finds something to watch among the titles on the profile's own lists. */
class DiscoverListPicker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    private val watchProgress: WatchProgressRepository,
    private val watchedSeries: WatchedSeriesStateHolder,
    private val store: DiscoverStore,
    private val facts: DiscoverTasteRepository,
    private val tmdb: TmdbService,
    private val finder: DiscoverPicksFinder
) {
    /** Null when there is nothing on the lists to choose from. */
    suspend fun search(time: DiscoverSpareTime, mood: DiscoverMood?, family: Boolean): DiscoverListSearch<LibraryEntry>? = withContext(Dispatchers.Default) {
        val profile = store.current()
        val notForMe = profile.ratings.values.filter { it.rating == DiscoverRating.NOT_FOR_ME }.map { it.title }
        val done = setOf(TrackingListStatus.COMPLETED, TrackingListStatus.DROPPED)
        val titles = discoverListCandidates(
            entries = library.libraryItems.first(),
            doneLists = library.listTabs.first().filter { it.status in done }.map { it.key }.toSet(),
            watchedIds = watchProgress.observeWatchedMovieIds().first() + watchedSeries.fullyWatchedSeriesIds.value,
            notForMeIds = notForMe.map { it.id }.toSet(),
            notForMeNames = notForMe.map { discoverNormalizedName(it.name) }.toSet()
        ).filterNot { watchProgress.isDroppedShow(it.id) }
        if (titles.isEmpty()) return@withContext null
        val slice = mood?.let { DiscoverAnswers(mood = it).slice() }
        val limit = discoverRowLimit(ratingLimitGateOrNull(context), family)
        val genresOut = profile.settings.leaveOutGenres.map(::discoverCanonicalGenre).toSet()
        val languagesOut = discoverLeaveOutLanguageCodes(profile.settings.leaveOutLanguages)
        val today = LocalDate.now().toString()
        DiscoverListSearch(titles.shuffled()) { some ->
            val asked = some.associateBy { entry -> entry.tmdbId?.let { "tmdb:$it" } ?: entry.imdbId ?: entry.id }
            val known = facts.fill(asked.map { (id, entry) -> id to entry.isSeries }, System.currentTimeMillis(), kind = FACTS_FILE)
            val fitting = known.mapNotNull { (id, title) ->
                val entry = asked.getValue(id)
                if (!discoverFitsTime(title.runtime, time) || title.language in languagesOut || title.genres.any { it in genresOut }) return@mapNotNull null
                if (title.released != null && title.released > today) return@mapNotNull null
                val fit = if (slice == null) DiscoverMoodFit.CLOSE
                else discoverMoodFit(if (entry.isSeries) slice.tv else slice.movie, title.genres, title.keywords.map { it.id }.toSet())
                if (fit == DiscoverMoodFit.NONE) return@mapNotNull null
                val tmdbId = tmdb.ensureTmdbId(id, if (entry.isSeries) "tv" else "movie")?.toIntOrNull() ?: return@mapNotNull null
                val pick = DiscoverPick(
                    tmdbId = tmdbId, tv = entry.isSeries, name = title.name ?: entry.name, poster = title.poster ?: entry.poster,
                    backdrop = title.backdrop ?: entry.background, overview = title.overview ?: entry.description,
                    released = title.released, rating = title.rating, votes = title.votes, genres = title.genres, language = title.language
                )
                // A title that uses the time there is goes before a much shorter one.
                val used = ((title.runtime ?: 0) / (time.minutes?.toDouble() ?: EVENING_MINUTES)).coerceAtMost(1.0)
                val taste = discoverFit(pick.key, pick.genres, pick.language, finder.pool()) + (pick.rating ?: 0f) / 10.0
                DiscoverListPick(pick, title.runtime, fit == DiscoverMoodFit.CLOSE, taste + used + Random.nextDouble() * SHUFFLE)
            }
            DiscoverListLook(known.size, discoverKeepFitting(limit, fitting) { "tmdb:${it.pick.tmdbId}" to if (it.pick.tv) "series" else "movie" })
        }
    }
}

private val LibraryEntry.isSeries: Boolean get() = type.trim().lowercase() != "movie"
