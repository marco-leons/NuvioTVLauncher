package com.nuvio.tv.livetv.ondemand

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.ratinglimit.RatedTitle
import com.nuvio.tv.core.ratinglimit.RatingLimitGate
import com.nuvio.tv.core.ratinglimit.ratingLimitGateOrNull
import com.nuvio.tv.core.ratinglimit.withinAgeLimit
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** A row's first read goes on until this many titles fit the age limit, over at most [FIRST_PAGES] pages. */
private const val ENOUGH_FIT = 10
private const val FIRST_PAGES = 10
private const val LOOKUPS_AT_ONCE = 4

/** What a read gave: the titles to show, how many of the catalog's it went through, and whether that was the last of them. */
internal class VodPage(val items: List<VodItem>, val read: Int, val ended: Boolean)

/** The first [size] titles of a list, and with an age limit the pages after them while few titles fit. */
internal suspend fun OnDemandViewModel.firstPage(size: Int, page: suspend (offset: Int) -> List<VodItem>): VodPage {
    val limited = ageLimitCode().isNotEmpty()
    var read = 0
    var pages = 0
    val items = ArrayList<VodItem>()
    while (true) {
        val raw = page(read)
        read += raw.size
        items += withinAgeLimit(raw)
        val ended = raw.size < size
        if (!limited || ended || items.size >= minOf(size, ENOUGH_FIT) || ++pages >= FIRST_PAGES) return VodPage(items, read, ended)
    }
}

internal suspend fun OnDemandViewModel.withinAgeLimit(items: List<VodItem>): List<VodItem> = items.withinAgeLimit(appContext, repository)

/** The provider's titles the profile in use may see. Adult titles never fit, whatever their name matches on TMDB. */
internal suspend fun List<VodItem>.withinAgeLimit(context: Context, repository: OnDemandRepository): List<VodItem> {
    if (isEmpty() || ratingLimitGateOrNull(context)?.activeLimit() == null) return this
    val saved = repository.savedMatches(this)
    val ids = ConcurrentHashMap<String, String>()
    forEachVodWorker(this, LOOKUPS_AT_ONCE) { item -> repository.ratedId(item, saved[item.uid]?.first?.meta)?.let { ids[item.uid] = it } }
    return filter { ids.containsKey(it.uid) }.withinAgeLimit(context) { it.ratedTitle(ids[it.uid]) }
}

/** The rating of the On Demand title behind [metaId], for a page or link that only has its id. */
internal suspend fun RatingLimitGate.vodRating(metaId: String, repository: OnDemandRepository): Int? {
    val item = VodHomeIds.uidOf(metaId)?.let { repository.itemByUid(it) } ?: return null
    val id = repository.ratedId(item, repository.savedMatches(listOf(item))[item.uid]?.first?.meta) ?: return null
    return rating(item.ratedTitle(id)).rank
}

private fun VodItem.ratedTitle(id: String?) = RatedTitle(VodHomeIds.metaId(uid), if (kind == VodKind.SERIES) "series" else "movie", id)

/** The id a title's rating is found by: the provider's TMDB id, its match in your addons, or the title TMDB has by its name. */
private suspend fun OnDemandRepository.ratedId(item: VodItem, match: com.nuvio.tv.domain.model.MetaPreview?): String? {
    if (isAdult(item)) return null
    item.tmdbId?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.let { return "tmdb:$it" }
    listOfNotNull(match?.id, match?.imdbId).firstOrNull { it.startsWith("tt") || it.startsWith("tmdb:") }?.let { return it }
    return tmdbFacts(item)?.tmdbId?.let { "tmdb:$it" }
}

/** The age limit in use, part of what a row was read with: other limit, other titles. */
internal fun OnDemandViewModel.ageLimitCode(): String = ratingLimitGateOrNull(appContext)?.activeLimit()?.code.orEmpty()

/** Another age limit: the rows on the On Demand page and on Home are read again. */
internal fun OnDemandViewModel.observeAgeLimit() {
    val gate = ratingLimitGateOrNull(appContext) ?: return
    viewModelScope.launch {
        gate.activeLimitFlow().drop(1).collect {
            if (homeActive) loadHome()
            if (homeRowSpecs.isNotEmpty()) loadHomeScreenRows(homeRowSpecs)
        }
    }
}
