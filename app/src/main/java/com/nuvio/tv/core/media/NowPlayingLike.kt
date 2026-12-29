package com.nuvio.tv.core.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.music.bitchord.data.sources.TrackMatcher
import com.nuvio.tv.music.MusicLibrary
import com.nuvio.tv.music.MusicLikes
import com.nuvio.tv.music.MusicMatchKeys
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.music.StoredSong
import com.nuvio.tv.radio.RadioSongLike
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The heart on the Now Playing cards: whether the song is in Nuvio's Liked Songs, and what pressing it does. */
class NowPlayingHeart(val liked: Boolean, val toggle: () -> Unit)

/**
 * The heart for [now], or null when there is no song to like (a nuTube video, a station that doesn't say what's on,
 * an app that names no artist). Nuvio's own Music likes the song itself. A radio station and another app only give a
 * title and artist, so that song is looked up on YouTube Music.
 */
@Composable
fun rememberNowPlayingHeart(now: NowPlayingInfo): NowPlayingHeart? {
    val context = LocalContext.current
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { MusicLibrary.init(context) } }
    val onAir by RadioSongLike.onAir.collectAsState()
    val songs by MusicLibrary.liked.collectAsState()
    if (now.source == NowPlayingSource.MUSIC) {
        val id = now.videoId ?: return null
        return NowPlayingHeart(remember(songs, id) { songs.any { it.videoId == id } }) {
            MusicPlayer.state.value.song?.takeIf { it.videoId == id }?.let(MusicLikes::toggle)
        }
    }
    val named = remember(now.source, now.title, now.subtitle, now.videoId, onAir) { NowPlayingLike.named(now, onAir) }
        ?: return null
    // Keyed, so a new song never shows (or takes out) the liked song before it.
    val liked = key(named) {
        produceState<StoredSong?>(null, songs) {
            value = withContext(Dispatchers.Default) { NowPlayingLike.find(songs, named) }
        }.value
    }
    return NowPlayingHeart(liked != null) {
        if (liked != null) MusicLikes.toggle(liked.toSong())
        else RadioSongLike.like(context, named, exact = now.source == NowPlayingSource.EXTERNAL)
    }
}

internal object NowPlayingLike {
    /** The song named by the station on air or by another app, or null when that isn't known. */
    fun named(now: NowPlayingInfo, onAir: RadioSongLike.OnAir?): TrackMatcher.Target? = when (now.source) {
        NowPlayingSource.RADIO -> onAir?.takeIf { it.songId == now.videoId }?.let { RadioSongLike.parse(it.text) }
        NowPlayingSource.EXTERNAL -> TrackMatcher.Target(now.title, now.subtitle).takeIf { now.subtitle.isNotBlank() }
        NowPlayingSource.MUSIC, NowPlayingSource.ONETUBE -> null
    }

    /** The liked song [named] is: by its exact title and artist, or by what an earlier like found for it. */
    fun find(songs: List<StoredSong>, named: TrackMatcher.Target): StoredSong? {
        val foundId = RadioSongLike.foundId(named)
        val key = MusicMatchKeys.song(named.title, named.artist).takeIf { named.artist.isNotBlank() }
        return songs.firstOrNull {
            it.videoId == foundId || (key != null && it.artist.isNotBlank() && MusicMatchKeys.song(it.title, it.artist) == key)
        }
    }
}
