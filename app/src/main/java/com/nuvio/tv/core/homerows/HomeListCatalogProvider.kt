package com.nuvio.tv.core.homerows

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.anime.AnimeRow
import com.nuvio.tv.core.anime.AnimeTitles
import com.nuvio.tv.core.catalog.BuiltInCatalogProvider
import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.core.discover.DiscoverArtwork
import com.nuvio.tv.core.discover.DiscoverFolderSupport
import com.nuvio.tv.core.discover.ask.keepAllowed
import com.nuvio.tv.core.discover.interleavedOnce
import com.nuvio.tv.core.letterboxd.LetterboxdDiary
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.ratinglimit.RatingLimitGate
import com.nuvio.tv.core.tmdb.TmdbCollectionSourceResolver
import com.nuvio.tv.core.trakt.TraktPublicListSourceResolver
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonCatalogCollectionSource
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogExtra
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.TmdbCollectionMediaType
import com.nuvio.tv.domain.model.TmdbCollectionSort
import com.nuvio.tv.domain.model.TmdbCollectionSource
import com.nuvio.tv.domain.model.TmdbCollectionSourceType
import com.nuvio.tv.domain.model.TraktCollectionSource
import dagger.Binds
import dagger.Lazy
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

internal const val HOME_LIST_PAGE = 20

/** Titles of one page of a row, and whether there is another. */
data class HomeListPage(val items: List<MetaPreview>, val hasMore: Boolean)

/** Rows from public lists, film series and the viewer's own filters. Nothing is loaded until a row has been added. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Singleton
class HomeListCatalogProvider @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val store: HomeListRowsStore,
    private val mdbList: Lazy<MdbListPublic>,
    private val tmdb: Lazy<TmdbCollectionSourceResolver>,
    private val trakt: Lazy<TraktPublicListSourceResolver>,
    private val artwork: Lazy<DiscoverArtwork>,
    private val folderSupport: Lazy<DiscoverFolderSupport>,
    private val limits: Lazy<RatingLimitGate>,
    private val anime: Lazy<AnimeTitles>,
    private val letterboxd: Lazy<LetterboxdDiary>
) : BuiltInCatalogProvider {
    private val shuffled = ShuffledRows()
    private val combined = CombinedRows()

    @Volatile
    private var rowKeys: List<String> = emptyList()

    override val addons: Flow<List<Addon>> = store.rows.map { rows ->
        rowKeys = rows.map { homeListRowKey(it.id) }
        addonFor(rows)
    }

    override val defaultFirstKeys: List<String>
        get() = rowKeys

    /** Shuffled rows get a new order on another day, and a row that was combined or taken apart other titles. */
    override val rowChanges: Flow<Unit> = flow {
        var before: Map<String, Any?>? = null
        store.rows.flatMapLatest { rows ->
            homeRowDays(rows.mapNotNullTo(HashSet()) { it.shuffle }).map { today ->
                rows.associate { it.id to listOf(it.sourceKey, it.shuffle?.since(today)) }
            }
        }.collect { now ->
            // A row that was only added or taken off is loaded or dropped by Home itself.
            if (before?.any { (id, was) -> id in now && now[id] != was } == true) emit(Unit)
            before = now
        }
    }

    override fun handles(baseUrl: String?): Boolean = baseUrl == BASE_URL

    override fun ownsAddon(addonId: String?): Boolean = addonId == ADDON_ID

    override fun folderAddon(source: AddonCatalogCollectionSource): Addon? {
        val list = source.takeIf { it.addonId == ADDON_ID }?.let { folderList(it.catalogId) } ?: return null
        return addon(
            CatalogDescriptor(
                type = ContentType.fromString(source.type), rawType = source.type, id = source.catalogId, name = list.name,
                extra = listOf(CatalogExtra("skip")), pageSize = HOME_LIST_PAGE
            )
        )
    }

    private fun addonFor(rows: List<HomeListRow>): List<Addon> {
        if (rows.isEmpty()) return emptyList()
        return listOf(addon(*rows.map {
            CatalogDescriptor(type = ContentType.UNKNOWN, rawType = ROW_TYPE, id = it.id, name = it.name, showInHome = true)
        }.toTypedArray()))
    }

    private fun addon(vararg catalogs: CatalogDescriptor) = Addon(
        id = ADDON_ID,
        name = appContext.withAppLocale().getString(R.string.add_row_own_rows),
        version = "1",
        description = null,
        logo = null,
        baseUrl = BASE_URL,
        catalogs = catalogs.toList(),
        types = listOf(ContentType.MOVIE, ContentType.SERIES),
        resources = listOf(AddonResource(name = "catalog", types = emptyList(), idPrefixes = null))
    )

    override suspend fun catalog(
        addonBaseUrl: String,
        addonId: String,
        addonName: String,
        catalogId: String,
        catalogName: String,
        type: String,
        skip: Int,
        extraArgs: Map<String, String>,
        posterPattern: String
    ): CatalogRow {
        val page = skip / HOME_LIST_PAGE + 1
        val found = (folderList(catalogId) ?: store.row(catalogId))?.let { load(it, page) } ?: HomeListPage(emptyList(), hasMore = false)
        return CatalogRow(
            addonId = addonId,
            addonName = addonName,
            addonBaseUrl = addonBaseUrl,
            catalogId = catalogId,
            catalogName = catalogName,
            type = ContentType.UNKNOWN,
            rawType = ROW_TYPE,
            items = artwork.get().withPattern(found.items, posterPattern),
            hasMore = found.hasMore,
            currentPage = page - 1,
            supportsSkip = true,
            skipStep = HOME_LIST_PAGE,
            nextSkip = page * HOME_LIST_PAGE
        )
    }

    /** One page of [row]'s titles, also for a row that isn't kept yet (Add Row's preview). Fails when its list can't be reached. */
    suspend fun load(row: HomeListRow, page: Int = 1): HomeListPage {
        val order = row.shuffle?.seed(row.sourceKey) ?: return inOrder(row, page)
        return shuffled.page(row.sourceKey, order, page) { inOrder(row, it) }
    }

    private suspend fun inOrder(row: HomeListRow, page: Int): HomeListPage {
        val found = when (row.kind) {
            HomeListKind.MDBLIST -> mdbListPage(row, page)
            HomeListKind.TRAKT -> together(
                TmdbCollectionMediaType.entries.map { trakt.get().resolve(TraktCollectionSource(row.name, row.listId, it), page) }
            )
            HomeListKind.TMDB_LIST -> together(listOf(tmdb.get().resolve(listSource(row, TmdbCollectionSourceType.LIST), page)))
            HomeListKind.TMDB_COLLECTION ->
                if (page > 1) HomeListPage(emptyList(), hasMore = false)
                else together(listOf(tmdb.get().resolve(listSource(row, TmdbCollectionSourceType.COLLECTION)))).inReleaseOrder()
            HomeListKind.ANIME -> AnimeRow.of(row.owner)?.let { anime.get().page(it, page) }?.let { (titles, more) ->
                HomeListPage(titled(row.name, titles), more)
            } ?: HomeListPage(emptyList(), hasMore = false)
            HomeListKind.LETTERBOXD ->
                if (page > 1) HomeListPage(emptyList(), hasMore = false)
                else HomeListPage(letterboxd.get().watched(row.owner).chunked(HOME_LIST_PAGE).flatMap { titled(row.name, it) }, hasMore = false)
            HomeListKind.FILMS -> HomeListPage(
                titled(row.name, row.films.drop((page - 1) * HOME_LIST_PAGE).take(HOME_LIST_PAGE).map { MdbListTitle(it, series = false) }),
                hasMore = page * HOME_LIST_PAGE < row.films.size
            )
            HomeListKind.COMBINED -> return combined.page(row, page) { part -> load(part, page) }
            HomeListKind.FILTER -> filterPage(row.filter ?: HomeRowFilter(), row.name, page)
        }
        return found.copy(items = limits.get().keepAllowed(found.items) { it.id to it.apiType })
    }

    private suspend fun filterPage(filter: HomeRowFilter, name: String, page: Int): HomeListPage {
        val found = together(filter.sources(name).map { tmdb.get().resolve(it, page) })
        val ordered = when (filter.sort) {
            HomeRowSort.POPULAR -> found.items
            HomeRowSort.RATING -> found.items.sortedByDescending { it.imdbRating ?: 0f }
            HomeRowSort.NEWEST -> found.items.sortedByDescending { it.released.orEmpty() }
        }
        return found.copy(items = folderSupport.get().withoutSeen(ordered))
    }

    private suspend fun mdbListPage(row: HomeListRow, page: Int): HomeListPage {
        val wanted = mdbList.get().titles(row.owner, row.slug, offset = (page - 1) * HOME_LIST_PAGE, limit = HOME_LIST_PAGE)
        return HomeListPage(titled(row.name, wanted), hasMore = wanted.size == HOME_LIST_PAGE)
    }

    /** What TMDB knows about at most a page of [wanted], in their order. A title it doesn't have is left out. */
    private suspend fun titled(name: String, wanted: List<MdbListTitle>): List<MetaPreview> {
        if (wanted.isEmpty()) return emptyList()
        val (series, movies) = wanted.partition { it.series }
        val found = together(
            listOf(movies to TmdbCollectionMediaType.MOVIE, series to TmdbCollectionMediaType.TV).filter { it.first.isNotEmpty() }.map { (titles, type) ->
                tmdb.get().resolve(
                    TmdbCollectionSource(
                        sourceType = TmdbCollectionSourceType.LIST,
                        title = name,
                        mediaType = type,
                        sortBy = TmdbCollectionSort.ORIGINAL.value,
                        ids = titles.map { it.tmdbId }
                    )
                )
            }
        ).items.associateBy { it.id to (it.type == ContentType.SERIES) }
        return wanted.mapNotNull { found["tmdb:${it.tmdbId}" to it.series] }
    }

    private fun listSource(row: HomeListRow, type: TmdbCollectionSourceType) = TmdbCollectionSource(
        sourceType = type,
        title = row.name,
        tmdbId = row.listId.toInt(),
        sortBy = TmdbCollectionSort.ORIGINAL.value
    )

    /** A film series is shown in the order it came out, and what has no date yet last. */
    private fun HomeListPage.inReleaseOrder() = copy(items = items.sortedBy { it.released ?: LocalDate.MAX.toString() })

    /** The answers taking turns. One side failing leaves the other; all of them failing is a failure. */
    private suspend fun together(answers: List<Flow<NetworkResult<CatalogRow>>>): HomeListPage = coroutineScope {
        val results = answers.map { answer -> async { answer.first { it !is NetworkResult.Loading } } }.awaitAll()
        val rows = results.mapNotNull { (it as? NetworkResult.Success)?.data }
        if (rows.isEmpty() && results.isNotEmpty()) throw IOException((results.first() as? NetworkResult.Error)?.message.orEmpty())
        HomeListPage(interleavedOnce(rows.map { it.items }) { it.id to it.apiType }, hasMore = rows.any { it.hasMore })
    }

    companion object {
        const val BASE_URL = BuiltInCatalogs.BASE_PREFIX + "lists"
        const val ADDON_ID = "builtin.lists"
        const val ROW_TYPE = "discover"
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class HomeListCatalogModule {
    @Binds
    @IntoSet
    abstract fun provider(provider: HomeListCatalogProvider): BuiltInCatalogProvider
}
