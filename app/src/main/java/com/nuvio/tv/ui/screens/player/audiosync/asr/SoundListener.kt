@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player.audiosync.asr

import android.content.Context
import android.os.Process
import android.os.SystemClock
import androidx.media3.common.Format
import com.nuvio.tv.ui.screens.player.SubtitleSyncCue
import com.nuvio.tv.ui.screens.player.audiosync.AudioSampleSink
import com.nuvio.tv.ui.screens.player.audiosync.AudioSubtitleSyncController
import com.nuvio.tv.ui.screens.player.audiosync.AudioSyncDecoder
import com.nuvio.tv.ui.screens.player.audiosync.PlaybackPcmListener
import com.nuvio.tv.ui.screens.player.audiosync.SileroVad
import com.nuvio.tv.ui.screens.player.audiosync.SpeechAnalyzer
import com.nuvio.tv.ui.screens.player.audiosync.SpeechTimeline
import com.nuvio.tv.ui.screens.player.audiosync.SpotConnections
import com.nuvio.tv.ui.screens.player.audiosync.SyncLog

/**
 * Writes down what is said in the film that is playing, on the TV itself. It hears the audio as ExoPlayer loads it, so
 * mostly well before it is played, and nothing is downloaded for it. English only, as the speech model is. Made when the
 * viewer picks these subtitles, and [close]d when they pick others.
 */
internal class SoundListener(private val context: Context, val sourceKey: String, known: List<SubtitleSyncCue>) : AudioSampleSink, PlaybackPcmListener {
    enum class State { GETTING_READY, LISTENING, TOO_SLOW, FAILED }

    private class Stretch(val startMs: Long, val samples: FloatArray) {
        val lengthMs: Long get() = samples.size * 1_000L / SileroVad.SAMPLE_RATE
    }

    @Volatile var state = State.GETTING_READY
        private set
    @Volatile var lines: List<SubtitleSyncCue> = known
        private set
    @Volatile var positionMs = 0L
    /** The audio track being played, as the player names it. */
    @Volatile var audio: Format? = null
        set(value) {
            val other = field != null && value != null && !AudioSubtitleSyncController.matches(field!!, value)
            field = value
            // What was said in another language or cut isn't what is said now.
            if (other) synchronized(lock) { waiting.clear(); timeline.clear(); lines = emptyList(); track++ }
        }

    private val lock = Object()
    private val waiting = ArrayList<Stretch>()
    private val timeline = SpeechTimeline()
    private var track = 0
    @Volatile private var closed = false
    @Volatile private var decoder: AudioSyncDecoder? = null

    init {
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            try { writeDown() } catch (error: Throwable) {
                SyncLog.w("subtitles from sound stopped: ${error.message}")
                state = State.FAILED
            } finally { decoder?.release() }
        }, "NuvioSoundSubtitles").apply { isDaemon = true }.start()
    }

    private val listening get() = !closed && state == State.LISTENING

    private fun writeDown() {
        val weights = AudioSubtitleSyncController.loadWeights(context)
        fun analyzer() = SpeechAnalyzer(SileroVad(weights), timeline).apply { chunkListener = SpeechSegmenter(::heard) }
        decoder = AudioSyncDecoder(analyzer(), analyzer())
        val model = SharedRecognizer.acquire(AsrModel.directory(context), THREADS, lowMemory = SpotConnections.isLowMemoryTv(context))
        try {
            state = State.LISTENING
            val pace = SpeechPace()
            while (true) {
                val (stretch, from) = synchronized(lock) {
                    while (!closed && waiting.isEmpty()) lock.wait()
                    if (closed) return
                    waiting.removeAt(nextStretch(waiting.map { it.startMs }, positionMs) ?: 0) to track
                }
                val started = SystemClock.elapsedRealtime()
                val words = model.transcribe(stretch.samples)
                val took = SystemClock.elapsedRealtime() - started
                val endMs = stretch.startMs + stretch.lengthMs
                synchronized(lock) {
                    if (track == from) lines = withSoundCues(lines, stretch.startMs, endMs, soundCues(stretch.startMs, endMs, words))
                }
                if (pace.tooSlow(stretch.lengthMs, took)) {
                    SyncLog.i("subtitles from sound: this TV can't keep up")
                    state = State.TOO_SLOW
                    return
                }
            }
        } finally {
            SharedRecognizer.release()
        }
    }

    private fun heard(startFrame: Int, samples: FloatArray) {
        synchronized(lock) {
            if (!listening) return
            waiting += Stretch((startFrame * SpeechTimeline.FRAME_DURATION_MS).toLong(), samples)
            // Behind by minutes: what is furthest away can wait until it is heard again.
            while (waiting.sumOf { it.lengthMs } > WAITING_MAX_MS) waiting.remove(waiting.maxBy { kotlin.math.abs(it.startMs - positionMs) })
            lock.notifyAll()
        }
    }

    override fun wantsSamples(format: Format): Boolean = listening && audio?.let { AudioSubtitleSyncController.matches(format, it) } == true

    override fun onSample(format: Format, timeUs: Long, data: ByteArray, offset: Int, size: Int) {
        decoder?.offer(format, timeUs, data, offset, size)
    }

    override fun onDiscontinuity() { decoder?.discontinuity() }

    /** What was loaded before these subtitles were picked, or can't be decoded a second time, is heard as it plays. */
    override fun wantsPlaybackPcm(mediaTimeUs: Long, durationUs: Long): Boolean =
        listening && mediaTimeUs >= 0 && timeline.needsAnalysis(mediaTimeUs, durationUs)

    override fun onPlaybackPcm(mono: FloatArray, frames: Int, sampleRate: Int, mediaTimeUs: Long) {
        decoder?.offerPlaybackPcm(mono, frames, sampleRate, mediaTimeUs)
    }

    fun close() = synchronized(lock) {
        closed = true
        waiting.clear()
        lock.notifyAll()
    }

    private companion object {
        const val THREADS = 2
        /** About 12 MB of sound. */
        const val WAITING_MAX_MS = 3 * 60_000L
    }
}
