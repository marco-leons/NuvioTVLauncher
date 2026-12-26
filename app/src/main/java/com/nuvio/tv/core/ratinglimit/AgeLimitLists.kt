package com.nuvio.tv.core.ratinglimit

import android.content.Context
import com.nuvio.tv.core.apps.AppPin
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.MetaPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/** A limited profile's page of a list is read on until this many titles fit. */
private const val ENOUGH_FIT = 10
private const val MORE_PAGES = 5

/** Whether going from the profile in use to [profileId] needs the PIN: out of an age limit, to a looser one or none. */
suspend fun ageLimitNeedsPin(context: Context, profileId: Int): Boolean {
    val gate = ratingLimitGateOrNull(context) ?: return false
    val held = withContext(Dispatchers.IO) { gate.activeLimit() } ?: return false
    return (gate.limitFor(profileId)?.highest ?: Int.MAX_VALUE) > held.highest && AppPin.awaitSet(context)
}

/** What [MetaPreview]'s rating is found by. */
fun MetaPreview.ratedTitle() = RatedTitle(id, apiType, imdbId, ageRating)

/** The titles the profile in use may see: all of them when it has no age limit. [titleOf] null is not a film or series, and stays. */
suspend fun <T> List<T>.withinAgeLimit(context: Context, titleOf: (T) -> RatedTitle?): List<T> {
    if (isEmpty()) return this
    val gate = ratingLimitGateOrNull(context) ?: return this
    val limit = withContext(Dispatchers.IO) { gate.activeLimit() } ?: return this
    val titles = mapNotNull(titleOf).distinct()
    val fit = gate.keepWithin(limit, titles) { it }.toSet()
    return filter { item -> titleOf(item).let { it == null || it in fit } }
}

/** The posters the profile in use may see. */
suspend fun List<MetaPreview>.withinAgeLimit(context: Context): List<MetaPreview> = withinAgeLimit(context) { it.ratedTitle() }

/**
 * A list's page with only what the profile in use may see. The pages [after] it are read too while few titles fit, so
 * a row isn't left nearly empty and scrolling on doesn't stop at a page where nothing fits.
 */
fun Flow<NetworkResult<CatalogRow>>.withinAgeLimit(
    context: Context,
    after: (CatalogRow) -> Flow<NetworkResult<CatalogRow>>
): Flow<NetworkResult<CatalogRow>> = flow {
    collect { result ->
        if (result !is NetworkResult.Success || ratingLimitGateOrNull(context)?.activeLimit() == null) return@collect emit(result)
        var row = result.data
        var kept = row.items.withinAgeLimit(context)
        var pages = 0
        while (kept.size < ENOUGH_FIT && row.hasMore && pages++ < MORE_PAGES) {
            val next = after(row).first { it !is NetworkResult.Loading } as? NetworkResult.Success ?: break
            if (next.data.items.isEmpty()) {
                row = next.data
                break
            }
            row = next.data
            kept = (kept + row.items.withinAgeLimit(context)).distinctBy { "${it.apiType}:${it.id}" }
        }
        emit(NetworkResult.Success(row.copy(items = kept)))
    }
}

/** The saved titles the profile in use may see: the ones already checked at once, the rest as their ratings arrive. */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<List<LibraryEntry>>.libraryWithinAgeLimit(context: Context): Flow<List<LibraryEntry>> {
    val gate = ratingLimitGateOrNull(context) ?: return this
    return gate.activeLimitFlow().flowOn(Dispatchers.IO).flatMapLatest { limit ->
        if (limit == null) this else flatMapLatest { items ->
            flow {
                val title = { entry: LibraryEntry -> RatedTitle(entry.id, entry.type, entry.imdbId ?: entry.tmdbId?.let { "tmdb:$it" }) }
                emit(items.filter { gate.fitsForSure(limit, title(it)) })
                emit(gate.keepWithin(limit, items, titleOf = title))
            }
        }
    }
}
