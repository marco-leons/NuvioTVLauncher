package com.nuvio.tv.livetv.home

import android.content.Context
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.music.MusicAccountRepository
import com.nuvio.tv.music.MusicArtistArt
import com.nuvio.tv.music.StoredPlaylist
import com.nuvio.tv.music.MusicHomePin
import com.nuvio.tv.music.MusicHomePins
import com.nuvio.tv.music.MusicItemMenu
import com.nuvio.tv.music.MusicLibrary
import com.nuvio.tv.music.MusicNoteTile
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.radio.RadioGlow
import com.nuvio.tv.radio.RadioStation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Home's Music playlist rows, added from Add a row: one of your Music playlists (made on this TV
 * or imported), or the signed-in YouTube Music account's liked songs or one of its playlists, the
 * songs as square tiles. Or Your Music ([PINS]): the songs, stations, albums, artists and playlists
 * pinned in Music. OK plays, hold OK opens the item's menu ([MusicItemMenu]), See all opens Music.
 * Home's other Music rows (Liked Songs, Quick Picks and the rest) are [MusicHomeFeed]'s.
 */
internal object HomeMusicPlaylistRows {
    /** Shared with Home's other Music rows: See all opens Music. */
    const val ADDON = SavedHomeIds.MUSIC_ADDON
    /** [HomeLiveRow.source]: a Music playlist on this TV. */
    const val LOCAL = "playlist:"
    /** [HomeLiveRow.source]: a playlist on the YouTube Music account. */
    const val ACCOUNT = "account:"
    /** [HomeLiveRow.source]: Liked Music on the YouTube Music account. */
    const val ACCOUNT_LIKED = "liked:account"
    /** [HomeLiveRow.source]: Your Music, what you pinned in Music ([MusicHomePins]). */
    const val PINS = "pins"
    /** [HomeLiveRow.sort]: the row in a random order (otherwise the playlist's own, "yours"). */
    const val SHUFFLED = "random"
    private const val CARD = "nuviomusicrow:"

    /** Each playlist row's songs, by row id, as last shown. */
    @Volatile
    private var lists: Map<String, List<Song>> = emptyMap()

    /** Your Music rows' pins, by row id, as last shown. */
    @Volatile
    private var pinLists: Map<String, List<MusicHomePin>> = emptyMap()

    @Volatile
    private var appContext: Context? = null

    fun isCard(id: String): Boolean = id.startsWith(CARD)

    /**
     * By the song's place in the playlist (a song's id can have a ':' and a playlist can hold it
     * twice), then a hash of what's on it, so a card whose place now holds something else is a new card.
     */
    private fun cardId(rowId: String, index: Int, key: String) = "$CARD$rowId:$index:${Integer.toHexString(key.hashCode())}"

    private fun songKey(song: Song) = "song:" + song.videoId

    private fun find(id: String): Pair<List<Song>, Int>? {
        if (!isCard(id)) return null
        val parts = id.removePrefix(CARD).split(':', limit = 3)
        val songs = lists[parts[0]] ?: return null
        val index = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in songs.indices } ?: return null
        return songs to index
    }

    private fun findPin(id: String): MusicHomePin? {
        if (!isCard(id)) return null
        val parts = id.removePrefix(CARD).split(':', limit = 3)
        return pinLists[parts[0]]?.getOrNull(parts.getOrNull(1)?.toIntOrNull() ?: -1)
    }

    /** OK on a card: plays the playlist from that song, or the pin. False for any other card. */
    fun open(id: String): Boolean {
        if (!isCard(id)) return false
        findPin(id)?.let { pin -> appContext?.let { MusicHomePins.play(it, pin) }; return true }
        val (songs, index) = find(id) ?: return true
        val context = appContext ?: return true
        MusicPlayer.init(context)
        MusicPlayer.playQueue(songs, index)
        return true
    }

    /** Hold OK on a card: the song's or pin's menu (playlist, like, pin to Home, as fits). */
    fun longPress(id: String): Boolean {
        if (!isCard(id)) return false
        findPin(id)?.let { MusicItemMenu.openPin(it, fromHome = true); return true }
        val (songs, index) = find(id) ?: return true
        MusicItemMenu.openSong(songs[index], fromHome = true) { open(id) }
        return true
    }

    /** The playlist's name when it was added; shown until you rename the row. */
    fun title(context: Context, row: HomeLiveRow): String =
        if (row.source == PINS) context.getString(R.string.home_rows_music_pins_title)
        else row.label.ifBlank { context.getString(R.string.music_screen_playlist) }

    /** The cards of the playlist rows in [rows] (by row id); a row with no songs is left out. */
    @Composable
    fun rememberRows(rows: List<HomeLiveRow>, names: Map<String, String>): Map<String, CatalogRow> {
        val context = LocalContext.current
        remember(context) {
            MusicLibrary.init(context)
            RadioGlow.init(context)
            appContext = context.applicationContext
        }
        val local by MusicLibrary.playlists.collectAsStateWithLifecycle()
        remember(context) { MusicHomePins.init(context) }
        val pins by MusicHomePins.pins.collectAsStateWithLifecycle()
        val pinRows = remember(rows, pins) {
            rows.filter { it.source == PINS }.associate { it.id to if (it.sort == SHUFFLED) pins.shuffled(rowShuffle(it.id)) else pins }
        }
        val accountIds = remember(rows) {
            rows.mapNotNull { r -> r.source.takeIf { it.startsWith(ACCOUNT) || it == ACCOUNT_LIKED } }.distinct()
        }
        // The account's playlists are read once each time Home shows them (they aren't kept on the TV).
        val account by produceState(initialValue = emptyMap<String, List<Song>>(), accountIds) {
            if (accountIds.isEmpty()) return@produceState
            value = withContext(Dispatchers.IO) {
                MusicAccountRepository.init(context)
                if (!MusicAccountRepository.isSignedIn()) return@withContext emptyMap()
                accountIds.associateWith { source ->
                    if (source == ACCOUNT_LIKED) return@associateWith MusicAccountRepository.library().getOrNull()?.liked.orEmpty()
                    val id = source.removePrefix(ACCOUNT)
                    MusicAccountRepository.playlistSongs(id).getOrNull().orEmpty().ifEmpty {
                        // A private playlist may only open by the card that listed it: list them, then try again.
                        MusicAccountRepository.playlists()
                        MusicAccountRepository.playlistSongs(id).getOrNull().orEmpty()
                    }
                }
            }
        }
        val songsByRow = remember(rows, local, account) {
            rows.associate { r ->
                r.id to (when {
                    r.source.startsWith(ACCOUNT) || r.source == ACCOUNT_LIKED -> account[r.source].orEmpty()
                    else -> local.firstOrNull { it.id == r.source.removePrefix(LOCAL) }?.songs.orEmpty().map { it.toSong() }
                }).let { if (r.sort == SHUFFLED) it.shuffled(rowShuffle(r.id)) else it }
            }
        }
        // Behind a highlighted tile: its artist's picture, loaded after the row shows.
        val art by produceState(initialValue = emptyMap<String, String>(), songsByRow, pinRows, local) {
            value = withContext(Dispatchers.IO) { tileArt(songsByRow, pinRows) }
            value = value + withContext(Dispatchers.IO) { loadArt(songsByRow, pinRows, local) }
        }
        SideEffect {
            lists = songsByRow
            pinLists = pinRows
        }
        return remember(rows, names, songsByRow, pinRows, art) {
            rows.mapNotNull { r ->
                val songs = songsByRow[r.id].orEmpty()
                val rowPins = pinRows[r.id]
                if (songs.isEmpty() && rowPins.isNullOrEmpty()) return@mapNotNull null
                val wide = r.shape == HomeLiveRow.SHAPE_LANDSCAPE
                val name = names[r.id] ?: r.title
                r.id to CatalogRow(
                    addonId = ADDON,
                    addonName = name,
                    addonBaseUrl = ADDON,
                    catalogId = "music:${r.id}",
                    catalogName = name,
                    type = ContentType.MOVIE,
                    items = rowPins?.mapIndexed { i, p -> card(r.id, i, p.key, p.title, p.subtitle, p.imageUrl, art, wide) }
                        // Shuffle shows a random pick from the whole playlist; playing goes on through all of it.
                        ?: songs.let { if (r.sort == SHUFFLED) it.take(SHUFFLE_CARDS) else it }
                            .mapIndexed { i, s -> card(r.id, i, songKey(s), s.title, s.artist, s.thumbnailUrl, art, wide) },
                    isLoading = false,
                    hasMore = false
                )
            }.toMap()
        }
    }

    /** Cards a Shuffle row shows, picked at random from the whole playlist. */
    private const val SHUFFLE_CARDS = 30

    /** Most artist pictures looked up for one row, so a long playlist doesn't fire hundreds of requests. */
    private const val MAX_ART = 30

    /**
     * Each card's artist picture, by what's on it (a pin's key or the song), so it follows the
     * item when the row changes and not its place: the song's artist, the album's, the artist pinned,
     * or a random artist from a playlist. A station's is the notes and glow in its logo's colour.
     */
    private suspend fun loadArt(
        songsByRow: Map<String, List<Song>>,
        pinRows: Map<String, List<MusicHomePin>>,
        local: List<StoredPlaylist>
    ): Map<String, String> {
        val art = HashMap<String, String>()
        for (pins in pinRows.values) pins.forEach { pin ->
            val artist = when (pin.kind) {
                MusicHomePin.KIND_SONG -> pin.song?.artistId
                MusicHomePin.KIND_ARTIST -> pin.id
                MusicHomePin.KIND_COLLECTION -> MusicArtistArt.collectionArtist(pin.id, album = pin.id.startsWith("MPRE"))
                MusicHomePin.KIND_PLAYLIST -> MusicArtistArt.artistOf(
                    local.firstOrNull { it.id == pin.id }?.songs.orEmpty().map { it.toSong() }, random = true, key = pin.key
                )
                else -> null
            }
            val banner = if (pin.kind == MusicHomePin.KIND_STATION) {
                RadioGlow.glowOf(RadioStation(pin.id, pin.title, pin.streamUrl.orEmpty(), pin.imageUrl), pin.imageUrl.orEmpty())
            } else MusicArtistArt.banner(artist)
            banner?.let { art[pin.key] = it }
        }
        for ((rowId, songs) in songsByRow) {
            if (rowId in pinRows) continue
            songs.filter { !it.artistId.isNullOrBlank() }.take(MAX_ART).forEach { song ->
                MusicArtistArt.banner(song.artistId)?.let { art[songKey(song)] = it }
            }
        }
        return art
    }

    /** What's behind the cards without a picture: the glow of their tile, which would otherwise be blown up there. */
    private fun tileArt(songsByRow: Map<String, List<Song>>, pinRows: Map<String, List<MusicHomePin>>): Map<String, String> {
        val pins = pinRows.values.flatten().filterNot { hasPicture(it.imageUrl) }.map { it.key to it.title }
        val songs = songsByRow.values.flatten().filterNot { hasPicture(it.thumbnailUrl) }.map { songKey(it) to it.title }
        return (pins + songs).mapNotNull { (key, title) -> RadioGlow.glowForTile(title)?.let { key to it } }.toMap()
    }

    private fun hasPicture(url: String?) = !url.isNullOrBlank() && !MusicNoteTile.isTile(url)

    private fun card(
        rowId: String, index: Int, key: String, title: String, subtitle: String, image: String?, art: Map<String, String>, wide: Boolean
    ) = MetaPreview(
        id = cardId(rowId, index, key),
        type = ContentType.MOVIE,
        name = title,
        // Music thumbnails come small (60-120 px); ask YouTube for a sharp one.
        poster = MusicArtistArt.tile(image).takeIf(::hasPicture) ?: appContext?.let { MusicNoteTile.uri(it, title) },
        // Shown when that picture doesn't load.
        rawPosterUrl = appContext?.let { MusicNoteTile.uri(it, title) },
        posterShape = if (wide) PosterShape.LANDSCAPE else PosterShape.SQUARE,
        background = art[key] ?: MusicArtistArt.cover(image)?.takeIf { hasPicture(it) },
        logo = null,
        description = subtitle.ifBlank { null },
        releaseInfo = subtitle.ifBlank { null },
        imdbRating = null,
        genres = emptyList()
    )
}

/** A Music row's options: Shuffle (a random order each time Home loads it) or the playlist's own order. */
internal fun LazyListScope.musicRowOptions(row: HomeLiveRow, save: (HomeLiveRow) -> Unit) {
    item(key = "music_order") {
        SettingsToggleRow(
            title = stringResource(R.string.home_rows_music_shuffle),
            subtitle = stringResource(R.string.home_rows_music_shuffle_hint),
            checked = row.sort == HomeMusicPlaylistRows.SHUFFLED,
            onToggle = { save(row.copy(sort = if (row.sort == HomeMusicPlaylistRows.SHUFFLED) "yours" else HomeMusicPlaylistRows.SHUFFLED)) }
        )
    }
}

/** A playlist Add a row can offer: [source] is the row's source, [count] null when not known. */
internal data class MusicPlaylistChoice(val source: String, val name: String, val count: Int?, val fromAccount: Boolean)

/** Holds Add a row's playlist list, and whether its first choice has taken the focus yet. */
internal class MusicPlaylistChoices(val choices: List<MusicPlaylistChoice>, val loading: Boolean) {
    var focusTaken = false
}

/** Liked Songs and your Music playlists, then the YouTube Music account's (read once [wanted] turns true). */
@Composable
internal fun rememberMusicPlaylistChoices(wanted: Boolean): MusicPlaylistChoices {
    val context = LocalContext.current
    remember(context) { MusicLibrary.init(context) }
    val local by MusicLibrary.playlists.collectAsStateWithLifecycle()
    val likedName = stringResource(R.string.music_p2_liked_songs)
    val account by produceState<List<MusicPlaylistChoice>?>(initialValue = null, wanted) {
        if (!wanted) return@produceState
        value = withContext(Dispatchers.IO) {
            MusicAccountRepository.init(context)
            if (!MusicAccountRepository.isSignedIn()) return@withContext emptyList()
            listOf(MusicPlaylistChoice(HomeMusicPlaylistRows.ACCOUNT_LIKED, likedName, null, fromAccount = true)) +
                MusicAccountRepository.playlists().getOrDefault(emptyList()).map {
                    MusicPlaylistChoice(HomeMusicPlaylistRows.ACCOUNT + it.id, it.title, it.count, fromAccount = true)
                }
        }
    }
    return remember(local, account) {
        MusicPlaylistChoices(
            choices = local.map { MusicPlaylistChoice(HomeMusicPlaylistRows.LOCAL + it.id, it.name, it.songs.size, fromAccount = false) } +
                account.orEmpty(),
            loading = account == null
        )
    }
}

/** Add a row's "Music: Your Music" (Choice is the Add a row list's own): the row of what you pinned. */
internal fun LazyListScope.musicPinsChoice(
    position: Int,
    count: Int,
    requester: (String) -> FocusRequester,
    onFocused: (Int, Int) -> Unit,
    onAdd: (HomeLiveRow) -> Unit
) {
    item(key = "music_pins") {
        val title = stringResource(R.string.home_rows_music_pins_title)
        Choice(
            icon = Icons.Default.PushPin,
            title = stringResource(R.string.home_rows_pick_music_pins),
            subtitle = stringResource(R.string.home_rows_pick_music_pins_hint),
            modifier = Modifier.focusRequester(requester("music_pins")),
            onFocused = { onFocused(position, count) },
            onClick = { onAdd(HomeLiveRow.musicPlaylist(HomeMusicPlaylistRows.PINS, title)) }
        )
    }
}

/** Add a row's "Music: A Playlist": opens the playlist list. */
internal fun LazyListScope.musicPlaylistChoice(
    position: Int,
    count: Int,
    requester: (String) -> FocusRequester,
    onFocused: (Int, Int) -> Unit,
    onOpen: () -> Unit
) {
    item(key = "music_playlist") {
        Choice(
            icon = Icons.Default.LibraryMusic,
            title = stringResource(R.string.home_rows_pick_music_playlist),
            subtitle = stringResource(R.string.home_rows_pick_music_playlist_hint),
            opensList = true,
            modifier = Modifier.focusRequester(requester("music_playlist")),
            onFocused = { onFocused(position, count) },
            onClick = onOpen
        )
    }
}

/** Add a row's playlist list: your Music playlists, then the account's under its own heading. */
internal fun LazyListScope.musicPlaylistChoices(
    state: MusicPlaylistChoices,
    first: FocusRequester,
    onFocused: (Int, Int) -> Unit,
    onPick: (MusicPlaylistChoice) -> Unit
) {
    val choices = state.choices
    if (choices.isEmpty()) {
        emptyNote { stringResource(if (state.loading) R.string.home_rows_pick_music_loading else R.string.home_rows_pick_music_none) }
        return
    }
    var accountHeading = false
    choices.forEachIndexed { i, c ->
        if (c.fromAccount && !accountHeading) {
            accountHeading = true
            item(key = "h_account") { Heading(stringResource(R.string.music_home_from_account)) }
        }
        item(key = c.source) {
            if (i == 0) {
                // The account's playlists can arrive after the list opened empty: take the focus then.
                LaunchedEffect(Unit) {
                    if (!state.focusTaken) runCatching { first.requestFocus() }
                    state.focusTaken = true
                }
            }
            Choice(
                icon = null,
                title = c.name,
                subtitle = null,
                value = c.count?.let { pluralStringResource(R.plurals.home_rows_music_songs_count, it, it) },
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                onFocused = { onFocused(i + 1, choices.size) },
                onClick = { onPick(c) }
            )
        }
    }
}
