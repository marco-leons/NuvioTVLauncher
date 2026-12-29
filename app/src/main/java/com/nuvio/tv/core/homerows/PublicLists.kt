package com.nuvio.tv.core.homerows

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.tmdb.TmdbCollectionSourceResolver
import com.nuvio.tv.core.trakt.TraktPublicListSearchResult
import com.nuvio.tv.core.trakt.TraktPublicListSourceResolver
import com.nuvio.tv.core.util.withAppLocale
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject
import javax.inject.Singleton

private const val SERIES_AT_ONCE = 4
private const val TMDB_POSTER = "https://image.tmdb.org/t/p/w342"

/** The sites whose public lists can be searched. TMDB has no search for lists: those open by their link. */
enum class PublicListSite(val label: String) { MDBLIST("MDBList"), TRAKT("Trakt") }

/** A list or a film series to pick in Add Row, and the row it becomes. */
data class PublicListCard(val row: HomeListRow, val line: String, val pictures: List<String>)

/** Finds public lists and film series, none of which need an account. */
@Singleton
class PublicLists @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mdbList: Lazy<MdbListPublic>,
    private val trakt: Lazy<TraktPublicListSourceResolver>,
    private val tmdb: Lazy<TmdbCollectionSourceResolver>
) {
    /** Lists for [query], or the popular ones when it is empty. A site that doesn't answer is left out unless it is the only one. */
    suspend fun find(query: String, site: PublicListSite?): List<PublicListCard> = coroutineScope {
        val answers = PublicListSite.entries.filter { site == null || it == site }
            .map { from -> async { attempt { if (from == PublicListSite.MDBLIST) onMdbList(query) else onTrakt(query) } } }.awaitAll()
        if (answers.all { it.isFailure }) answers.first().getOrThrow()
        val lists = answers.map { it.getOrDefault(emptyList()) }
        // The sites take turns, so neither fills the first screen.
        com.nuvio.tv.core.discover.interleavedOnce(lists) { it.row.sourceKey }
    }

    private suspend fun onMdbList(query: String): List<PublicListCard> =
        (if (query.isBlank()) mdbList.get().popular() else mdbList.get().search(query)).map { list ->
            PublicListCard(
                HomeListRow(name = list.name.take(HOME_ROW_NAME_LIMIT), kind = HomeListKind.MDBLIST, owner = list.owner, slug = list.slug),
                listOfNotNull(PublicListSite.MDBLIST.label, list.ownerName, list.count?.let(::items)).joinToString(SEPARATOR),
                list.posters
            )
        }.filter { it.row.usable() }

    private suspend fun onTrakt(query: String): List<PublicListCard> {
        val found = if (query.isBlank()) trakt.get().trendingPublicLists() + trakt.get().popularPublicLists() else trakt.get().searchPublicLists(query)
        return found.distinctBy { it.traktListId }.map(::traktCard).filter { it.row.usable() }
    }

    private fun traktCard(list: TraktPublicListSearchResult) = PublicListCard(
        HomeListRow(name = list.title.take(HOME_ROW_NAME_LIMIT), kind = HomeListKind.TRAKT, listId = list.traktListId),
        listOf(PublicListSite.TRAKT.label, list.subtitle).joinToString(SEPARATOR),
        listOfNotNull(list.coverImageUrl)
    )

    /** The list a pasted address leads to, or null when it isn't one that opens for everyone. */
    suspend fun fromLink(text: String): PublicListCard? {
        val link = parsePublicListLink(text) ?: return null
        return attempt {
            when (link.kind) {
                HomeListKind.MDBLIST -> {
                    if (mdbList.get().titles(link.owner, link.slug, 0, 1).isEmpty()) return@attempt null
                    val name = link.slug.replace('-', ' ').replaceFirstChar { it.titlecase() }
                    PublicListCard(link.copy(name = name.take(HOME_ROW_NAME_LIMIT)), listOf(PublicListSite.MDBLIST.label, link.owner).joinToString(SEPARATOR), emptyList())
                }
                HomeListKind.TRAKT -> trakt.get().listImportMetadata(text).let { list ->
                    val id = list.traktListId ?: return@attempt null
                    PublicListCard(link.copy(name = (list.title ?: PublicListSite.TRAKT.label).take(HOME_ROW_NAME_LIMIT), listId = id), PublicListSite.TRAKT.label, listOfNotNull(list.coverImageUrl))
                }
                HomeListKind.TMDB_LIST -> tmdb.get().listImportMetadata(link.listId.toInt()).let { list ->
                    PublicListCard(link.copy(name = (list.title ?: TMDB).take(HOME_ROW_NAME_LIMIT)), TMDB, emptyList())
                }
                HomeListKind.TMDB_COLLECTION -> series(link.listId.toInt())
                HomeListKind.FILTER, HomeListKind.COMBINED -> null
            }
        }.getOrNull()
    }

    /** Film series for [query], or well-known ones when it is empty. */
    suspend fun filmSeries(query: String): List<PublicListCard> {
        if (query.isNotBlank()) return tmdb.get().searchCollections(query).mapNotNull { found ->
            val name = found.name?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            seriesCard(found.id, name, found.posterPath?.let { TMDB_POSTER + it })
        }
        val gate = Semaphore(SERIES_AT_ONCE)
        return coroutineScope {
            KNOWN_SERIES.map { id -> async { gate.withPermit { attempt { series(id) } } } }.awaitAll()
        }.also { answers -> if (answers.all { it.isFailure }) answers.first().getOrThrow() }.mapNotNull { it.getOrNull() }
    }

    private suspend fun series(id: Int): PublicListCard? =
        tmdb.get().collectionImportMetadata(id).let { found -> found.title?.let { seriesCard(id, it, found.coverImageUrl) } }

    private fun seriesCard(id: Int, name: String, poster: String?) = PublicListCard(
        HomeListRow(name = name.take(HOME_ROW_NAME_LIMIT), kind = HomeListKind.TMDB_COLLECTION, listId = id.toLong()),
        context.withAppLocale().getString(R.string.add_row_film_series),
        listOfNotNull(poster)
    )

    private fun items(count: Int) = context.withAppLocale().getString(R.string.collections_editor_trakt_items_count, count)

    private suspend fun <T> attempt(work: suspend () -> T): Result<T> = try {
        Result.success(work())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private companion object {
        const val SEPARATOR = " · "
        const val TMDB = "TMDB"

        /** TMDB's numbers of film series most people know, shown before anything is searched. */
        val KNOWN_SERIES = listOf(
            1241, 86311, 10, 119, 645, 9485, 328, 87359, 10194, 2150, 263, 404609, 131635, 295, 2344, 84, 8091, 86066, 264, 121938, 8354, 173710, 1575, 528
        )
    }
}

private val MDBLIST_LINK = Regex("""mdblist\.com/lists/([^/?#\s]+)/([^/?#\s]+)""", RegexOption.IGNORE_CASE)
private val TRAKT_LINK = Regex("""trakt\.tv/(?:users/[^/\s]+/)?lists/[^/?#\s]+""", RegexOption.IGNORE_CASE)
private val TMDB_LINK = Regex("""themoviedb\.org/(list|collection)/(\d{1,9})""", RegexOption.IGNORE_CASE)

/** What a pasted address points at, still without a name; Trakt's number is looked up afterwards. */
internal fun parsePublicListLink(text: String): HomeListRow? {
    MDBLIST_LINK.find(text)?.destructured?.let { (owner, slug) ->
        return HomeListRow(name = slug.take(HOME_ROW_NAME_LIMIT), kind = HomeListKind.MDBLIST, owner = owner, slug = slug).takeIf { it.usable() }
    }
    TMDB_LINK.find(text)?.destructured?.let { (kind, id) ->
        val list = kind.equals("list", ignoreCase = true)
        return HomeListRow(name = "TMDB", kind = if (list) HomeListKind.TMDB_LIST else HomeListKind.TMDB_COLLECTION, listId = id.toLong()).takeIf { it.usable() }
    }
    return if (TRAKT_LINK.containsMatchIn(text)) HomeListRow(name = "Trakt", kind = HomeListKind.TRAKT) else null
}
