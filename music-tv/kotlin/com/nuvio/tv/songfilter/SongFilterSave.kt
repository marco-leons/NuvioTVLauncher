package com.nuvio.tv.songfilter

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicLibrary
import com.nuvio.tv.music.MusicRoundButton
import com.nuvio.tv.music.MusicSpotify
import com.nuvio.tv.music.pendingSpotifyId

/** Save as Playlist on the page of filtered songs, without the ones YouTube Music turned out not to have. */
@Composable
internal fun SongFilterSaveButton(name: String, songs: List<Song>, modifier: Modifier = Modifier) {
    var saved by remember(name) { mutableStateOf(false) }
    MusicRoundButton(
        icon = if (saved) Icons.Default.Check else Icons.Default.PlaylistAdd,
        label = stringResource(if (saved) R.string.song_filter_saved else R.string.song_filter_save),
        named = true, modifier = modifier, active = saved,
        onClick = {
            if (!saved) {
                val missing = MusicSpotify.missing.value
                MusicLibrary.importPlaylist(freeName(name, MusicLibrary.playlists.value.map { it.name }), songs.filterNot { it.pendingSpotifyId in missing })
                saved = true
            }
        }
    )
}

/** [name], or with a number after it: saving under a name in use would replace that playlist. */
internal fun freeName(name: String, taken: List<String>): String =
    (sequenceOf(name) + generateSequence(2) { it + 1 }.map { "$name $it" }).first { one -> taken.none { it.equals(one, ignoreCase = true) } }
