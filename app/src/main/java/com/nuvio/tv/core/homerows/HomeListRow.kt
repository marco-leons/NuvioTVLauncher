package com.nuvio.tv.core.homerows

import com.nuvio.tv.core.anime.AnimeRow
import com.nuvio.tv.core.discover.DiscoverSlices
import com.nuvio.tv.core.letterboxd.isLetterboxdName
import com.nuvio.tv.domain.model.TmdbCollectionFilters
import com.nuvio.tv.domain.model.TmdbCollectionMediaType
import com.nuvio.tv.domain.model.TmdbCollectionSort
import com.nuvio.tv.domain.model.TmdbCollectionSource
import com.nuvio.tv.domain.model.TmdbCollectionSourceType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

internal const val HOME_ROW_NAME_LIMIT = 80
private const val SLUG_LIMIT = 200
private const val RAW_LIMIT = 16_000
private const val MOST_VOTES_ASKED = 1_000_000

/** The most lists one row can hold. */
internal const val HOME_ROW_PARTS_MAX = 8

/** The most films a [HomeListKind.FILMS] row holds: they are kept in the row itself. */
internal const val HOME_ROW_FILMS_MAX = 1_500
private const val FIRST_YEAR = 1880
private const val LAST_YEAR = 2200
private const val MOST_VOTES_TV = 50
private const val MOST_VOTES_MOVIE = 200
private const val FEWEST_VOTES = 5

/** Where a row someone added from Add Row gets its titles. */
@Serializable
enum class HomeListKind { MDBLIST, TRAKT, TMDB_LIST, TMDB_COLLECTION, FILTER, COMBINED, ANIME, LETTERBOXD, FILMS }

/** What a row of the viewer's own filters shows. */
@Serializable
enum class HomeRowShow { ALL, MOVIES, SHOWS }

@Serializable
enum class HomeRowSort { POPULAR, RATING, NEWEST }

/** The filters of Make Your Own. [genre] is the id of a genre in [DiscoverSlices]; [service] is TMDB's number of a streaming service. */
@Serializable
data class HomeRowFilter(
    val show: HomeRowShow = HomeRowShow.ALL,
    val genre: String? = null,
    val service: Int? = null,
    val region: String? = null,
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val minRating: Int? = null,
    val language: String? = null,
    val sort: HomeRowSort = HomeRowSort.POPULAR,
    /** Genres and services besides the first one. A title fits any of the genres, or with [allGenres] every one of them. */
    val moreGenres: List<String> = emptyList(),
    val allGenres: Boolean = false,
    val moreServices: List<Int> = emptyList(),
    /** Where it was made, as an ISO code. */
    val country: String? = null,
    val minVotes: Int? = null
) {
    val genres: List<String> get() = listOfNotNull(genre) + moreGenres
    val services: List<Int> get() = listOfNotNull(service) + moreServices

    fun withGenres(ids: List<String>) = copy(genre = ids.firstOrNull(), moreGenres = ids.drop(1), allGenres = allGenres && ids.size > 1)
    fun withServices(ids: List<Int>) = copy(service = ids.firstOrNull(), moreServices = ids.drop(1))
}

/** One row added to Home from a public list, a film series or the viewer's own filters. */
@Serializable
data class HomeListRow(
    val id: String = "",
    val name: String,
    val kind: HomeListKind,
    /** MDBList: whose list it is, and its name in the address. Letterboxd: whose diary. AniList: which row ([AnimeRow]). */
    val owner: String = "",
    val slug: String = "",
    /** Trakt's or TMDB's number of the list or the film series. */
    val listId: Long = 0L,
    val filter: HomeRowFilter? = null,
    val addedAt: Long = 0L,
    /** Null keeps the list's own order. */
    val shuffle: HomeRowShuffle? = null,
    /** The lists of a [HomeListKind.COMBINED] row, each as it was before. */
    val parts: List<HomeListRow> = emptyList(),
    /** The TMDB ids of a [HomeListKind.FILMS] row. */
    val films: List<Int> = emptyList()
) {
    /** The same for two rows that show the same thing, whatever they are called. */
    val sourceKey: String
        get() = when (kind) {
            HomeListKind.MDBLIST -> "$kind:${owner.lowercase()}/${slug.lowercase()}"
            HomeListKind.FILTER -> "$kind:$filter"
            HomeListKind.COMBINED -> parts.joinToString("+", "$kind:") { it.sourceKey }
            HomeListKind.ANIME, HomeListKind.LETTERBOXD -> "$kind:${owner.lowercase()}"
            HomeListKind.FILMS -> "$kind:${films.size}:${films.hashCode()}"
            HomeListKind.TRAKT, HomeListKind.TMDB_LIST, HomeListKind.TMDB_COLLECTION -> "$kind:$listId"
        }
}

private const val FOLDER_LIST = "mdblist"

/** The catalog id of an MDBList list inside a collection's folder, where no kept row stands for it. */
internal fun folderListId(owner: String, slug: String, name: String): String = "$FOLDER_LIST/$owner/$slug/$name"

/** The list a [folderListId] names, or null for any other id. */
internal fun folderList(catalogId: String): HomeListRow? {
    val parts = catalogId.split("/", limit = 4)
    if (parts.size < 4 || parts[0] != FOLDER_LIST) return null
    return HomeListRow(name = parts[3].take(HOME_ROW_NAME_LIMIT), kind = HomeListKind.MDBLIST, owner = parts[1], slug = parts[2]).takeIf { it.usable() }
}

private val rowJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }
private val SLUG = Regex("[A-Za-z0-9_.~-]+")
private val ROW_ID = Regex("[A-Za-z0-9-]{1,40}")
private val REGION = Regex("[A-Z]{2}")
private val LANGUAGE = Regex("[a-z]{2}")

internal fun encodeHomeListRow(row: HomeListRow): String = rowJson.encodeToString(row)

/** Null for anything that isn't a row this version can show: it may come from another device or from a shared setup. */
internal fun decodeHomeListRow(raw: String): HomeListRow? {
    if (raw.length > RAW_LIMIT) return null
    val row = runCatching { rowJson.decodeFromString<HomeListRow>(raw) }.getOrNull() ?: return null
    return row.takeIf { it.usable() }
}

/** Whether the row isn't too long to be read back. */
internal fun HomeListRow.fits(): Boolean = encodeHomeListRow(this).length <= RAW_LIMIT

internal fun HomeListRow.usable(): Boolean {
    if (name.isBlank() || name.length > HOME_ROW_NAME_LIMIT || id.isNotEmpty() && !ROW_ID.matches(id)) return false
    return when (kind) {
        HomeListKind.MDBLIST -> listOf(owner, slug).all { it.length <= SLUG_LIMIT && SLUG.matches(it) && it.any(Char::isLetterOrDigit) }
        HomeListKind.TRAKT -> listId > 0
        HomeListKind.TMDB_LIST, HomeListKind.TMDB_COLLECTION -> listId in 1..Int.MAX_VALUE
        HomeListKind.FILTER -> filter?.usable() == true
        HomeListKind.ANIME -> AnimeRow.of(owner) != null
        HomeListKind.LETTERBOXD -> isLetterboxdName(owner)
        HomeListKind.FILMS -> films.size in 1..HOME_ROW_FILMS_MAX && films.all { it > 0 }
        HomeListKind.COMBINED -> parts.size in 2..HOME_ROW_PARTS_MAX && parts.all { it.kind != HomeListKind.COMBINED && it.usable() }
    }
}

private fun HomeRowFilter.usable(): Boolean {
    val years = FIRST_YEAR..LAST_YEAR
    return genres.all { DiscoverSlices.byId(it) != null } &&
        services.all { it > 0 } &&
        (region == null || REGION.matches(region)) &&
        (country == null || REGION.matches(country)) &&
        (minVotes == null || minVotes in 1..MOST_VOTES_ASKED) &&
        (language == null || LANGUAGE.matches(language)) &&
        (yearFrom == null || yearFrom in years) && (yearTo == null || yearTo in years) &&
        (minRating == null || minRating in 1..9)
}

/** TMDB's ids of the genres for films or for series: null for a genre that has none there. */
private fun HomeRowFilter.genreIds(movies: Boolean): List<String?> =
    genres.mapNotNull(DiscoverSlices::byId).map { slice -> (if (movies) slice.movie else slice.tv)?.withGenres }

/** Whether the genres have films, or series: TMDB has no series genre for a few of them. */
internal fun HomeRowFilter.offers(type: TmdbCollectionMediaType): Boolean {
    val movies = type == TmdbCollectionMediaType.MOVIE
    val asked = show == HomeRowShow.ALL || show == (if (movies) HomeRowShow.MOVIES else HomeRowShow.SHOWS)
    val ids = genreIds(movies)
    return asked && (ids.isEmpty() || if (allGenres) ids.none { it == null } else ids.any { it != null })
}

/** As TMDB reads it: a line between ids means any of them, a comma all of them. The two can't be mixed, so with all a genre counts by its first id. */
private fun HomeRowFilter.askedGenres(movies: Boolean): String? {
    val ids = genreIds(movies).filterNotNull()
    return if (allGenres) ids.map { it.substringBefore('|') }.distinct().joinToString(",").ifEmpty { null }
    else ids.flatMap { it.split('|') }.distinct().joinToString("|").ifEmpty { null }
}

/** What TMDB is asked for: one question for films and one for series. */
internal fun HomeRowFilter.sources(title: String, today: LocalDate = LocalDate.now()): List<TmdbCollectionSource> =
    listOf(TmdbCollectionMediaType.MOVIE, TmdbCollectionMediaType.TV).filter(::offers).map { type ->
        val movies = type == TmdbCollectionMediaType.MOVIE
        val newest = sort == HomeRowSort.NEWEST
        val until = yearTo?.let { LocalDate.of(it, 12, 31) }
        TmdbCollectionSource(
            sourceType = TmdbCollectionSourceType.DISCOVER,
            title = title,
            mediaType = type,
            sortBy = when (sort) {
                HomeRowSort.POPULAR -> TmdbCollectionSort.POPULAR_DESC
                HomeRowSort.RATING -> TmdbCollectionSort.VOTE_AVERAGE_DESC
                HomeRowSort.NEWEST -> if (movies) TmdbCollectionSort.RELEASE_DATE_DESC else TmdbCollectionSort.FIRST_AIR_DATE_DESC
            }.value,
            filters = TmdbCollectionFilters(
                withGenres = askedGenres(movies),
                releaseDateGte = yearFrom?.let { LocalDate.of(it, 1, 1).toString() },
                releaseDateLte = (if (newest) minOf(until ?: today, today) else until)?.toString(),
                voteAverageGte = minRating?.toDouble(),
                // A title only a handful of people rated says nothing about how good it is.
                voteCountGte = minVotes ?: when {
                    sort == HomeRowSort.RATING || minRating != null -> if (movies) MOST_VOTES_MOVIE else MOST_VOTES_TV
                    newest -> FEWEST_VOTES
                    else -> null
                },
                withOriginalLanguage = language,
                withOriginCountry = country,
                watchRegion = region.takeIf { services.isNotEmpty() },
                withWatchProviders = services.joinToString("|").ifEmpty { null }
            )
        )
    }
