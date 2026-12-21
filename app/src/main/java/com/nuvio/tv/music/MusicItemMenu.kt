package com.nuvio.tv.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.radio.RadioLibrary
import com.nuvio.tv.radio.RadioSongLike
import com.nuvio.tv.radio.RadioStation
import kotlinx.coroutines.flow.MutableStateFlow

/** What hold OK opened the menu on: a song, a station, or an album, artist or playlist (as its Home pin). */
sealed interface MusicMenuTarget {
    data class ForSong(val song: Song) : MusicMenuTarget
    data class ForStation(val station: RadioStation) : MusicMenuTarget
    data class ForPin(val pin: MusicHomePin) : MusicMenuTarget
}

/**
 * Hold OK on a song, station, album, artist or playlist, in Music or on Home: a small menu with
 * what fits it. Songs: Add to Playlist, Like, Pin to Home. Stations: Favorite, Pin to Home, and for
 * the station playing, the song on air to Liked Songs or a playlist. The rest: Pin to Home.
 * [MusicItemMenuHost] draws it once for the whole app.
 */
object MusicItemMenu {
    internal val target = MutableStateFlow<MusicMenuTarget?>(null)

    fun openSong(song: Song) {
        if (RadioStation.isRadio(song)) RadioLibrary.find(song.videoId.removePrefix(RadioStation.ID_PREFIX))?.let(::openStation)
        else if (song.videoId.isNotBlank()) target.value = MusicMenuTarget.ForSong(song)
    }

    fun openStation(station: RadioStation) {
        target.value = MusicMenuTarget.ForStation(station)
    }

    fun openPin(pin: MusicHomePin) {
        target.value = when (pin.kind) {
            MusicHomePin.KIND_SONG -> pin.song?.let { MusicMenuTarget.ForSong(it.toSong()) }
            MusicHomePin.KIND_STATION -> pin.streamUrl?.let { MusicMenuTarget.ForStation(RadioStation(pin.id, pin.title, it, pin.imageUrl)) }
            else -> MusicMenuTarget.ForPin(pin)
        }
    }

    /** A search result's album, artist or playlist. */
    fun open(item: BrowseItem) = open(ShelfItem(item.title, item.subtitle, item.thumbnailUrl, videoId = null, browseId = item.browseId))

    /** A Music card: a song by its video id, or an album, artist or playlist by its browse id. */
    fun open(item: ShelfItem) {
        val videoId = item.videoId
        if (videoId != null) {
            openSong(Song(videoId = videoId, title = item.title, artist = item.subtitle, thumbnailUrl = item.thumbnailUrl, isVideo = item.isVideo))
            return
        }
        val id = item.browseId?.takeIf { it.isNotBlank() && !it.startsWith("account:group:") } ?: return
        val local = MusicLibrary.playlists.value.firstOrNull { it.id == id }
        target.value = MusicMenuTarget.ForPin(
            when {
                local != null -> MusicHomePin.of(local)
                id.startsWith("UC") -> MusicHomePin(MusicHomePin.KIND_ARTIST, id, item.title, item.subtitle, item.thumbnailUrl)
                else -> MusicHomePin(MusicHomePin.KIND_COLLECTION, id, item.title, item.subtitle, item.thumbnailUrl)
            }
        )
    }
}

/** Draws [MusicItemMenu] when it's open; put once at the app's root. */
@Composable
fun MusicItemMenuHost() {
    val target by MusicItemMenu.target.collectAsState()
    val current = target ?: return
    val context = LocalContext.current
    remember(context) { MusicHomePins.init(context); MusicLibrary.init(context); RadioLibrary.init(context) }
    val pins by MusicHomePins.pins.collectAsState()
    val liked by MusicLibrary.liked.collectAsState()
    val favorites by RadioLibrary.favorites.collectAsState()
    val playback by MusicPlayer.state.collectAsState()
    val playlists by MusicLibrary.playlists.collectAsState()
    var picking by remember(current) { mutableStateOf(false) }
    val first = remember(current, picking) { FocusRequester() }
    fun close() { MusicItemMenu.target.value = null }

    val pin = when (current) {
        is MusicMenuTarget.ForSong -> MusicHomePin.of(current.song)
        is MusicMenuTarget.ForStation -> MusicHomePin.of(current.station.toSong())
        is MusicMenuTarget.ForPin -> current.pin
    }
    // The song a playlist pick or a like goes to: the song itself, or the song on air when it's the station playing.
    val song = when (current) {
        is MusicMenuTarget.ForSong -> current.song
        is MusicMenuTarget.ForStation -> playback.song?.takeIf { it.videoId == current.station.toSong().videoId }
        is MusicMenuTarget.ForPin -> null
    }
    val onAir = current is MusicMenuTarget.ForStation

    Dialog(onDismissRequest = { if (picking) picking = false else close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(first) { runCatching { first.requestFocus() } }
        if (picking && song != null) {
            PlaylistPickerOverlay(
                playlists = playlists,
                firstFocus = first,
                onDismiss = { picking = false },
                onPick = {
                    if (onAir) RadioSongLike.saveOnAir(context, song, it.id) else MusicLibrary.addToPlaylist(it.id, song)
                    close()
                },
                onCreate = {
                    val created = MusicLibrary.createPlaylist()
                    if (onAir) RadioSongLike.saveOnAir(context, song, created.id) else MusicLibrary.addToPlaylist(created.id, song)
                    close()
                }
            )
            return@Dialog
        }
        Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .width(380.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MusicPalette.surfaceRaised)
                    .border(1.dp, MusicPalette.border, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(pin.title, color = MusicPalette.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pin.subtitle.isNotBlank()) {
                    Text(pin.subtitle, color = MusicPalette.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(4.dp))
                var firstSet = false
                fun firstMod(): Modifier = if (firstSet) Modifier else { firstSet = true; Modifier.focusRequester(first) }
                if (current is MusicMenuTarget.ForStation) {
                    val saved = favorites.any { it.id == current.station.id }
                    MenuRow(
                        if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        stringResource(if (saved) R.string.radio_unfavorite_station else R.string.radio_favorite_station),
                        firstMod()
                    ) { RadioLibrary.toggleFavorite(current.station); close() }
                }
                if (song != null) {
                    MenuRow(Icons.Default.Add, stringResource(if (onAir) R.string.music_menu_on_air_to_playlist else R.string.music_p2_add_to_playlist), firstMod()) {
                        picking = true
                    }
                    if (onAir) {
                        MenuRow(Icons.Default.FavoriteBorder, stringResource(R.string.music_menu_on_air_like), firstMod()) {
                            RadioSongLike.likeOnAir(context, song); close()
                        }
                    } else {
                        val isLiked = liked.any { it.videoId == song.videoId }
                        MenuRow(
                            if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            stringResource(if (isLiked) R.string.music_menu_unlike else R.string.music_menu_like),
                            firstMod()
                        ) {
                            val likedNow = MusicLibrary.toggleLike(song)
                            if (song.localUri.isNullOrBlank()) MusicAccountRepository.syncLike(song, likedNow)
                            close()
                        }
                    }
                }
                val pinned = pins.any { it.key == pin.key }
                MenuRow(
                    if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    stringResource(if (pinned) R.string.music_menu_unpin else R.string.music_pin_to_home),
                    firstMod()
                ) { MusicHomePins.toggle(context, pin); close() }
            }
        }
    }
}

/**
 * OK clicks, hold OK opens [onLongClick]. TV remotes send a held OK as repeated key-downs, which
 * a plain long click doesn't see, so the key is handled here (as the mini player does).
 */
internal fun Modifier.musicHoldOk(onClick: () -> Unit, onLongClick: () -> Unit): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    var fired by remember { mutableStateOf(false) }
    this
        .onPreviewKeyEvent { event ->
            val isOk = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
            if (!isOk) return@onPreviewKeyEvent false
            when (event.type) {
                KeyEventType.KeyDown -> {
                    if (event.nativeKeyEvent.repeatCount == 0) {
                        pressed = true
                        fired = false
                    } else if (pressed && !fired) {
                        fired = true
                        onLongClick()
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    if (pressed && !fired) onClick()
                    pressed = false
                    fired = false
                    true
                }
                else -> false
            }
        }
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) MusicPalette.text else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val tint = if (focused) MusicPalette.background else MusicPalette.text
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, color = tint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}
