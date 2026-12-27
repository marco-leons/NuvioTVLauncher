package com.nuvio.tv.music

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.core.cast.CastController
import com.nuvio.tv.core.cast.CastDevice
import com.nuvio.tv.core.cast.CastFailure
import com.nuvio.tv.core.cast.CastMedia
import com.nuvio.tv.core.cast.CastPlayback
import com.nuvio.tv.core.cast.CastProbe
import com.nuvio.tv.core.cast.CastRequest
import com.nuvio.tv.core.cast.CastTypes
import com.nuvio.tv.core.cast.PlayTarget
import com.nuvio.tv.core.cast.TvPlaybackSource
import com.nuvio.tv.mobile.MobileCast
import com.nuvio.tv.podcast.PodcastEpisode
import com.nuvio.tv.radio.RadioStation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Another screen that plays the songs of [MusicPlayerStore]'s queue. */
internal interface MusicRemote {
    fun load(song: Song, positionMs: Long)
    fun toggle()
    fun pause()
    fun seekTo(positionMs: Long)
    fun stop()
}

/** Music on a Cast device: the queue and Music's own buttons stay on the phone, and each song is sent as its turn comes. */
@OptIn(UnstableApi::class)
internal class MusicCast(private val player: MusicPlayerStore) : MusicRemote {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var following: Job? = null

    /** Moves what plays to [device], where it is now. */
    fun start(device: CastDevice) {
        val now = player.state.value
        val song = now.song ?: return
        val position = player.currentPositionMs()
        if (device.kind == CastDevice.Kind.NUVIO_TV) {
            // The TV takes the whole queue and goes through it by itself.
            player.pause()
            val station = RadioStation.isRadio(song)
            CastController.cast(CastRequest(target(position), song.title, song.artist, song.thumbnailUrl, station, position, { error("Plays on the TV itself") }), device)
            MobileCast.controls = true
            return
        }
        val request = request(song, position)
        player.playOn(this)
        player.remoteState(playing = false, buffering = true, positionMs = position, durationMs = now.durationMs)
        CastController.cast(request, device)
        following?.cancel()
        following = scope.launch {
            CastController.state.collect { state ->
                if (state.request?.owner !== this@MusicCast) return@collect end()
                val playback = state.playback
                val playing = playback.phase == CastPlayback.Phase.PLAYING
                player.remoteState(playing, playback.phase == CastPlayback.Phase.LOADING, playback.positionMs, playback.durationMs)
            }
        }
    }

    private fun end() {
        following?.cancel()
        if (player.remote === this) player.playOn(null)
    }

    private fun request(song: Song, positionMs: Long): CastRequest {
        val station = RadioStation.isRadio(song)
        return CastRequest(
            target = target(positionMs),
            title = song.title, subtitle = song.artist, art = song.thumbnailUrl,
            live = station, positionMs = if (station) 0L else positionMs,
            media = { media(song, station) },
            // The queue moves on by itself, with repeat, shuffle and autoplay, and calls load for the song it picks.
            next = { player.next(auto = true); null },
            owner = this,
            skip = { forward -> if (forward) player.next() else player.previous() },
        )
    }

    /** The queue for a TV with Nuvio, and for taking it back. */
    fun target(positionMs: Long): PlayTarget.Music {
        val now = player.state.value
        val from = (now.index - TRACKS_BEFORE).coerceAtLeast(0)
        val songs = now.queue.drop(from).take(MAX_TRACKS).map { PlayTarget.Track(it.videoId, it.title, it.artist, it.thumbnailUrl, it.durationText, it.localUri.takeIf { _ -> PodcastEpisode.isEpisode(it) }) }
        return PlayTarget.Music(songs, (now.index - from).coerceAtLeast(0), positionMs)
    }

    private suspend fun media(song: Song, station: Boolean): CastMedia {
        val saved = MusicEmby.streamUrl(song) ?: song.localUri
        if (!saved.isNullOrBlank()) return CastProbe.media(saved, MusicWebDav.headersFor(saved), live = station).copy(rawTs = false)
        val stream = player.resolveTrackStream(song).getOrElse { throw CastFailure(R.string.cast_error_stream) }
        return CastMedia(stream.url, stream.mimeType ?: CastTypes.of(stream.url) ?: "audio/mp4", stream.headers)
    }

    override fun load(song: Song, positionMs: Long) = CastController.play(request(song, positionMs))

    override fun toggle() = CastController.togglePlay()
    override fun pause() = CastController.pause()
    override fun seekTo(positionMs: Long) = CastController.seekTo(positionMs)
    override fun stop() = CastController.stop()

    companion object {
        /** A long queue is sent from a little before the song that plays. */
        private const val TRACKS_BEFORE = 20
        private const val MAX_TRACKS = 200

        /** Now Playing's Cast button: the songs go to the screen in use or picked, or its controls open when they are there already. */
        fun press(state: MusicPlayerStore.State) {
            val player = MusicPlayer
            if (player.remote != null) MobileCast.controls = true
            else if (state.song != null) MobileCast.press { device -> MusicCast(player).start(device) }
        }

        /** Plays the queue of [target] here from its place: the one that is still there, or a new one. */
        fun takeBack(player: MusicPlayerStore, target: PlayTarget.Music) {
            val track = target.songs.getOrNull(target.index) ?: return
            val here = player.state.value
            if (here.song?.videoId == track.id && here.queue.getOrNull(here.index)?.videoId == track.id) {
                player.jumpTo(here.index, target.positionMs)
                return
            }
            player.playQueue(target.songs.map { Song(videoId = it.id, title = it.title, artist = it.artist, thumbnailUrl = it.art, durationText = it.duration, localUri = it.uri) }, target.index)
            val at = player.state.value.index
            if (target.positionMs > 0) player.jumpTo(at, target.positionMs)
        }
    }
}

/** Music on this TV, for the phone that sent it. */
@OptIn(UnstableApi::class)
internal object MusicSource : TvPlaybackSource {
    override fun request(): CastRequest? {
        val player = MusicRuntime.current?.musicPlayer ?: return null
        val now = player.state.value
        val song = now.song ?: return null
        return CastRequest(MusicCast(player).target(0L), song.title, song.artist, song.thumbnailUrl, RadioStation.isRadio(song), media = { error("Plays on the TV itself") })
    }

    override fun playback(): CastPlayback = InAppMusic.state.value.let {
        val phase = if (it.isBuffering) CastPlayback.Phase.LOADING else if (it.isPlaying) CastPlayback.Phase.PLAYING else CastPlayback.Phase.PAUSED
        CastPlayback(phase, it.positionMs, it.durationMs)
    }

    override fun setPlaying(on: Boolean) { if (InAppMusic.state.value.isPlaying != on) InAppMusic.toggle() }
    override fun seekTo(positionMs: Long) { MusicRuntime.current?.musicPlayer?.seekTo(positionMs) }
    override fun skip(forward: Boolean) = if (forward) InAppMusic.next() else InAppMusic.previous()
    override fun stop() = InAppMusic.pause()
}
