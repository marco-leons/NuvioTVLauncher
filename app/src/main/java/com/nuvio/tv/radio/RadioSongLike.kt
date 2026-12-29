package com.nuvio.tv.radio

import com.nuvio.tv.music.MusicPlayer
import android.content.Context
import android.widget.Toast
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.TrackMatcher
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicAccountRepository
import com.nuvio.tv.music.MusicLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Saves the song a radio station is playing: the station's "Artist - Title" is looked up on
 * YouTube Music, and the best match goes into Liked Songs (and the account's likes when signed in)
 * or into one of your playlists.
 */
object RadioSongLike {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The song on air and the radio song id (radio:<uuid>) of the station it came from. */
    data class OnAir(val songId: String, val text: String)

    private val _onAir = MutableStateFlow<OnAir?>(null)
    val onAir: StateFlow<OnAir?> = _onAir.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** Notes the song on air for [songId], from the stream's metadata, and returns its text. */
    fun noteOnAir(songId: String?, text: String?): String? {
        if (songId != null && text != null) {
            _onAir.value = OnAir(songId, text)
            RadioScrobble.onAir(songId, MusicPlayer.state.value.song?.title.orEmpty(), text)
        }
        return text
    }

    /** What's on air for the playing radio [song], or null when the station hasn't said. */
    fun onAirFor(song: Song?): String? =
        _onAir.value?.takeIf { song != null && RadioStation.isRadio(song) && it.songId == song.videoId }?.text

    /** Splits "Artist - Title". Text with no dash is taken as the title alone. */
    internal fun parse(text: String): TrackMatcher.Target? {
        val clean = text.trim()
        if (clean.isBlank()) return null
        val dash = clean.indexOf(" - ")
        if (dash < 0) return TrackMatcher.Target(title = clean)
        val artist = clean.substring(0, dash).trim()
        val title = clean.substring(dash + 3).trim()
        return if (title.isBlank()) TrackMatcher.Target(title = artist) else TrackMatcher.Target(title = title, artist = artist)
    }

    /** Likes what's on air for the playing radio [song]. Says how it went in a toast. */
    fun likeOnAir(context: Context, song: Song?) = saveOnAir(context, song, playlistId = null)

    /**
     * Adds what's on air for the playing radio [song] to the playlist [playlistId], or to Liked
     * Songs when it is null. Says how it went in a toast.
     */
    fun saveOnAir(context: Context, song: Song?, playlistId: String?) {
        val text = onAirFor(song)
        val target = text?.let(::parse)
        val app = context.applicationContext
        if (text == null || target == null) {
            toast(app, app.getString(R.string.radio_like_no_song))
            return
        }
        if (_busy.value) return
        _busy.value = true
        scope.launch {
            val match = runCatching { find(target) }.getOrNull()
            val message = when {
                match == null -> app.getString(R.string.radio_like_not_found, text)
                else -> {
                    MusicLibrary.init(app)
                    val name = "${match.title} · ${match.artist}"
                    if (playlistId != null) {
                        MusicLibrary.addToPlaylist(playlistId, match)
                        val playlist = MusicLibrary.playlists.value.firstOrNull { it.id == playlistId }?.name.orEmpty()
                        app.getString(R.string.radio_playlist_done, name, playlist)
                    } else {
                        if (!MusicLibrary.isLiked(match.videoId) && MusicLibrary.toggleLike(match)) {
                            MusicAccountRepository.syncLike(match, true)
                        }
                        app.getString(R.string.radio_like_done, name)
                    }
                }
            }
            _busy.value = false
            withContext(Dispatchers.Main) { toast(app, message) }
        }
    }

    internal suspend fun find(target: TrackMatcher.Target): Song? {
        val query = listOf(target.artist, target.title).filter { it.isNotBlank() }.joinToString(" ")
        val rows = YtMusicRepository.search(query, SearchFilter.SONGS).getOrThrow()
        val candidates = rows.mapNotNull {
            when (it) {
                is SearchResult.TopTrack -> it.song
                is SearchResult.Track -> it.song
                else -> null
            }
        }.filter { it.videoId.isNotBlank() }
        return TrackMatcher.best(candidates, target) ?: candidates.firstOrNull { !it.isVideo }
    }

    private fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}
