package com.nuvio.tv.radio

import androidx.tv.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicHomePin
import com.nuvio.tv.music.MusicHomePins
import com.nuvio.tv.music.MusicLibrary
import com.nuvio.tv.music.MusicPalette
import com.nuvio.tv.music.MusicPill
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.music.PlaylistPickerOverlay

/**
 * The Radio tab's top bar: the country, then the playing station (name, country) and its buttons (favourite, pin to Home), then the
 * song on air with its buttons (like, add to a playlist). Station and song sit apart, split by a line.
 */
@Composable
internal fun RadioActionBar(
    countryCode: String,
    showCountry: Boolean,
    playingStation: RadioStation?,
    onPickCountry: () -> Unit
) {
    val context = LocalContext.current
    val favorites by RadioLibrary.favorites.collectAsState()
    val homePins by remember { MusicHomePins.init(context); MusicHomePins.pins }.collectAsState()
    val playback by MusicPlayer.state.collectAsState()
    val onAirNow by RadioSongLike.onAir.collectAsState()
    val likeBusy by RadioSongLike.busy.collectAsState()
    val onAir = onAirNow?.takeIf { it.songId == playback.song?.videoId }?.text
    var picking by remember { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (showCountry) {
            MusicPill(
                label = stringResource(
                    R.string.radio_country_button,
                    "${flag(countryCode)}\u2002${RadioLibrary.countryName(countryCode)}".trim()
                ),
                selected = false,
                onClick = onPickCountry
            )
        }
        if (playingStation != null) {
            BarDivider()
            // Which station the heart and pin are for.
            Column(Modifier.widthIn(max = 260.dp)) {
                Text(playingStation.name, color = MusicPalette.text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${flag(playingStation.countryCode)} ${playingStation.place}".trim(),
                    color = MusicPalette.textMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
            val saved = favorites.any { it.id == playingStation.id }
            RadioIconButton(
                icon = if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                description = stringResource(if (saved) R.string.radio_unfavorite_station else R.string.radio_favorite_station),
                active = saved,
                onClick = { RadioLibrary.toggleFavorite(playingStation) }
            )
            val pin = MusicHomePin.of(playingStation.toSong())
            val pinned = homePins.any { it.key == pin.key }
            RadioIconButton(
                icon = Icons.Default.PushPin,
                description = stringResource(if (pinned) R.string.music_pin_on_home else R.string.music_pin_to_home),
                active = pinned,
                onClick = { MusicHomePins.toggle(context, pin) }
            )
        }
        if (onAir != null) {
            BarDivider()
            Column(Modifier.widthIn(max = 300.dp)) {
                Text(stringResource(R.string.radio_on_air_label), color = MusicPalette.textMuted, style = MaterialTheme.typography.labelSmall)
                Text(onAir, color = MusicPalette.text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            RadioIconButton(
                icon = Icons.Default.FavoriteBorder,
                description = stringResource(R.string.radio_like_song_button),
                active = likeBusy,
                onClick = { RadioSongLike.likeOnAir(context, playback.song) }
            )
            RadioIconButton(
                icon = Icons.Default.Add,
                description = stringResource(R.string.music_p2_add_to_playlist),
                active = false,
                onClick = { picking = true }
            )
        }
    }

    if (picking) {
        val song = playback.song
        val playlists by MusicLibrary.playlists.collectAsState()
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
        Dialog(onDismissRequest = { picking = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            PlaylistPickerOverlay(
                playlists = playlists,
                firstFocus = first,
                onDismiss = { picking = false },
                onPick = { RadioSongLike.saveOnAir(context, song, it.id); picking = false },
                onCreate = { RadioSongLike.saveOnAir(context, song, MusicLibrary.createPlaylist().id); picking = false },
                onLiked = { RadioSongLike.likeOnAir(context, song); picking = false }
            )
        }
    }
}

@Composable
private fun BarDivider() {
    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(26.dp).background(MusicPalette.border))
}

/** A round icon-only button, white when focused, accent when on. */
@Composable
internal fun RadioIconButton(icon: ImageVector, description: String, active: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(
                when {
                    focused -> MusicPalette.text
                    active -> MusicPalette.accentSoft
                    else -> MusicPalette.surface
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = when {
                focused -> MusicPalette.background
                active -> MusicPalette.accent
                else -> MusicPalette.text
            },
            modifier = Modifier.size(20.dp)
        )
    }
}
