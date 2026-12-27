package com.nuvio.tv.core.anime

import androidx.annotation.StringRes
import com.nuvio.tv.R
import com.nuvio.tv.core.today.TodayHttp
import com.nuvio.tv.launcher.ExperimentalSwitch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Add Row has a page of rows from AniList. */
val ANIME_ROWS = ExperimentalSwitch("anime_rows", R.string.anime_rows, R.string.anime_rows_sub)

/** An anime's page shows what AniList knows about it. */
val ANIME_DETAILS = ExperimentalSwitch("anime_details", R.string.anime_details, R.string.anime_details_sub)

internal const val ANIME_PAGE = 20
private const val COVERS = 5
private const val ADDRESS = "https://graphql.anilist.co"
private const val KEEP_MS = 60 * 60 * 1000L
private const val HOLD_OFF_MS = 60 * 1000L

/** The rows AniList can fill. A kept row holds the name, so these stay as they are. */
enum class AnimeRow(@param:StringRes val title: Int) {
    TRENDING(R.string.anime_row_trending),
    THIS_SEASON(R.string.anime_row_this_season),
    NEXT_SEASON(R.string.anime_row_next_season),
    POPULAR(R.string.anime_row_popular),
    TOP_RATED(R.string.anime_row_top_rated),
    FILMS(R.string.anime_row_films);

    /** How AniList is asked for it. */
    internal fun asked(today: LocalDate): String = when (this) {
        TRENDING -> "sort:TRENDING_DESC"
        THIS_SEASON -> "sort:POPULARITY_DESC," + season(today)
        NEXT_SEASON -> "sort:POPULARITY_DESC," + season(today.plusMonths(3))
        POPULAR -> "sort:POPULARITY_DESC"
        TOP_RATED -> "sort:SCORE_DESC"
        FILMS -> "sort:POPULARITY_DESC,format:MOVIE"
    }

    companion object {
        fun of(name: String): AnimeRow? = entries.firstOrNull { it.name == name }

        private fun season(day: LocalDate) = "season:${listOf("WINTER", "SPRING", "SUMMER", "FALL")[(day.monthValue - 1) / 3]},seasonYear:${day.year}"
    }
}

/** AniList's numbers of the anime on one page of a row. */
internal data class AnimePage(val ids: List<Int>, val hasMore: Boolean)

/** What AniList knows about one anime. Empty or null where it doesn't. [nextEpisodeAt] is in seconds. */
data class AnimeFacts(
    val nativeTitle: String?, val season: String?, val year: Int?, val studio: String?, val source: String?, val score: Int?, val nextEpisodeAt: Long?
)

/**
 * AniList's public data, which needs no account or key. It allows 30 questions a minute and is free for apps that
 * make no money. Answers are kept for an hour, one question goes out at a time, and after a "too many" none for a minute.
 */
@Singleton
class AniList @Inject constructor(private val http: TodayHttp) {
    private val asking = Mutex()
    private val answers = HashMap<String, Pair<Long, JSONObject>>()
    private var quietUntil = 0L

    internal suspend fun page(row: AnimeRow, page: Int, today: LocalDate = LocalDate.now()): AnimePage =
        readAnimePage(ask("{Page(page:$page,perPage:$ANIME_PAGE){pageInfo{hasNextPage} ${media(row, today)}{id}}}"))

    /** The first covers of every row, for its card. One question for all of them. */
    suspend fun covers(today: LocalDate = LocalDate.now()): Map<AnimeRow, List<String>> {
        val data = ask(AnimeRow.entries.joinToString(" ", "{", "}") { "${it.name}:Page(page:1,perPage:$COVERS){${media(it, today)}{coverImage{large}}}" })
        return AnimeRow.entries.associateWith { row ->
            data.optJSONObject(row.name)?.optJSONArray("media").objects().mapNotNull { it.optJSONObject("coverImage")?.text("large") }
        }
    }

    /** About the first of [ids], which are the parts of one season; the next episode is that of the part still running. */
    suspend fun facts(ids: List<Int>): AnimeFacts? = if (ids.isEmpty()) null else readAnimeFacts(
        ids.first(),
        ask(
            "{Page(page:1,perPage:$ANIME_PAGE){media(type:ANIME,isAdult:false,id_in:[${ids.take(ANIME_PAGE).joinToString(",")}]){id title{native} season seasonYear source " +
                "averageScore studios(isMain:true){nodes{name}} nextAiringEpisode{airingAt}}}}"
        )
    )

    private fun media(row: AnimeRow, today: LocalDate) = "media(type:ANIME,isAdult:false,${row.asked(today)})"

    private suspend fun ask(question: String): JSONObject = asking.withLock {
        val now = System.currentTimeMillis()
        answers.values.removeAll { now - it.first > KEEP_MS }
        answers[question]?.let { return it.second }
        if (now < quietUntil) throw IOException("AniList asked for a minute's rest")
        val text = try {
            http.send(ADDRESS, JSONObject().put("query", question).toString(), "application/json")
        } catch (e: TodayHttp.Refused) {
            if (e.code == 429) quietUntil = now + HOLD_OFF_MS
            throw e
        }
        val data = JSONObject(text).optJSONObject("data") ?: throw IOException("No answer from AniList")
        data.also { answers[question] = now to it }
    }
}

internal fun readAnimePage(data: JSONObject): AnimePage {
    val page = data.optJSONObject("Page") ?: return AnimePage(emptyList(), hasMore = false)
    return AnimePage(page.optJSONArray("media").objects().map { it.optInt("id") }, page.optJSONObject("pageInfo")?.optBoolean("hasNextPage") == true)
}

internal fun readAnimeFacts(first: Int, data: JSONObject): AnimeFacts? {
    val parts = data.optJSONObject("Page")?.optJSONArray("media").objects()
    val main = parts.firstOrNull { it.optInt("id") == first } ?: parts.firstOrNull() ?: return null
    return AnimeFacts(
        nativeTitle = main.optJSONObject("title")?.text("native"),
        season = main.text("season"),
        year = main.optInt("seasonYear").takeIf { it > 0 },
        studio = main.optJSONObject("studios")?.optJSONArray("nodes").objects().mapNotNull { it.text("name") }.joinToString().ifEmpty { null },
        source = main.text("source"),
        score = main.optInt("averageScore").takeIf { it > 0 },
        nextEpisodeAt = parts.mapNotNull { it.optJSONObject("nextAiringEpisode")?.optLong("airingAt")?.takeIf { at -> at > 0 } }.minOrNull()
    )
}

private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name).takeIf(String::isNotBlank)
