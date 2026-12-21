package com.nuvio.tv.music

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.radio.RadioPlayback
import com.nuvio.tv.radio.RadioStation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * One thing pinned to Home's Your Music row: a song, a radio station, an album or playlist page
 * ([KIND_COLLECTION], by its browse id), an artist (by their channel id) or one of your own
 * playlists ([KIND_PLAYLIST]).
 */
@Serializable
data class MusicHomePin(
    val kind: String,
    val id: String,
    val title: String,
    val subtitle: String = "",
    val imageUrl: String? = null,
    /** A song's own details, so it plays without a lookup. */
    val song: StoredSong? = null,
    /** A station's stream. */
    val streamUrl: String? = null
) {
    val key: String get() = "$kind:$id"

    companion object {
        const val KIND_SONG = "song"
        const val KIND_STATION = "station"
        const val KIND_COLLECTION = "collection"
        const val KIND_PLAYLIST = "playlist"
        const val KIND_ARTIST = "artist"

        /** The song or station playing in Now Playing. */
        fun of(song: Song): MusicHomePin = if (RadioStation.isRadio(song)) {
            MusicHomePin(
                kind = KIND_STATION,
                id = song.videoId.removePrefix(RadioStation.ID_PREFIX),
                title = song.title,
                subtitle = song.artist,
                imageUrl = song.thumbnailUrl,
                streamUrl = song.localUri
            )
        } else {
            MusicHomePin(KIND_SONG, song.videoId, song.title, song.artist, song.thumbnailUrl, with(MusicLibrary) { song.toStored() })
        }

        /** An album, playlist or artist page; null for account shelves, which can't be opened again later. */
        fun of(detail: MusicDetailState): MusicHomePin? {
            if (detail.browseId.isBlank() || detail.browseId.startsWith("account:group:")) return null
            val artist = detail.type == com.music.bitchord.data.model.BrowseType.ARTIST || detail.browseId.startsWith("UC")
            return MusicHomePin(if (artist) KIND_ARTIST else KIND_COLLECTION, detail.browseId, detail.title, detail.subtitle, detail.thumbnailUrl)
        }

        fun of(playlist: StoredPlaylist): MusicHomePin =
            MusicHomePin(KIND_PLAYLIST, playlist.id, playlist.name, "", playlist.songs.firstOrNull()?.thumbnailUrl)
    }
}

/** What's pinned to Home's Your Music row, newest first. Kept on this TV. */
object MusicHomePins {
    private const val PREFS_NAME = "nuvio_music_home_pins"
    private const val KEY_PINS = "pins"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var prefs: SharedPreferences? = null

    private val _pins = MutableStateFlow<List<MusicHomePin>>(emptyList())
    val pins: StateFlow<List<MusicHomePin>> = _pins.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = store
        _pins.value = runCatching {
            json.decodeFromString<List<MusicHomePin>>(store.getString(KEY_PINS, null) ?: "[]")
        }.getOrDefault(emptyList())
    }

    fun isPinned(pin: MusicHomePin): Boolean = _pins.value.any { it.key == pin.key }

    /** Pins [pin], or unpins it if it's on Home already, and says which. */
    fun toggle(context: Context, pin: MusicHomePin) {
        init(context)
        val pinned = isPinned(pin)
        _pins.value = if (pinned) _pins.value.filterNot { it.key == pin.key } else listOf(pin) + _pins.value
        prefs?.edit()?.putString(KEY_PINS, json.encodeToString(_pins.value))?.apply()
        val message = if (pinned) R.string.music_pin_removed else R.string.music_pin_added
        Toast.makeText(context, context.getString(message, pin.title), Toast.LENGTH_SHORT).show()
    }

    /** Plays a pin: the song, the station, the album or playlist from the top, or the artist's top songs. */
    fun play(context: Context, pin: MusicHomePin) {
        MusicPlayer.init(context)
        when (pin.kind) {
            MusicHomePin.KIND_SONG -> pin.song?.let { MusicPlayer.playQueue(listOf(it.toSong()), 0) }
            MusicHomePin.KIND_STATION -> pin.streamUrl?.let { url ->
                RadioPlayback.play(context, listOf(RadioStation(pin.id, pin.title, url, pin.imageUrl)), 0)
            }
            MusicHomePin.KIND_PLAYLIST -> MusicLibrary.playlists.value.firstOrNull { it.id == pin.id }
                ?.let { MusicPlayer.playQueue(it.songs.map(StoredSong::toSong), 0) }
            MusicHomePin.KIND_COLLECTION, MusicHomePin.KIND_ARTIST -> scope.launch {
                val songs = withContext(Dispatchers.IO) {
                    if (pin.kind == MusicHomePin.KIND_ARTIST) {
                        YtMusicRepository.artistPage(pin.id).getOrNull()?.songs
                    } else if (pin.id.startsWith("account:playlist:")) {
                        MusicAccountRepository.init(context)
                        MusicAccountRepository.playlistSongs(pin.id.removePrefix("account:playlist:")).getOrNull()
                    } else {
                        YtMusicRepository.browseSongs(pin.id).getOrNull()?.songs
                    }
                }.orEmpty()
                if (songs.isEmpty()) {
                    Toast.makeText(context, context.getString(R.string.music_pin_open_failed, pin.title), Toast.LENGTH_SHORT).show()
                } else {
                    MusicPlayer.playQueue(songs, 0)
                }
            }
        }
    }
}

/** The Pin to Home button on an album, playlist or Now Playing; shows whether it's pinned. */
@Composable
internal fun MusicPinButton(pin: MusicHomePin, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    remember(context) { MusicHomePins.init(context) }
    val pins by MusicHomePins.pins.collectAsStateWithLifecycle()
    val pinned = pins.any { it.key == pin.key }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .clip(shape)
            .background(if (focused) MusicPalette.text else if (pinned) MusicPalette.accentSoft else MusicPalette.surfaceRaised)
            .border(2.dp, if (focused) MusicPalette.text else if (pinned) MusicPalette.accent else MusicPalette.border, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable { MusicHomePins.toggle(context, pin) }
            .padding(horizontal = 22.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val tint = if (focused) MusicPalette.background else if (pinned) MusicPalette.accent else MusicPalette.text
        Icon(if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = stringResource(if (pinned) R.string.music_pin_on_home else R.string.music_pin_to_home),
            color = tint,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
