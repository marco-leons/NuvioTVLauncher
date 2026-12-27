package com.nuvio.tv.core.cast

import com.nuvio.tv.core.party.PartyMedia
import com.nuvio.tv.core.party.PartyStream
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Something to play and where to start in it, in a form another device can open: a TV running Nuvio gets one to play
 * what the phone had on, and the phone opens the same one again when playback is taken back.
 */
@Serializable
sealed interface PlayTarget {
    /** The same thing, starting at [positionMs]. What has no place to start from (a live channel) stays as it is. */
    fun at(positionMs: Long): PlayTarget = this

    /** A movie or an episode. Without a [stream] the other device lists its own sources for it. */
    @Serializable
    @SerialName("video")
    data class Video(val media: PartyMedia, val stream: PartyStream? = null, val positionMs: Long = 0L) : PlayTarget {
        override fun at(positionMs: Long) = copy(positionMs = positionMs)
    }

    /** A Live TV channel. [name] finds it on a device whose playlists give it another key; [url] plays it where it isn't listed. */
    @Serializable
    @SerialName("live")
    data class Live(
        val key: String,
        val name: String? = null,
        val url: String? = null,
        val headers: Map<String, String> = emptyMap(),
        val logo: String? = null,
    ) : PlayTarget

    /** A sports event; the device picks the channel it is on. */
    @Serializable
    @SerialName("event")
    data class SportsEvent(val id: String) : PlayTarget

    /** A nuTube video. */
    @Serializable
    @SerialName("nutube")
    data class NuTube(
        val videoId: String,
        val title: String = "",
        val poster: String? = null,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
    ) : PlayTarget {
        override fun at(positionMs: Long) = copy(positionMs = positionMs)
    }

    /** Songs, from the one at [index]. */
    @Serializable
    @SerialName("music")
    data class Music(val songs: List<Track>, val index: Int = 0, val positionMs: Long = 0L) : PlayTarget {
        override fun at(positionMs: Long) = copy(positionMs = positionMs)
    }

    /** One song of [Music]. [uri]: where it plays from, for a podcast's episode. */
    @Serializable
    data class Track(val id: String, val title: String, val artist: String = "", val art: String? = null, val duration: String? = null, val uri: String? = null)
}
