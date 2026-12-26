package com.nuvio.tv.core.badges

import com.nuvio.tv.R
import com.nuvio.tv.domain.model.WatchedItem
import com.nuvio.tv.launcher.ExperimentalSwitch
import org.json.JSONArray
import org.json.JSONObject

/** A small award for finishing a show or a series of films. */
val BADGES = ExperimentalSwitch("badges", R.string.badges_switch, R.string.badges_switch_sub)

/** One badge: a finished show, or a film series with [films] in it. [id] is kept, so it must never change. */
data class Badge(val id: String, val name: String, val films: Int? = null)

/** What TMDB says of a show: whether it has [ended], and how many [episodes] it has, without the specials. */
data class ShowFacts(val name: String, val ended: Boolean, val episodes: Int)

/** A series of films: the TMDB ids of the ones that are out, and whether more are coming. */
data class FilmSeries(val id: Int, val name: String, val films: Set<Int>, val moreComing: Boolean)

/** How many episodes of each show were watched, specials left out, by the show's id. */
fun watchedEpisodes(items: List<WatchedItem>): Map<String, Int> = items
    .filter { (it.season ?: 0) > 0 && it.episode != null }
    .groupBy { it.contentId }
    .mapValues { (_, seen) -> seen.distinctBy { it.season to it.episode }.size }

/** The badge for a show: it has ended and every episode was seen. */
fun showBadge(tmdbId: Int, facts: ShowFacts, seen: Int): Badge? =
    Badge("tv:$tmdbId", facts.name).takeIf { facts.ended && facts.episodes > 0 && seen >= facts.episodes }

/** The badge for a series of films: at least two are out, and all of them were seen. A film still to come doesn't hold it back. */
fun filmBadge(series: FilmSeries, seen: Set<Int>): Badge? =
    Badge("films:${series.id}", series.name, series.films.size).takeIf { series.films.size > 1 && seen.containsAll(series.films) }

/** What is saved of a show or film series, and of a film: the series it is in. */
internal fun ShowFacts.toJson() = JSONObject().put("name", name).put("ended", ended).put("episodes", episodes)
internal fun JSONObject.toShowFacts() = ShowFacts(optString("name"), optBoolean("ended"), optInt("episodes"))
internal fun FilmSeries.toJson() = JSONObject().put("id", id).put("name", name).put("films", JSONArray(films.toList())).put("more", moreComing)
internal fun JSONObject.toFilmSeries() =
    FilmSeries(optInt("id"), optString("name"), optJSONArray("films").let { all -> (0 until (all?.length() ?: 0)).mapTo(HashSet()) { all!!.optInt(it) } }, optBoolean("more"))
