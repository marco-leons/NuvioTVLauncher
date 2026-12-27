package com.nuvio.tv.core.letterboxd

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.homerows.HOME_ROW_FILMS_MAX
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbRecommendationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

private const val AT_ONCE = 5

/** Finds the films of a Letterboxd file on TMDB: the file has their names and years, not their ids. */
@Singleton
class LetterboxdFilms @Inject constructor(private val tmdb: TmdbApi) {
    /** TMDB's ids of [films] in their order, at most as many as a row holds. What isn't found is left out. [onDone] hears how many were looked up. */
    suspend fun find(films: List<LetterboxdFilm>, onDone: (Int) -> Unit = {}): List<Int> {
        val found = ArrayList<Int>()
        var done = 0
        var failed = 0
        films.take(HOME_ROW_FILMS_MAX).chunked(AT_ONCE).forEach { some ->
            val answers = coroutineScope {
                some.map { film ->
                    async {
                        try { Result.success(find(film)) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
                    }
                }.awaitAll()
            }
            failed += answers.count { it.isFailure }
            // A row with half its films gone looks finished, so it is better not made.
            if (failed > AT_ONCE) throw IOException("TMDB doesn't answer")
            answers.mapNotNullTo(found) { it.getOrNull() }
            done += some.size
            onDone(done)
        }
        return found.distinct()
    }

    private suspend fun find(film: LetterboxdFilm): Int? =
        bestFilm(film, search(film.name, film.year)) ?: film.year?.let { bestFilm(film, search(film.name, null)) }

    private suspend fun search(name: String, year: Int?): List<TmdbRecommendationResult> {
        val answer = tmdb.searchMovies(BuildConfig.TMDB_API_KEY, name, year)
        if (!answer.isSuccessful) throw IOException("HTTP ${answer.code()}")
        return answer.body()?.results.orEmpty()
    }
}

/** The one with the same name, or else the first; out by more than a year it is another film. */
internal fun bestFilm(film: LetterboxdFilm, found: List<TmdbRecommendationResult>): Int? {
    val near = found.filter { one ->
        val year = one.releaseDate?.take(4)?.toIntOrNull()
        film.year == null || year == null || abs(year - film.year) <= 1
    }
    val wanted = film.name.plain()
    val same = near.filter { it.title?.plain() == wanted || it.originalTitle?.plain() == wanted }
    return (same.firstOrNull { it.releaseDate?.take(4)?.toIntOrNull() == film.year } ?: same.firstOrNull() ?: near.firstOrNull())?.id
}

private val MARKS = Regex("\\p{M}+")
private val OTHER = Regex("[^\\p{L}\\p{N}]+")

private fun String.plain() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(MARKS, "").lowercase().replace("&", "and").replace(OTHER, "")
