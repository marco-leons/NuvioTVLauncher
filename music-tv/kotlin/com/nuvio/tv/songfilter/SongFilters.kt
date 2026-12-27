package com.nuvio.tv.songfilter

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ExperimentalSwitch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Filters at the top of Music's Discover. */
val SONG_FILTERS = ExperimentalSwitch("music_song_filters", R.string.song_filters, R.string.song_filters_sub)

/** [tag]: what MusicBrainz's listeners call it. */
enum class SongMood(val tag: String, @param:StringRes val label: Int) {
    HAPPY("happy", R.string.song_mood_happy),
    SAD("sad", R.string.song_mood_sad),
    CHILL("chill", R.string.song_mood_chill),
    ENERGETIC("energetic", R.string.song_mood_energetic),
    ROMANTIC("romantic", R.string.song_mood_romantic),
    PARTY("party", R.string.song_mood_party),
    MELANCHOLIC("melancholic", R.string.song_mood_melancholic)
}

/** [tag]: what MusicBrainz's listeners call it. */
enum class SongGenre(val tag: String, @param:StringRes val label: Int) {
    POP("pop", R.string.song_genre_pop),
    ROCK("rock", R.string.song_genre_rock),
    HIP_HOP("hip hop", R.string.song_genre_hip_hop),
    RNB("r&b", R.string.song_genre_rnb),
    SOUL("soul", R.string.song_genre_soul),
    FUNK("funk", R.string.song_genre_funk),
    ELECTRONIC("electronic", R.string.song_genre_electronic),
    DANCE("dance", R.string.song_genre_dance),
    HOUSE("house", R.string.song_genre_house),
    TECHNO("techno", R.string.song_genre_techno),
    AMBIENT("ambient", R.string.song_genre_ambient),
    INDIE("indie", R.string.song_genre_indie),
    PUNK("punk", R.string.song_genre_punk),
    METAL("metal", R.string.song_genre_metal),
    JAZZ("jazz", R.string.song_genre_jazz),
    BLUES("blues", R.string.song_genre_blues),
    CLASSICAL("classical", R.string.song_genre_classical),
    COUNTRY("country", R.string.song_genre_country),
    FOLK("folk", R.string.song_genre_folk),
    REGGAE("reggae", R.string.song_genre_reggae),
    LATIN("latin", R.string.song_genre_latin),
    KPOP("k-pop", R.string.song_genre_kpop),
    SOUNDTRACK("soundtrack", R.string.song_genre_soundtrack)
}

enum class SongKnown(@param:StringRes val label: Int) {
    HITS(R.string.song_filter_hits),
    GEMS(R.string.song_filter_gems)
}

/** What was picked at the top of Discover. A song has to fit all of it. */
@Immutable
@Serializable
data class SongFilters(
    val mood: SongMood? = null,
    val genre: SongGenre? = null,
    /** The decade's first year. */
    val decade: Int? = null,
    /** Where the artist is from, as a two letter code. */
    val country: String? = null,
    /** Songs by this artist and ones like it. */
    val artist: String? = null,
    val known: SongKnown? = null
) {
    /** Hits or hidden gems says how, not what. */
    val canFind: Boolean get() = copy(known = null) != SongFilters()

    /** The id of the page with their songs, which opens it again too (Try Again, a pin on Home). */
    fun pageId(): String = PAGE_PREFIX + json.encodeToString(this)

    companion object {
        const val PAGE_PREFIX = "songs:"
        val DECADES = (1950..2020 step 10).toList()
        private val json = Json { ignoreUnknownKeys = true }

        fun ofPage(id: String): SongFilters = json.decodeFromString(id.removePrefix(PAGE_PREFIX))
    }
}
