package com.nuvio.tv.music

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.radio.RadioLibrary
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.util.rememberLongPressKeyTracker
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
 * what fits it. Songs: Add to Playlist, Like, Pin to Home. Stations: Favorite, Collections, Pin to Home, and for
 * the station playing, the song on air to Liked Songs or a playlist. The rest: Pin to Home.
 * [MusicItemMenuHost] draws it once for the whole app.
 */
object MusicItemMenu {
    internal val target = MutableStateFlow<MusicMenuTarget?>(null)
    internal val collectionsFor = MutableStateFlow<RadioStation?>(null)

    /** The collections menu for [station] on its own (the player's collection button). */
    fun openCollections(station: RadioStation) {
        target.value = null
        collectionsFor.value = station
    }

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
    val collectionsFor by MusicItemMenu.collectionsFor.collectAsState()
    collectionsFor?.let { station ->
        com.nuvio.tv.radio.RadioCollectionsMenu(station, onClose = { MusicItemMenu.collectionsFor.value = null })
        return
    }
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
    LaunchedEffect(first) { runCatching { first.requestFocus() } }

    if (picking && song != null) {
        Dialog(onDismissRequest = { picking = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            PlaylistPickerOverlay(
                playlists = playlists,
                firstFocus = first,
                onDismiss = { picking = false },
                onPick = {
                    close()
                    if (onAir) RadioSongLike.saveOnAir(context, song, it.id) else MusicLibrary.addToPlaylist(it.id, song)
                },
                onCreate = {
                    close()
                    val created = MusicLibrary.createPlaylist()
                    if (onAir) RadioSongLike.saveOnAir(context, song, created.id) else MusicLibrary.addToPlaylist(created.id, song)
                }
            )
        }
        return
    }
    NuvioMenuDialog(title = pin.title, subtitle = pin.subtitle.ifBlank { null }, onDismiss = ::close, onHome = ::close) {
        var firstSet = false
        fun firstMod(): Modifier = if (firstSet) Modifier else { firstSet = true; Modifier.focusRequester(first) }
        if (current is MusicMenuTarget.ForStation) {
            val saved = favorites.any { it.id == current.station.id }
            NuvioMenuRow(
                stringResource(if (saved) R.string.radio_unfavorite_station else R.string.radio_favorite_station),
                onClick = { close(); RadioLibrary.toggleFavorite(current.station) },
                modifier = firstMod()
            )
            NuvioMenuRow(
                stringResource(R.string.radio_collection_add),
                onClick = { MusicItemMenu.openCollections(current.station) },
                modifier = firstMod()
            )
        }
        if (song != null) {
            NuvioMenuRow(
                stringResource(if (onAir) R.string.music_menu_on_air_to_playlist else R.string.music_menu_add_to_playlist),
                onClick = { picking = true },
                modifier = firstMod()
            )
            if (onAir) {
                NuvioMenuRow(
                    stringResource(R.string.music_menu_on_air_like),
                    onClick = { close(); RadioSongLike.likeOnAir(context, song) },
                    modifier = firstMod()
                )
            } else {
                val isLiked = liked.any { it.videoId == song.videoId }
                NuvioMenuRow(
                    stringResource(if (isLiked) R.string.music_menu_unlike else R.string.music_menu_like),
                    onClick = {
                        close()
                        val likedNow = MusicLibrary.toggleLike(song)
                        if (song.localUri.isNullOrBlank()) MusicAccountRepository.syncLike(song, likedNow)
                    },
                    modifier = firstMod()
                )
            }
        }
        val pinned = pins.any { it.key == pin.key }
        NuvioMenuRow(
            stringResource(if (pinned) R.string.music_menu_unpin else R.string.music_pin_to_home),
            onClick = { close(); MusicHomePins.toggle(context, pin) },
            modifier = firstMod()
        )
    }
}

/** OK clicks, hold OK opens [onLongClick]: a held OK comes from a TV remote as repeated key-downs. */
internal fun Modifier.musicHoldOk(onClick: () -> Unit, onLongClick: () -> Unit): Modifier = composed {
    val tracker = rememberLongPressKeyTracker()
    this
        .onPreviewKeyEvent { tracker.handle(it.nativeKeyEvent, ::isSelectKey, onLongClick) }
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
}

private fun isSelectKey(keyCode: Int): Boolean =
    keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER || keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
