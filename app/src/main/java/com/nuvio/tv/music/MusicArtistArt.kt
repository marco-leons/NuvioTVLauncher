package com.nuvio.tv.music

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import java.util.concurrent.ConcurrentHashMap

/**
 * Big artist pictures for Home's Music tiles: what's behind a tile when it's highlighted.
 * A tile's artist is the song's, the album's, the artist pinned, or a random one from a playlist.
 */
object MusicArtistArt {
    private const val SIZE = 1920
    /** Artist id to picture ("" when the artist has none), for as long as the app runs. */
    private val banners = ConcurrentHashMap<String, String>()
    /** Album or playlist browse id to an artist id from it ("" when none). */
    private val collectionArtists = ConcurrentHashMap<String, String>()
    /** A playlist's random artist, by the playlist. */
    private val picked = ConcurrentHashMap<String, String>()

    /** The artist's YouTube Music picture at backdrop size, or null. Call off the main thread. */
    suspend fun banner(artistId: String?): String? {
        if (artistId.isNullOrBlank()) return null
        banners[artistId]?.let { return it.ifEmpty { null } }
        val url = YtMusicRepository.artistLanding(artistId).getOrNull()?.thumbnailUrl?.artworkAt(SIZE)
        banners[artistId] = url.orEmpty()
        return url
    }

    /**
     * One of [songs]' artists: the first for an album, a random one for a playlist. The random
     * pick is kept per playlist ([key]) while the app runs, so the backdrop doesn't change each time Home redraws.
     */
    fun artistOf(songs: List<Song>, random: Boolean, key: String = ""): String? {
        val ids = songs.mapNotNull { it.artistId?.takeIf(String::isNotBlank) }
        if (!random) return ids.firstOrNull()
        picked[key]?.takeIf { it in ids }?.let { return it }
        return ids.randomOrNull()?.also { picked[key] = it }
    }

    /** An album's artist, or a random artist from a playlist page, by its browse id. */
    suspend fun collectionArtist(browseId: String, album: Boolean): String? {
        collectionArtists[browseId]?.let { return it.ifEmpty { null } }
        val songs = if (browseId.startsWith("account:playlist:")) {
            MusicAccountRepository.playlistSongs(browseId.removePrefix("account:playlist:")).getOrNull()
        } else {
            YtMusicRepository.browseSongs(browseId).getOrNull()?.songs
        }.orEmpty()
        val id = artistOf(songs, random = !album)
        collectionArtists[browseId] = id.orEmpty()
        return id
    }

    /** A tile's cover at a size that stays sharp on a TV (only Google-hosted art can be resized). */
    fun tile(url: String?): String? = url.artworkAt(544)

    /** The cover itself at backdrop size, for a tile whose artist isn't known. */
    fun cover(url: String?): String? = url.artworkAt(SIZE)
}
