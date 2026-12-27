package com.nuvio.tv.podcast

import androidx.compose.runtime.Immutable
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.music.formatMusicTime
import kotlinx.serialization.Serializable

/** Podcasts in Music: their tab and their part of Search. */
val PODCASTS = ExperimentalSwitch("music_podcasts", R.string.podcasts, R.string.podcasts_sub)

/** A podcast as Apple's directory lists it. [feedUrl] is where its episodes are; the charts leave it out, so it can be blank. */
@Immutable
@Serializable
data class PodcastShow(
    /** Apple's number for it. */
    val id: String,
    val title: String,
    val author: String = "",
    val artUrl: String? = null,
    val feedUrl: String = ""
)

/** One episode. It plays through Music's player as a [Song] whose id starts with [ID_PREFIX] (see [toSong]). */
@Immutable
@Serializable
data class PodcastEpisode(
    /** [ID_PREFIX], the podcast's number and the episode's own id in its feed. */
    val id: String,
    val title: String,
    val audioUrl: String,
    val publishedMs: Long = 0L,
    val durationMs: Long = 0L,
    val about: String = "",
    val artUrl: String? = null
) {
    fun toSong(show: PodcastShow): Song = Song(
        videoId = id,
        title = title,
        artist = show.title,
        thumbnailUrl = artUrl ?: show.artUrl,
        durationText = durationMs.takeIf { it > 0 }?.let(::formatMusicTime),
        localUri = audioUrl
    )

    companion object {
        const val ID_PREFIX = "podcast:"

        fun idOf(showId: String, inFeed: String) = "$ID_PREFIX$showId:$inFeed"

        /** True for an episode in Music's player: talk, so it has no lyrics, shuffle or scrobbles, and carries on where it was left. */
        fun isEpisode(song: Song?): Boolean = song?.videoId?.startsWith(ID_PREFIX) == true

        /** The number of the podcast an episode in Music's player is from. */
        fun showId(song: Song): String = song.videoId.removePrefix(ID_PREFIX).substringBefore(':')
    }
}

/** Apple's podcast categories, by their number. */
enum class PodcastGenre(val id: Int, @param:androidx.annotation.StringRes val label: Int) {
    NEWS(1489, R.string.podcast_genre_news),
    COMEDY(1303, R.string.podcast_genre_comedy),
    TRUE_CRIME(1488, R.string.podcast_genre_true_crime),
    SOCIETY(1324, R.string.podcast_genre_society),
    HISTORY(1487, R.string.podcast_genre_history),
    SPORTS(1545, R.string.podcast_genre_sports),
    TV_FILM(1309, R.string.podcast_genre_tv_film),
    TECHNOLOGY(1318, R.string.podcast_genre_technology),
    SCIENCE(1533, R.string.podcast_genre_science),
    BUSINESS(1321, R.string.podcast_genre_business),
    HEALTH(1512, R.string.podcast_genre_health),
    EDUCATION(1304, R.string.podcast_genre_education),
    FICTION(1483, R.string.podcast_genre_fiction),
    MUSIC(1310, R.string.podcast_genre_music),
    ARTS(1301, R.string.podcast_genre_arts),
    LEISURE(1502, R.string.podcast_genre_leisure),
    KIDS(1305, R.string.podcast_genre_kids),
    RELIGION(1314, R.string.podcast_genre_religion),
    GOVERNMENT(1511, R.string.podcast_genre_government)
}
