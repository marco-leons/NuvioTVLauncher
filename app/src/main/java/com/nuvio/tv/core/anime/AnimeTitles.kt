package com.nuvio.tv.core.anime

import com.nuvio.tv.core.homerows.MdbListTitle
import javax.inject.Inject
import javax.inject.Singleton

/** AniList's rows and facts for the titles this app knows, which are TMDB's. */
@Singleton
class AnimeTitles @Inject constructor(private val aniList: AniList, private val ids: AnimeIds) {
    /** One page of [row], and whether there is another. AniList counts each season as an anime; here a show comes once. */
    internal suspend fun page(row: AnimeRow, page: Int): Pair<List<MdbListTitle>, Boolean> {
        val known = ids.all().associateBy { it.anilist }
        val before = (1 until page).flatMapTo(HashSet()) { titles(aniList.page(row, it), known) }
        val here = aniList.page(row, page)
        return titles(here, known).filterNot(before::contains) to here.hasMore
    }

    /** About the anime with [id] (tt…, tmdb:…, kitsu:…, mal:… or anilist:…), in its [season] for a series. Null when it isn't one. */
    suspend fun facts(id: String, imdb: String?, series: Boolean, season: Int?): AnimeFacts? =
        aniList.facts(animeParts(ids.all(), id, imdb, series, season).map { it.anilist })

    private fun titles(page: AnimePage, known: Map<Int, AnimeId>) = page.ids.mapNotNull { known[it] }.map { MdbListTitle(it.tmdb, it.series) }.distinct()
}

/** The entries that are together the asked season, oldest first. */
internal fun animeParts(all: List<AnimeId>, id: String, imdb: String?, series: Boolean, season: Int?): List<AnimeId> {
    val number = id.substringAfter(':').substringBefore(':').toIntOrNull()
    val exact = when (id.substringBefore(':')) {
        "kitsu" -> all.filter { it.kitsu == number }
        "mal" -> all.filter { it.mal == number }
        "anilist" -> all.filter { it.anilist == number }
        else -> null
    }
    if (exact != null) return if (number == null || number <= 0) emptyList() else exact
    val shows = when {
        id.startsWith("tmdb:") && number != null -> all.filter { it.tmdb == number && it.series == series }
        else -> (imdb ?: id).takeIf { it.startsWith("tt") }?.let { tt -> all.filter { it.imdb == tt && it.series == series } }.orEmpty()
    }
    if (!series) return shows.take(1)
    val seasons = shows.filter { (it.season ?: 1) > 0 }.groupBy { it.season ?: 1 }
    return (seasons[season ?: 1] ?: seasons.minByOrNull { it.key }?.value).orEmpty().sortedBy { it.anilist }
}
