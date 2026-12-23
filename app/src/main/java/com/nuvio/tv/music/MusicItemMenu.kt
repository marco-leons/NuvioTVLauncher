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
 * what fits it. Songs: Add to Playlist, Like, Pin to Your Music. Stations: Favorite, Collections, Pin to Your Music,
 * and for the station playing, the song on air to Liked Songs or a playlist. The rest: Pin to Your Music.
 * Opened from Home, a song also gets Open in Music and a station Open in Radio.
 * [MusicItemMenuHost] draws it once for the whole app.
 */
object MusicItemMenu {
    internal val target = MutableStateFlow<MusicMenuTarget?>(null)
    internal val collectionsFor = MutableStateFlow<RadioStation?>(null)
    /** The menu was opened on Home, so it offers to open Music or Radio. */
    internal val fromHome = MutableStateFlow(false)
    /** What OK does on the Home card the menu was opened on (plays its row from there); Open in Music uses it. */
    private var homePlay: (() -> Unit)? = null

    /** The collections menu for [station] on its own (the player's collection button). */
    fun openCollections(station: RadioStation) {
        target.value = null
        collectionsFor.value = station
    }

    /** [play] is what OK does on the Home card it was opened on, so Open in Music plays the song in its row. */
    fun openSong(song: Song, fromHome: Boolean = false, play: (() -> Unit)? = null) {
        if (RadioStation.isRadio(song)) RadioLibrary.find(song.videoId.removePrefix(RadioStation.ID_PREFIX))?.let { openStation(it, fromHome) }
        else if (song.videoId.isNotBlank()) { show(MusicMenuTarget.ForSong(song), fromHome); homePlay = play }
    }

    /** Open in Music: plays [song] unless it's already playing, then opens Music's Now Playing. */
    internal fun openInMusic(context: android.content.Context, song: Song) {
        MusicPlayer.init(context)
        if (MusicPlayer.state.value.song?.videoId != song.videoId) homePlay?.invoke() ?: MusicPlayer.playQueue(listOf(song), 0)
        com.nuvio.tv.core.media.NowPlaying.openMusicPlayer()
    }

    fun openStation(station: RadioStation, fromHome: Boolean = false) {
        show(MusicMenuTarget.ForStation(station), fromHome)
    }

    fun openPin(pin: MusicHomePin, fromHome: Boolean = false) {
        show(when (pin.kind) {
            MusicHomePin.KIND_SONG -> pin.song?.let { MusicMenuTarget.ForSong(it.toSong()) }
            MusicHomePin.KIND_STATION -> pin.streamUrl?.let { MusicMenuTarget.ForStation(RadioStation(pin.id, pin.title, it, pin.imageUrl)) }
            else -> MusicMenuTarget.ForPin(pin)
        }, fromHome)
    }

    private fun show(menu: MusicMenuTarget?, home: Boolean) {
        fromHome.value = home
        homePlay = null
        target.value = menu
    }

    /** A search result's album, artist or playlist. */
    fun open(item: BrowseItem) = open(ShelfItem(item.title, item.subtitle, item.thumbnailUrl, videoId = null, browseId = item.browseId))

    /**
     * A Music card: an album, playlist or mix by its browse id (even when it carries a preview song),
     * a song by its video id, or an artist by its browse id.
     */
    fun open(item: ShelfItem) {
        collectionId(item.browseId)?.let { id ->
            show(MusicMenuTarget.ForPin(MusicHomePin(MusicHomePin.KIND_COLLECTION, id, item.title, item.subtitle, item.thumbnailUrl)), false)
            return
        }
        val videoId = item.videoId
        if (videoId != null) {
            openSong(Song(videoId = videoId, title = item.title, artist = item.subtitle, thumbnailUrl = item.thumbnailUrl, isVideo = item.isVideo))
            return
        }
        val id = item.browseId?.takeIf { it.isNotBlank() && !it.startsWith("account:group:") } ?: return
        val local = MusicLibrary.playlists.value.firstOrNull { it.id == id }
        fromHome.value = false
        target.value = MusicMenuTarget.ForPin(
            when {
                local != null -> MusicHomePin.of(local)
                id.startsWith("UC") -> MusicHomePin(MusicHomePin.KIND_ARTIST, id, item.title, item.subtitle, item.thumbnailUrl)
                else -> MusicHomePin(MusicHomePin.KIND_COLLECTION, id, item.title, item.subtitle, item.thumbnailUrl)
            }
        )
    }
}

/** A YouTube Music album, playlist or mix id, as Music opens it ("VL" in front of a bare playlist id); null for the rest. */
private fun collectionId(browseId: String?): String? {
    val id = browseId ?: return null
    return when {
        id.startsWith("account:playlist:") || id.startsWith("VL") || id.startsWith("MPRE") -> id
        id.startsWith("PL") || id.startsWith("OLAK5uy_") || id.startsWith("RD") -> "VL$id"
        else -> null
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
    val fromHome by MusicItemMenu.fromHome.collectAsState()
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
                        MusicLikes.toggle(song)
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
        if (fromHome && current !is MusicMenuTarget.ForPin) {
            NuvioMenuRow(
                stringResource(if (onAir) R.string.music_menu_open_in_radio else R.string.music_menu_open_in_music),
                onClick = {
                    close()
                    if (onAir) com.nuvio.tv.core.media.NowPlaying.openRadio() else song?.let { MusicItemMenu.openInMusic(context, it) }
                },
                modifier = firstMod()
            )
        }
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
