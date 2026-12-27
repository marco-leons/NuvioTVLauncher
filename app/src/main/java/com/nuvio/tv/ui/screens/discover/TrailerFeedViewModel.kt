package com.nuvio.tv.ui.screens.discover

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import com.nuvio.tv.core.ratinglimit.RatedTitle
import com.nuvio.tv.core.ratinglimit.withinAgeLimit
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.trailer.TrailerPlaybackSource
import com.nuvio.tv.data.trailer.TrailerService
import com.nuvio.tv.launcher.ExperimentalSwitch
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

val TRAILER_FEED = ExperimentalSwitch("video_trailer_feed", R.string.video_trailers, R.string.video_trailers_sub)

/** A film or series whose trailer comes by. */
data class TrailerTitle(val tmdbId: Int, val tv: Boolean, val name: String, val year: String, val about: String) {
    val id: String get() = "tmdb:$tmdbId"
    val type: String get() = if (tv) "series" else "movie"
}

/** [source] null: still looking for a trailer, or [over] when there are no more. */
data class TrailerFeedState(val title: TrailerTitle? = null, val source: TrailerPlaybackSource? = null, val over: Boolean = false)

@HiltViewModel
class TrailerFeedViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val tmdb: TmdbApi,
    private val trailers: TrailerService
) : ViewModel() {
    private val _state = MutableStateFlow(TrailerFeedState())
    val state = _state.asStateFlow()
    private val feed = TrailerFeed(
        page = { page -> trending(page) },
        look = { trailers.getTrailerPlaybackSourceFromTmdbId(it.tmdbId.toString(), it.type, it.name, it.year) }
    )
    private var job: Job? = null
    private var ahead: Job? = null

    init { go(1) }

    /** The next trailer (1) or the one before (-1). */
    fun go(step: Int) {
        job?.cancel()
        if (step < 0) ahead?.cancel() // Down waits for the one being looked up, which is the one it wants.
        job = viewModelScope.launch {
            _state.value = _state.value.copy(source = null, over = false)
            val found = feed.go(step)
            _state.value = if (found == null) TrailerFeedState(over = true) else TrailerFeedState(found.first, found.second)
            // The next one is looked up while this one plays, so Down doesn't wait.
            ahead = viewModelScope.launch { feed.lookAhead() }
        }
    }

    private suspend fun trending(page: Int): List<TrailerTitle> =
        tmdb.getTrendingWeek(BuildConfig.TMDB_API_KEY, Locale.getDefault().toLanguageTag(), page).body()?.results.orEmpty()
            .filter { it.mediaType == "movie" || it.mediaType == "tv" }
            .mapNotNull { one ->
                val name = one.title ?: one.name ?: return@mapNotNull null
                TrailerTitle(one.id, one.mediaType == "tv", name, (one.releaseDate ?: one.firstAirDate).orEmpty().take(4), one.overview.orEmpty())
            }
            .withinAgeLimit(context) { RatedTitle(it.id, it.type) }
}

/** The run of trailers: titles from [page] after page, going past the ones that [look] finds no trailer for. */
internal class TrailerFeed(private val page: suspend (Int) -> List<TrailerTitle>, private val look: suspend (TrailerTitle) -> TrailerPlaybackSource?) {
    private val titles = ArrayList<TrailerTitle>()
    private val found = HashMap<String, TrailerPlaybackSource?>()
    private var pages = 0
    private var at = -1
    private val one = Mutex()

    /** The next title with a trailer in that direction. Null at the end; before the first one there is only that one again. */
    suspend fun go(step: Int): Pair<TrailerTitle, TrailerPlaybackSource>? = one.withLock {
        val next = search(at, step) ?: if (step < 0) search(-1, 1) else null
        if (next != null) at = next.first
        next?.second
    }

    suspend fun lookAhead() { one.withLock { search(at, 1) } }

    private suspend fun search(from: Int, step: Int): Pair<Int, Pair<TrailerTitle, TrailerPlaybackSource>>? {
        var i = from + step
        while (i >= 0) {
            val title = titleAt(i) ?: return null
            val source = if (title.id in found) found[title.id] else orNull { look(title) }.also { found[title.id] = it }
            if (source != null) return i to (title to source)
            i += step
        }
        return null
    }

    private suspend fun titleAt(i: Int): TrailerTitle? {
        while (i >= titles.size && pages < MOST_PAGES) {
            val more = orNull { page(pages + 1) } ?: return null
            pages++
            titles += more.filter { new -> titles.none { it.id == new.id } }
        }
        return titles.getOrNull(i)
    }

    private suspend fun <T> orNull(ask: suspend () -> T?): T? = try {
        ask()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val MOST_PAGES = 10
    }
}
