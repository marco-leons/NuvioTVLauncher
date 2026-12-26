package com.nuvio.tv.livetv.multiview

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.ui.screens.player.PlayerPlaybackNetworking
import com.nuvio.tv.youtube.NuTubeStreamRefresh
import com.nuvio.tv.youtube.VideoSource
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtKind
import com.nuvio.tv.youtube.YtPlayable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

/**
 * nuTube videos and live streams in Multiview's panes.
 *
 * Panes play channels, so a picked video becomes one. Its link is a placeholder ("nutube-ref:<video id>"):
 * YouTube's real links last a few hours at most, so the pane asks nuTube for them right before it plays.
 * Held in memory only, for the profile that picked the video.
 */
internal object NuTubePanes {
    /** Starts every nuTube pane's channel key. */
    private const val KEY = "nutube:"
    private const val REF = "nutube-ref:"
    private const val SOURCE_ID = "nutube"

    /** A video this close to its end starts over instead of resuming. */
    private const val NEAR_END_MS = 10_000L

    private val _picked = MutableStateFlow<Map<Int, List<LiveChannel>>>(emptyMap())

    /** The videos picked so far, by profile id. */
    val picked: StateFlow<Map<Int, List<LiveChannel>>> = _picked.asStateFlow()

    private val positions = HashMap<String, Long>()

    fun isKey(key: String?): Boolean = key != null && key.startsWith(KEY)

    fun keyOf(videoId: String): String = KEY + videoId

    /** The video a pane's channel stands for; null for every other channel. */
    fun videoIdOf(channel: LiveChannel): String? =
        channel.url.takeIf { it.startsWith(REF) }?.removePrefix(REF)?.takeIf { it.isNotBlank() }

    /** Videos and live streams; not channels, playlists or (upright) Shorts. */
    fun canPlay(item: YtItem): Boolean = item.kind == YtKind.VIDEO && !item.videoId.isNullOrBlank() && !item.isShorts

    /** The pane channel for [item], the same object each time: a changed one would restart its pane. */
    fun pick(profileId: Int, item: YtItem): LiveChannel? =
        if (canPlay(item)) pick(profileId, checkNotNull(item.videoId), item.title, item.author) else null

    @Synchronized
    fun pick(profileId: Int, videoId: String, title: String, author: String?): LiveChannel {
        val mine = _picked.value[profileId].orEmpty()
        mine.firstOrNull { it.key == keyOf(videoId) }?.let { return it }
        val channel = LiveChannel(
            key = keyOf(videoId), sourceId = SOURCE_ID, sourceName = "nuTube", name = title,
            tvgId = null, tvgName = null, logo = null, groupId = SOURCE_ID, group = author.orEmpty(),
            number = 0, url = REF + videoId,
        )
        _picked.value += profileId to (mine + channel)
        return channel
    }

    fun mayPlay(profileId: Int, channel: LiveChannel): Boolean = _picked.value[profileId].orEmpty().any { it == channel }

    /** Remembers where a video was, so a pane that is closed and opened again goes on from there. */
    @Synchronized
    fun savePosition(key: String, positionMs: Long, durationMs: Long) {
        if (durationMs == C.TIME_UNSET) return // Not loaded yet: what was saved before still counts.
        if (positionMs <= 0L || positionMs > durationMs - NEAR_END_MS) positions.remove(key)
        else positions[key] = positionMs
    }

    @Synchronized
    fun startPosition(key: String): Long = positions[key] ?: C.TIME_UNSET

    /**
     * The links to play [videoId] from. [newLinks]: YouTube dropped the ones it was playing;
     * [refused]: with an error that says not to use the same kind again.
     */
    suspend fun lookup(videoId: String, newLinks: Boolean, refused: Boolean): YtPlayable {
        if (refused) NuTubeStreamRefresh.refuseClientOf(videoId)
        if (newLinks || refused) NuTubeStreamRefresh.forget(videoId)
        return (NuTubeStreamRefresh.lookup(videoId) ?: throw IOException("nuTube isn't open")).getOrThrow()
    }

    /** YouTube's own live DASH links don't end in ".mpd", so the player has to be told. */
    fun mimeOf(url: String): String? = if ("/manifest/dash/" in url) MimeTypes.APPLICATION_MPD else null

    /** Plays through the same connection as nuTube's own player (and the VPN, when that is on). */
    @OptIn(UnstableApi::class)
    fun mediaSource(playable: YtPlayable): MediaSource {
        val http = PlayerPlaybackNetworking.createHttpDataSourceFactory(playable.headers)
        return DefaultMediaSourceFactory { VideoSource(http.createDataSource()) }
            .createMediaSource(MediaItem.Builder().setUri(playable.url).setMimeType(mimeOf(playable.url)).build())
    }
}
