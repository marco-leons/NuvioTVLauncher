package com.nuvio.tv.core.homerows

import com.nuvio.tv.domain.model.AddonCatalogCollectionSource
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.CollectionSource
import com.nuvio.tv.domain.model.TmdbCollectionFilters
import com.nuvio.tv.domain.model.TmdbCollectionMediaType
import com.nuvio.tv.domain.model.TmdbCollectionSort
import com.nuvio.tv.domain.model.TmdbCollectionSource
import com.nuvio.tv.domain.model.TmdbCollectionSourceType
import com.nuvio.tv.domain.model.TraktCollectionSource
import org.json.JSONArray
import org.json.JSONObject

private const val GITHUB = "https://raw.githubusercontent.com/"

/**
 * Collections people made for Nuvio and share. [sharedAs] is a pack's name on nuvio.tv, where its newest version is;
 * [file] is the maker's own public copy. [catalogs]: what the add-on catalogs in it show.
 */
enum class CollectionPack(val title: String, val maker: String, val sharedAs: String, val file: String, val catalogs: String? = null) {
    // The gist takes everything from TMDB and Trakt; the copy in Kaptain's nuvio-assets repository leans on add-ons again.
    KAPTAIN("Kaptain's Mega Collection", "Kaptain", "kaptain-s-mega-collection-v0-4", "https://gist.githubusercontent.com/ImKaptain/c3dd37db5ee2721149687b9fd71c93eb/raw"),
    KOLLECTION(
        "The Kollection", "Kaoxt", "kaoxt-collection", GITHUB + "Kaoxt/The-Kollection/main/nuvio-collections-profile-1-2026-06-20%20(1).json",
        GITHUB + "Kaoxt/The-Kollection/main/runtime/kaoxt-aio-catalogs.json"
    ),
    PERFECT(
        "Nuvio Perfect Collections", "luckynumb3rs", "nuvio-perfect-collections-incl-dynamic-backdrops-2", GITHUB + "luckynumb3rs/stremio-perfect-setup/main/templates/Nuvio-Collections.json",
        GITHUB + "luckynumb3rs/stremio-perfect-setup/main/templates/AIOMetadata-All-Catalogs.json"
    );

    /** The id a collection of this pack has once it is added, so it is known again and never takes the place of one of the viewer's own. */
    fun idOf(original: String): String = "pack_${name.lowercase()}_$original"
}

private const val STREAMING_ADDON = "pw.ers.netflix-catalog"
private const val METADATA_ADDON = "aio-metadata"
private const val JAPANESE = "ja"
private const val ANIMATION = "16"
private const val ENOUGH_VOTES = 200

/** The streaming catalogs' short names, as TMDB's numbers. */
private val SERVICES = mapOf(
    "nfx" to "8", "atp" to "350", "hbm" to "1899", "dnp" to "337", "amp" to "9", "pmp" to "2303|531", "hlu" to "15", "pcp" to "386",
    "dpe" to "520", "cru" to "283", "mub" to "11"
)

private val GENRES = mapOf(
    "Action" to 28, "Adventure" to 12, "Action & Adventure" to 10759, "Animation" to 16, "Comedy" to 35, "Crime" to 80, "Documentary" to 99,
    "Drama" to 18, "Family" to 10751, "Kids" to 10762, "Fantasy" to 14, "History" to 36, "Horror" to 27, "Music" to 10402, "Mystery" to 9648,
    "News" to 10763, "Reality" to 10764, "Romance" to 10749, "Science Fiction" to 878, "Sci-Fi & Fantasy" to 10765, "Soap" to 10766,
    "Talk" to 10767, "Thriller" to 53, "TV Movie" to 10770, "War" to 10752, "War & Politics" to 10768, "Western" to 37
)

/** A pack as nuvio.tv hands it out: its collections, and the add-on settings its maker put with it. */
internal class SharedPack(val collections: String, val settings: List<JSONObject>)

/** Reads nuvio.tv's answer for one pack; null when there are no collections in it. */
internal fun parseSharedPack(answer: String): SharedPack? {
    val item = JSONObject(answer)
    val pack = item.optJSONObject("envelope") ?: item.optString("envelope").ifBlank { null }?.let(::JSONObject) ?: return null
    val collections = pack.optJSONArray("collections") ?: pack.optJSONObject("collection")?.let { JSONArray().put(it) }
    if (collections == null || collections.length() == 0) return null
    val resources = pack.optJSONArray("resources")
    val settings = (0 until (resources?.length() ?: 0)).mapNotNull { resources?.optJSONObject(it)?.optJSONObject("json") }
    return SharedPack(collections.toString(), settings)
}

/** What the catalogs of a pack's add-on settings show, by id and whether they are series; of the same one in two of [settings], the first counts. */
internal class PackCatalogs(settings: List<JSONObject>) {
    private val found = HashMap<Pair<String, Boolean>, JSONObject>()

    init {
        for (one in settings) {
            val list = (one.optJSONObject("config") ?: one).optJSONArray("catalogs") ?: continue
            for (index in 0 until list.length()) {
                val catalog = list.optJSONObject(index) ?: continue
                found.putIfAbsent(catalog.optString("id") to isSeries(catalog.optString("type")), catalog)
            }
        }
    }

    operator fun get(id: String, series: Boolean): JSONObject? = found[id to series] ?: found[id to !series]
}

private fun isSeries(type: String) = type.lowercase() in setOf("series", "tv", "show", "shows")

/**
 * The pack's collections ready for Home: what they take from an add-on comes straight from TMDB, Trakt or MDBList, so
 * none has to be installed. A source that has no such place is kept only when its add-on is one of [installed]; a folder
 * with nothing left is left out.
 */
internal fun CollectionPack.readyForHome(collections: List<Collection>, catalogs: PackCatalogs, installed: Set<String>): List<Collection> =
    collections.map { collection ->
        collection.copy(
            id = idOf(collection.id),
            pinToTop = false,
            folders = collection.folders.map { folder ->
                folder.copy(sources = folder.sources.mapNotNull { source ->
                    if (source !is AddonCatalogCollectionSource) source
                    else source.withoutAddon(folder.title, catalogs) ?: source.takeIf { it.addonId in installed }
                }.distinct())
            }.filter { it.sources.isNotEmpty() }
        )
    }.filter { it.folders.isNotEmpty() }

private fun AddonCatalogCollectionSource.withoutAddon(folder: String, catalogs: PackCatalogs): CollectionSource? {
    val series = isSeries(type)
    val media = if (series) TmdbCollectionMediaType.TV else TmdbCollectionMediaType.MOVIE
    if (addonId == STREAMING_ADDON) return streaming(catalogId, folder, media)
    if (addonId != METADATA_ADDON) return null
    val known = catalogs[catalogId, series]
    val name = known?.optString("name")?.trim()?.ifBlank { null } ?: folder
    val rest = catalogId.substringAfter('.')
    return when (catalogId.substringBefore('.')) {
        "streaming" -> streaming(rest, folder, media)
        "mdblist" -> known?.let { mdbList(it, name) }
        "trakt" -> rest.substringAfter("list.", "").toLongOrNull()?.let { TraktCollectionSource(name, it, media) }
            ?: if (rest.startsWith("trending")) popular(name, media) else null
        "tmdb" -> {
            val params = known?.optJSONObject("metadata")?.optJSONObject("discover")?.optJSONObject("params")
            when {
                params != null -> discover(params, name, if (series) TmdbCollectionMediaType.TV else TmdbCollectionMediaType.MOVIE)
                rest == "top_rated" -> discoverSource(name, media, TmdbCollectionSort.VOTE_AVERAGE_DESC.value, genreFilter().copy(voteCountGte = ENOUGH_VOTES))
                rest == "top" || rest == "trending" -> popular(name, media, genreFilter())
                else -> null
            }
        }
        "mal" -> anime(rest, name)
        else -> null
    }
}

private fun AddonCatalogCollectionSource.genreFilter() = TmdbCollectionFilters(withGenres = genre?.let(GENRES::get)?.toString())

private fun discoverSource(name: String, media: TmdbCollectionMediaType, sort: String, filters: TmdbCollectionFilters) =
    TmdbCollectionSource(TmdbCollectionSourceType.DISCOVER, name, mediaType = media, sortBy = sort, filters = filters)

private fun popular(name: String, media: TmdbCollectionMediaType, filters: TmdbCollectionFilters = TmdbCollectionFilters()) =
    discoverSource(name, media, TmdbCollectionSort.POPULAR_DESC.value, filters)

/** Where a service has other titles in every country, these packs show the American ones. */
private fun streaming(id: String, folder: String, media: TmdbCollectionMediaType): CollectionSource? =
    SERVICES[id.substringBefore('_')]?.let { popular(folder, media, TmdbCollectionFilters(watchRegion = "US", withWatchProviders = it)) }

private fun mdbList(known: JSONObject, name: String): CollectionSource? {
    val row = known.optJSONObject("metadata")?.optString("url")?.let(::parsePublicListLink)?.takeIf { it.kind == HomeListKind.MDBLIST } ?: return null
    return AddonCatalogCollectionSource(
        addonId = HomeListCatalogProvider.ADDON_ID,
        type = if (isSeries(known.optString("type"))) "series" else "movie",
        catalogId = folderListId(row.owner, row.slug, name)
    )
}

private fun anime(id: String, name: String): CollectionSource? {
    val anime = TmdbCollectionFilters(withGenres = ANIMATION, withOriginalLanguage = JAPANESE)
    val best = anime.copy(voteCountGte = ENOUGH_VOTES)
    val decade = Regex("(\\d0)sDecade").matchEntire(id)?.groupValues?.get(1)?.toInt()?.let { if (it >= 80) 1900 + it else 2000 + it }
    val top = TmdbCollectionSort.VOTE_AVERAGE_DESC.value
    return when {
        decade != null -> discoverSource(
            name, TmdbCollectionMediaType.TV, TmdbCollectionSort.POPULAR_DESC.value, anime.copy(releaseDateGte = "$decade-01-01", releaseDateLte = "${decade + 9}-12-31")
        )
        id == "top_movies" -> discoverSource(name, TmdbCollectionMediaType.MOVIE, top, best)
        id == "top_series" || id == "top_anime" -> discoverSource(name, TmdbCollectionMediaType.TV, top, best)
        id == "most_popular" || id == "most_favorites" -> popular(name, TmdbCollectionMediaType.TV, anime)
        else -> null
    }
}

private fun discover(params: JSONObject, name: String, media: TmdbCollectionMediaType): CollectionSource {
    fun text(key: String): String? = params.opt(key)?.toString()?.takeIf { it.isNotBlank() && it != "null" }
    val date = if (media == TmdbCollectionMediaType.TV) "first_air_date" else "primary_release_date"
    return discoverSource(
        name, media, text("sort_by") ?: TmdbCollectionSort.POPULAR_DESC.value,
        TmdbCollectionFilters(
            withGenres = text("with_genres"),
            withoutGenres = text("without_genres"),
            releaseDateGte = text("$date.gte"),
            releaseDateLte = text("$date.lte"),
            voteAverageGte = text("vote_average.gte")?.toDoubleOrNull(),
            voteCountGte = text("vote_count.gte")?.toDoubleOrNull()?.toInt(),
            withOriginalLanguage = text("with_original_language"),
            withOriginCountry = text("with_origin_country"),
            withKeywords = text("with_keywords"),
            withoutKeywords = text("without_keywords"),
            withCompanies = text("with_companies"),
            withNetworks = text("with_networks"),
            watchRegion = text("watch_region"),
            withWatchProviders = text("with_watch_providers"),
            withRuntimeGte = text("with_runtime.gte")?.toIntOrNull(),
            withRuntimeLte = text("with_runtime.lte")?.toIntOrNull(),
            withStatus = text("with_status")
        )
    )
}
