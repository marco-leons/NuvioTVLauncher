package com.nuvio.tv.core.homerows

import androidx.annotation.StringRes
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.INSTALLED_APPS_CATALOG_KEY
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.home.MusicHomeFeed
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.ui.screens.home.MODERN_CONTINUE_WATCHING_ROW_KEY
import com.nuvio.tv.youtube.NuTubeHomeFeed

/** A row of a ready-made Home, before it is on a Home. */
sealed interface StarterRow {
    /** A row every Home has: Continue Watching or the apps. */
    data class Fixed(val key: String, @StringRes val name: Int) : StarterRow

    /** One of Discover's ready-made rows. */
    data class Slice(val id: String) : StarterRow

    /** Films and series by filters; [arg] goes in the name. */
    data class Filter(@StringRes val name: Int, val filter: HomeRowFilter, val arg: String? = null) : StarterRow

    /** A row of Live TV, Sports, nuTube or Music ([HomeLiveRow.kind]). */
    data class Live(val kind: String, val source: String, @StringRes val name: Int) : StarterRow {
        fun row(): HomeLiveRow = when (kind) {
            HomeLiveRow.KIND_CHANNELS -> HomeLiveRow.channels(source)
            HomeLiveRow.KIND_NUTUBE -> HomeLiveRow.nuTube(source)
            HomeLiveRow.KIND_MUSIC -> HomeLiveRow.music(source)
            else -> HomeLiveRow.sports(source)
        }
    }
}

private val APP_ROW = StarterRow.Fixed(INSTALLED_APPS_CATALOG_KEY, R.string.home_start_row_apps)
private val CONTINUE = StarterRow.Fixed(MODERN_CONTINUE_WATCHING_ROW_KEY, R.string.continue_watching)
private val FILMS = StarterRow.Filter(R.string.home_start_row_films, HomeRowFilter(HomeRowShow.MOVIES))
private val SERIES = StarterRow.Filter(R.string.home_start_row_series, HomeRowFilter(HomeRowShow.SHOWS))
private val KIDS_FILMS = StarterRow.Filter(R.string.home_start_row_kids_films, HomeRowFilter(HomeRowShow.MOVIES, genre = "genre_10751"))
private val KIDS_SERIES = StarterRow.Filter(R.string.home_start_row_kids_series, HomeRowFilter(HomeRowShow.SHOWS, genre = "genre_10751"))
private val GAMES = StarterRow.Live(HomeLiveRow.KIND_SPORTS, "", R.string.home_rows_type_sports)
private val FAVORITES = StarterRow.Live(HomeLiveRow.KIND_CHANNELS, ChannelGroup.FAVORITES, R.string.home_start_row_favorites)
private val RECENT = StarterRow.Live(HomeLiveRow.KIND_CHANNELS, ChannelGroup.RECENT, R.string.home_start_row_recent)
private val PLAYLISTS = StarterRow.Live(HomeLiveRow.KIND_MUSIC, MusicHomeFeed.PLAYLISTS, R.string.home_start_row_playlists)
private val QUICK_PICKS = StarterRow.Live(HomeLiveRow.KIND_MUSIC, MusicHomeFeed.QUICK_PICKS, R.string.home_start_row_quick_picks)
private val VIDEOS = StarterRow.Live(HomeLiveRow.KIND_NUTUBE, NuTubeHomeFeed.RECOMMENDED, R.string.home_rows_nutube_home_title)
private val NUTUBE_MUSIC = StarterRow.Live(HomeLiveRow.KIND_NUTUBE, NuTubeHomeFeed.MUSIC, R.string.home_rows_nutube_music_title)
private val NUTUBE_SPORTS = StarterRow.Live(HomeLiveRow.KIND_NUTUBE, NuTubeHomeFeed.SPORTS, R.string.home_rows_nutube_sports_title)
private val TOP = StarterRow.Slice("acclaim_top")
private val OSCARS = StarterRow.Slice("award_oscar_winners")

/** The Homes a new profile can start with. [rows] is empty for the one everyone gets without choosing. */
enum class StarterHome(@StringRes val title: Int, @StringRes val line: Int, val rows: List<StarterRow>) {
    FILM_LOVER(
        R.string.home_start_film_lover, R.string.home_start_film_lover_line,
        listOf(TOP, OSCARS, CONTINUE, StarterRow.Slice("acclaim_gems"), FILMS, StarterRow.Slice("acclaim_cult"), StarterRow.Slice("decade_1990"))
    ),
    MATCH_DAY(R.string.home_start_match_day, R.string.home_start_match_day_line, listOf(GAMES, FAVORITES, RECENT, NUTUBE_SPORTS, CONTINUE, FILMS, SERIES)),
    MUSIC_APPS(R.string.home_start_music_apps, R.string.home_start_music_apps_line, listOf(APP_ROW, PLAYLISTS, QUICK_PICKS, NUTUBE_MUSIC, CONTINUE, FILMS, SERIES)),
    FAMILY(
        R.string.home_start_family, R.string.home_start_family_line,
        listOf(KIDS_FILMS, KIDS_SERIES, CONTINUE, StarterRow.Slice("genre_16"), StarterRow.Slice("mood_feel_good"), FILMS)
    ),
    STANDARD(R.string.home_start_standard, R.string.home_start_standard_line, emptyList())
}

/** What someone can tick when they build their own; in the order the rows come in. */
enum class StarterLike(@StringRes val title: Int, internal val rows: List<StarterRow>) {
    APPS(R.string.home_start_row_apps, listOf(APP_ROW)),
    FILMS_SERIES(R.string.home_start_like_films, listOf(FILMS, SERIES)),
    SPORTS(R.string.home_rows_type_sports, listOf(GAMES)),
    LIVE_TV(R.string.home_rows_type_live, listOf(FAVORITES, RECENT)),
    MUSIC(R.string.home_start_like_music, listOf(PLAYLISTS, QUICK_PICKS)),
    NUTUBE(R.string.home_start_like_nutube, listOf(VIDEOS)),
    ACCLAIMED(R.string.home_start_like_acclaimed, listOf(TOP, OSCARS)),
    GEMS(R.string.home_start_like_gems, listOf(StarterRow.Slice("acclaim_gems"), StarterRow.Slice("acclaim_cult"))),
    KIDS(R.string.home_start_like_kids, listOf(KIDS_FILMS, KIDS_SERIES))
}

/** The genres to tick, as ids of Discover's rows. */
val STARTER_GENRES = listOf(28, 35, 80, 18, 27, 878, 10749, 16, 99, 53).map { "genre_$it" }

/** The rows of a Home put together from what was ticked: the apps and Continue Watching on top, the services and genres before the rest. */
fun starterRows(likes: Set<StarterLike>, genres: Set<String>, services: List<Pair<Int, String>>, region: String?): List<StarterRow> {
    val taste = services.map { (id, name) ->
        StarterRow.Filter(R.string.home_start_row_service, HomeRowFilter(service = id, region = region), name)
    } + STARTER_GENRES.filter { it in genres }.map(StarterRow::Slice)
    val apps = if (StarterLike.APPS in likes) StarterLike.APPS.rows else emptyList()
    return apps + CONTINUE + taste + StarterLike.entries.filter { it in likes && it != StarterLike.APPS }.flatMap { it.rows }
}
