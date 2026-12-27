package com.nuvio.tv.podcast

import android.content.Context
import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.MusicProfilePrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

/** How far an episode was heard. */
@Serializable
data class PodcastHeard(val show: PodcastShow, val episode: PodcastEpisode, val positionMs: Long, val durationMs: Long, val done: Boolean, val atMs: Long)

/** The podcasts you follow, how far you are in their episodes, and how fast they play, for each profile. */
object PodcastLibrary {
    const val PREFS = "nuvio_podcasts"
    private const val KEY_FOLLOWED = "followed"
    private const val KEY_HEARD = "heard"
    private const val KEY_COUNTRY = "country"
    private const val KEY_SPEED = "speed"
    /** What stays on this TV when settings are synced. */
    val LOCAL_KEYS = setOf(KEY_HEARD, KEY_COUNTRY)

    private const val MAX_HEARD = 200
    /** Less than this isn't listening yet, and this close to its end an episode is done. */
    private const val STARTED_MS = 10_000L
    private const val ENDING_MS = 30_000L
    val SPEEDS = listOf(0.8f, 1f, 1.2f, 1.5f, 1.75f, 2f)

    private val json = Json { ignoreUnknownKeys = true }

    private val _followed = MutableStateFlow<List<PodcastShow>>(emptyList())
    /** Newest first. */
    val followed: StateFlow<List<PodcastShow>> = _followed.asStateFlow()

    private val _heard = MutableStateFlow<List<PodcastHeard>>(emptyList())
    /** The last heard first. */
    val heard: StateFlow<List<PodcastHeard>> = _heard.asStateFlow()

    private val _country = MutableStateFlow(Locale.getDefault().country)
    /** Whose most played podcasts the tab shows. */
    val country: StateFlow<String> = _country.asStateFlow()

    private val _speed = MutableStateFlow(1f)
    val speed: StateFlow<Float> = _speed.asStateFlow()

    private val prefs = MusicProfilePrefs(PREFS) { store ->
        _followed.value = list(store.string(KEY_FOLLOWED))
        _heard.value = list(store.string(KEY_HEARD))
        _country.value = store.string(KEY_COUNTRY) ?: Locale.getDefault().country.ifBlank { "US" }
        _speed.value = store.string(KEY_SPEED)?.toFloatOrNull()?.takeIf { it in SPEEDS } ?: 1f
    }

    fun init(context: Context) = prefs.init(context)

    /** Settings Sync changed the podcasts: read them again. */
    fun reload() = prefs.reload()

    fun removeProfile(context: Context, id: Int) = prefs.removeProfile(context, id)

    fun follows(showId: String) = _followed.value.any { it.id == showId }

    fun toggleFollow(show: PodcastShow) {
        _followed.value = if (follows(show.id)) _followed.value.filterNot { it.id == show.id } else listOf(show) + _followed.value
        prefs.put(KEY_FOLLOWED, json.encodeToString(_followed.value))
    }

    fun setCountry(code: String) {
        _country.value = code
        prefs.put(KEY_COUNTRY, code)
    }

    fun nextSpeed(): Float {
        _speed.value = SPEEDS[(SPEEDS.indexOf(_speed.value) + 1) % SPEEDS.size]
        prefs.put(KEY_SPEED, _speed.value.toString())
        return _speed.value
    }

    /** The podcast of an episode in Music's player. */
    fun showOf(song: Song): PodcastShow {
        val id = PodcastEpisode.showId(song)
        return _followed.value.firstOrNull { it.id == id } ?: PodcastShow(id, song.artist, artUrl = song.thumbnailUrl)
    }

    /** Where [song] was left, when it is an episode that wasn't heard to its end. */
    fun leftAt(song: Song): Long? = _heard.value.firstOrNull { it.episode.id == song.videoId && !it.done }?.positionMs

    /** The player is at [positionMs] of [song]. Nothing happens for a song that isn't an episode. */
    fun heard(song: Song?, positionMs: Long, durationMs: Long) {
        if (song == null || !PodcastEpisode.isEpisode(song) || positionMs < STARTED_MS) return
        val show = showOf(song)
        val episode = PodcastEpisode(song.videoId, song.title, song.localUri.orEmpty(), artUrl = song.thumbnailUrl)
        write(PodcastHeard(show, episode, positionMs, durationMs, done = durationMs > 0 && positionMs >= durationMs - ENDING_MS, System.currentTimeMillis()))
    }

    /** Marks [episode] as played, or as not played yet. */
    fun setDone(show: PodcastShow, episode: PodcastEpisode, done: Boolean) =
        if (done) write(PodcastHeard(show, episode.copy(about = ""), 0L, episode.durationMs, true, System.currentTimeMillis()))
        else save(_heard.value.filterNot { it.episode.id == episode.id })

    private fun write(new: PodcastHeard) = save((listOf(new) + _heard.value.filterNot { it.episode.id == new.episode.id }).take(MAX_HEARD))

    private fun save(all: List<PodcastHeard>) {
        _heard.value = all
        prefs.put(KEY_HEARD, json.encodeToString(all))
    }

    private inline fun <reified T> list(saved: String?): List<T> = saved?.let { runCatching { json.decodeFromString<List<T>>(it) }.getOrNull() }.orEmpty()
}
