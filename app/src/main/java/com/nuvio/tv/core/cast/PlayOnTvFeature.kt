package com.nuvio.tv.core.cast

import android.content.Context
import android.media.AudioManager
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkFeature
import com.nuvio.tv.core.phonelink.PhoneLinkHost
import com.nuvio.tv.core.phonelink.PhoneLinkPeer
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.livetv.player.LiveTvSource
import com.nuvio.tv.music.MusicSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * The TV's side of Send to TV. `play.start` opens what a phone has on, at its place ([PlayTarget]); `play.pause`,
 * `play.resume`, `play.seek`, `play.skip`, `play.volume` and `play.stop` are the phone's buttons, and `play.take` stops
 * it and answers with what played and where, for the phone to go on with. While it plays the phones get `play.state`
 * every second, and `play.now` when something else has started.
 */
@OptIn(UnstableApi::class)
@Singleton
internal class PlayOnTvFeature @Inject constructor(
    @ApplicationContext private val context: Context,
    private val host: Provider<PhoneLinkHost>,
    private val live: Provider<LiveTvPlaybackController>,
    private val channels: Provider<LiveTvRepository>,
) : PhoneLinkFeature {
    override val prefix = "play"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var source: TvPlaybackSource? = null
    private var reporting: Job? = null

    override suspend fun onMessage(type: String, body: JsonObject, from: PhoneLinkPeer): JsonObject? = withContext(Dispatchers.Main) {
        when (type) {
            "play.start" -> { start(PlayMessages.target(body) ?: throw PhoneLinkException(PhoneLinkException.FAILED)); null }
            "play.resume" -> { source?.setPlaying(true); null }
            "play.pause" -> { source?.setPlaying(false); null }
            "play.seek" -> { body["position"]?.jsonPrimitive?.longOrNull?.let { source?.seekTo(it.coerceAtLeast(0L)) }; null }
            "play.skip" -> { source?.skip(body["forward"]?.jsonPrimitive?.content != "false"); null }
            "play.volume" -> { body["volume"]?.jsonPrimitive?.floatOrNull?.let(::setVolume); null }
            "play.stop" -> { stop(); null }
            "play.take" -> {
                val playing = source ?: throw PhoneLinkException(NOTHING)
                val target = playing.request()?.target?.at(playing.playback().positionMs) ?: throw PhoneLinkException(NOTHING)
                stop()
                PlayMessages.start(target)
            }
            else -> throw PhoneLinkException(PhoneLinkException.UNKNOWN_TYPE)
        }
    }

    private suspend fun start(target: PlayTarget) {
        if (target is PlayTarget.Live) checkChannel(target)
        if (!host.get().showApp()) throw PhoneLinkException(PhoneLinkException.NOT_ON_SCREEN)
        reporting?.cancel()
        TvPlayback.toOpen.value = target
        // Nobody takes it while the profiles or a PIN are on the screen: then it must not open later either.
        if (withTimeoutOrNull(OPEN_MS) { TvPlayback.toOpen.first { it !== target } } == null && TvPlayback.toOpen.compareAndSet(target, null)) {
            throw PhoneLinkException(NOT_READY)
        }
        report(target)
    }

    private suspend fun checkChannel(target: PlayTarget.Live) {
        val all = channels.get().run {
            ensureLoaded(updateCheckDelayMs = 20_000)
            withTimeoutOrNull(CHANNELS_MS) { channels.first { it.isNotEmpty() } }.orEmpty()
        }
        if (all.none { it.key == target.key || it.name.equals(target.name, ignoreCase = true) }) throw PhoneLinkException(NO_CHANNEL)
    }

    private fun sourceFor(target: PlayTarget): TvPlaybackSource? = when (target) {
        is PlayTarget.Video, is PlayTarget.NuTube -> TvPlayback.player
        is PlayTarget.Live, is PlayTarget.SportsEvent -> LiveTvSource(live.get())
        is PlayTarget.Music -> MusicSource
    }

    /** Tells the phones how it goes, until it is over or something else is on. */
    private fun report(target: PlayTarget) {
        source = null
        reporting = scope.launch {
            var told: PlayTarget? = null
            var silent = 0
            var started = false
            while (true) {
                delay(TICK_MS)
                val now = sourceFor(target)
                val request = now?.request()
                source = now?.takeIf { request != null }
                if (now == null || request == null) {
                    // Between two episodes, or while the sources are listed, there is nothing for a while.
                    if (++silent > if (started) GONE_TICKS else NEVER_TICKS) break
                    continue
                }
                started = true
                silent = 0
                val about = request.target.at(0L)
                if (about != told) {
                    if (told != null || about != target.at(0L)) host.get().send("play.now", PlayMessages.now(request))
                    told = about
                }
                host.get().send("play.state", PlayMessages.state(now.playback().copy(volume = volume())))
            }
            source = null
            host.get().send("play.state", PlayMessages.state(CastPlayback()))
        }
    }

    private fun stop() {
        reporting?.cancel()
        source?.stop() ?: return
        source = null
        TvPlayback.toClose.value = true
    }

    private fun volume(): Float? = audio?.takeUnless { it.isVolumeFixed }?.let {
        it.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }

    private fun setVolume(to: Float) {
        val manager = audio ?: return
        val step = Math.round(to.coerceIn(0f, 1f) * manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
        runCatching { manager.setStreamVolume(AudioManager.STREAM_MUSIC, step, AudioManager.FLAG_SHOW_UI) }
    }

    companion object {
        /** The TV shows its profiles or a PIN, so nothing can open. */
        const val NOT_READY = "not_ready"
        const val NO_CHANNEL = "no_channel"
        const val NOTHING = "nothing_playing"
        private const val TICK_MS = 1_000L
        private const val OPEN_MS = 4_000L
        private const val CHANNELS_MS = 4_000L
        private const val GONE_TICKS = 15
        private const val NEVER_TICKS = 180
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface PlayOnTvModule {
    @Binds
    @IntoSet
    fun play(feature: PlayOnTvFeature): PhoneLinkFeature
}
