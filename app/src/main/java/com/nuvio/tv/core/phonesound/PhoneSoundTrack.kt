package com.nuvio.tv.core.phonesound

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.PlaybackParams
import android.util.Log

/**
 * Plays the TV's sound on this phone in time with the TV's picture, on a thread of its own: each piece is written when
 * the phone would be heard playing it just as the picture gets there ([SoundAligner]).
 */
internal class PhoneSoundTrack(private val tv: TvClock, private val laterUs: () -> Long) {
    private val pieces = ArrayDeque<SoundPiece>()
    @Volatile var clock: SoundClock? = null
        private set
    @Volatile var lastPieceUs = 0L
        private set
    @Volatile private var active = true

    private val aligner = SoundAligner()
    private var track: AudioTrack? = null
    @Volatile private var run = -1
    private var rate = 0
    private var speed = 1f
    private var written = 0L
    private var emptiedAtNs = 0L
    private var paused = true
    private val stamp = AudioTimestamp()

    private val thread = Thread({
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
        try {
            while (active) step()
        } catch (_: InterruptedException) {
            // Closed
        } catch (e: Exception) {
            Log.w("PhoneSound", "The sound stopped", e)
        } finally {
            track?.release()
        }
    }, "phone-sound")

    fun start() = thread.start()

    fun close() {
        active = false
        thread.interrupt()
    }

    fun take(piece: SoundPiece) = synchronized(pieces) {
        val last = pieces.lastOrNull()
        if (last != null && last.run > piece.run) return@synchronized
        if (last != null && last.run < piece.run) pieces.clear()
        if (pieces.size >= MOST_PIECES) pieces.removeFirst()
        pieces.addLast(piece)
        lastPieceUs = PhoneSound.nowUs()
    }

    fun take(now: SoundClock) {
        if (now.run >= (clock?.run ?: 0)) clock = now
    }

    /** The TV was away and may have started counting anew. */
    fun forget() = synchronized(pieces) {
        pieces.clear()
        clock = null
        run = -1
    }

    private fun step() {
        val now = clock
        val ahead = tv.aheadUs
        val piece = synchronized(pieces) { pieces.firstOrNull() }
        if (now == null || ahead == null || !now.playing) {
            if (!paused) { paused = true; track?.pause() }
            Thread.sleep(IDLE_MS)
            return
        }
        if (piece == null || piece.run != now.run) {
            // Sound of before a jump goes; of after it, it waits for the picture.
            if (piece != null && piece.run < now.run) drop(piece)
            Thread.sleep(IDLE_MS)
            return
        }
        val out = ready(piece, now.speed) ?: return Thread.sleep(500)
        val early = piece.ptsUs - now.positionAt(heardAtUs(out) + ahead) + laterUs()
        val frames = aligner.correction(early, rate)
        when {
            frames > 0 -> {
                val silence = ByteArray(minOf(frames, rate / 10) * SoundPiece.FRAME_BYTES)
                write(out, silence, 0)
            }
            -frames >= piece.frames -> drop(piece)
            else -> {
                write(out, piece.pcm, -frames * SoundPiece.FRAME_BYTES)
                drop(piece)
            }
        }
    }

    private fun drop(piece: SoundPiece) = synchronized(pieces) { if (pieces.firstOrNull() === piece) pieces.removeFirst() }

    private fun write(out: AudioTrack, pcm: ByteArray, from: Int) {
        val done = out.write(pcm, from, pcm.size - from)
        if (done > 0) written += done / SoundPiece.FRAME_BYTES
        else if (done < 0) { out.release(); track = null } // The headphones or the output changed: a new one is made
    }

    private fun ready(piece: SoundPiece, wantedSpeed: Float): AudioTrack? {
        val made = track?.takeIf { piece.rate == rate } ?: run {
            track?.release()
            track = null
            create(piece.rate)?.also { track = it; rate = piece.rate; speed = 1f; emptied(); paused = true } ?: return null
        }
        if (piece.run != run) {
            run = piece.run
            made.pause()
            made.flush()
            emptied()
            paused = true
        }
        if (wantedSpeed != speed) {
            speed = wantedSpeed
            runCatching { made.playbackParams = PlaybackParams().setSpeed(wantedSpeed).setPitch(1f) }
        }
        if (paused) {
            paused = false
            aligner.restart()
            made.play()
        }
        return made
    }

    private fun emptied() {
        written = 0
        emptiedAtNs = System.nanoTime()
    }

    /** When what is written next will be heard, on this phone's clock. */
    private fun heardAtUs(out: AudioTrack): Long {
        val nowUs = PhoneSound.nowUs()
        val known = out.getTimestamp(stamp) && stamp.framePosition in 1..written && stamp.nanoTime > emptiedAtNs
        val heard = if (known) stamp.nanoTime / 1_000 + lengthUs(written - stamp.framePosition)
        else nowUs + lengthUs(written - (out.playbackHeadPosition.toLong() and 0xffffffffL)) + USUAL_DELAY_US
        return maxOf(heard, nowUs)
    }

    private fun lengthUs(frames: Long): Long = (frames.coerceAtLeast(0) * 1_000_000.0 / (rate * speed)).toLong()

    private fun create(rate: Int): AudioTrack? = runCatching {
        val least = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
            )
            .setBufferSizeInBytes(maxOf(least * 2, rate * SoundPiece.FRAME_BYTES / 5))
            .build()
    }.onFailure { Log.w("PhoneSound", "No sound output for $rate Hz", it) }.getOrNull()

    private companion object {
        const val IDLE_MS = 10L
        /** Before the phone can say itself how long its sound takes. */
        const val USUAL_DELAY_US = 50_000L
        const val MOST_PIECES = 250
    }
}
