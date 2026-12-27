package com.nuvio.tv.songfilter

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.nuvio.tv.music.isMissingSpotify
import com.nuvio.tv.music.isUnmatchedSpotify

/**
 * Save as Playlist on the page of filtered songs. The songs are still being found on YouTube Music when the page opens,
 * so it saves once the last one is.
 */
@Composable
internal fun SongFilterSaveButton(name: String, songs: List<Song>, modifier: Modifier = Modifier) {
    var asked by remember(name) { mutableStateOf(false) }
    var saved by remember(name) { mutableStateOf(false) }
    val searching = songs.any { it.isUnmatchedSpotify && !it.isMissingSpotify }
    LaunchedEffect(asked, searching) {
        if (!asked || searching || saved) return@LaunchedEffect
        MusicLibrary.importPlaylist(freeName(name, MusicLibrary.playlists.value.map { it.name }), songs.filterNot { it.isUnmatchedSpotify })
        saved = true
    }
    MusicRoundButton(
        icon = if (saved) Icons.Default.Check else Icons.Default.PlaylistAdd,
        label = stringResource(if (saved) R.string.song_filter_saved else if (asked) R.string.song_filter_saving else R.string.song_filter_save),
        named = true, modifier = modifier, active = saved, onClick = { asked = true }
    )
}

/** [name], or with a number after it: saving under a name in use would replace that playlist. */
internal fun freeName(name: String, taken: List<String>): String =
    (sequenceOf(name) + generateSequence(2) { it + 1 }.map { "$name $it" }).first { one -> taken.none { it.equals(one, ignoreCase = true) } }
