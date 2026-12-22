package com.nuvio.tv.radio

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.artworkAt

/**
 * Pictures for the song a radio station is playing, from YouTube Music: the song's cover, and the
 * artist's wide header picture as a backdrop (the cover, large, when the artist has none).
 * Home shows them on the playing station's card and behind it.
 */
object RadioOnAirArt {
    data class Art(val title: String, val artist: String, val cover: String?, val backdrop: String?)

    private const val MAX_CACHED = 40
    private val cache = object : LinkedHashMap<String, Art>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Art>?) = size > MAX_CACHED
    }

    /** The song and pictures for the on-air text [onAir] ("Artist - Title"). Null when it can't be read. */
    suspend fun lookup(onAir: String): Art? {
        synchronized(cache) { cache[onAir] }?.let { return it }
        val target = RadioSongLike.parse(onAir) ?: return null
        val song = runCatching { RadioSongLike.find(target) }.getOrNull()
        val artistPicture = song?.artistId?.let { id ->
            YtMusicRepository.artistLanding(id).getOrNull()?.thumbnailUrl.artworkAt(1920)
        }
        val art = Art(
            title = song?.title ?: target.title,
            artist = song?.artist ?: target.artist,
            cover = song?.thumbnailUrl.artworkAt(544),
            backdrop = artistPicture ?: song?.thumbnailUrl.artworkAt(1200)
        )
        // A miss may be a network blip: only a found song is remembered.
        if (song != null) synchronized(cache) { cache[onAir] = art }
        return art
    }
}
