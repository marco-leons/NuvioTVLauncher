package com.nuvio.tv.core.phonesound

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Hands a copy of the decoded sound to a phone that listens ([PhoneSound]) before the TV would play it, keeps the TV
 * silent meanwhile, and says the sound is a little less far than it is: the picture follows that, so it waits for the phone.
 */
internal class PhoneSoundSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var format: Format? = null
    private var tunneled = false
    private var volume = 1f
    private var speed = 1f
    private var playing = false
    /** What [PhoneSound.on] was when it was last acted on, on the player's thread. */
    private var sending = false
    private var run = 0

    /** The buffer that is offered again until it is taken whole: copied once. */
    private var offered: ByteBuffer? = null
    private val piece = ByteArrayOutputStream()
    private var piecePtsUs = 0L
    private var pieceFrames = 0
    private var lastPositionUs = AudioSink.CURRENT_POSITION_NOT_SET
    private var lastClockUs = 0L

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        sendPiece()
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
        format = inputFormat
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        follow()
        if (sending && buffer !== offered) {
            offered = buffer
            take(buffer, presentationTimeUs)
        }
        val taken = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (taken) offered = null
        return taken
    }

    private fun take(buffer: ByteBuffer, ptsUs: Long) {
        val now = format?.takeIf { it.sampleMimeType == MimeTypes.AUDIO_RAW } ?: return
        val stereo = stereo16(buffer, now.pcmEncoding, now.channelCount) ?: return
        val expected = piecePtsUs + pieceFrames * 1_000_000L / now.sampleRate
        if (pieceFrames > 0 && abs(ptsUs - expected) > GAP_US) sendPiece()
        if (pieceFrames == 0) piecePtsUs = ptsUs
        piece.write(stereo)
        pieceFrames += stereo.size / SoundPiece.FRAME_BYTES
        if (pieceFrames >= now.sampleRate / PIECES_A_SECOND) sendPiece()
    }

    private fun sendPiece() {
        val rate = format?.sampleRate
        if (pieceFrames > 0 && rate != null) PhoneSound.send(SoundPiece(run, piecePtsUs, rate, piece.toByteArray()))
        piece.reset()
        pieceFrames = 0
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        follow()
        if (sourceEnded) sendPiece()
        val position = super.getCurrentPositionUs(sourceEnded)
        if (!sending || position == AudioSink.CURRENT_POSITION_NOT_SET) return position
        lastPositionUs = position - PhoneSound.BEHIND_US
        if (PhoneSound.nowUs() - lastClockUs >= CLOCK_US) sendClock()
        return lastPositionUs
    }

    private fun sendClock() {
        if (!sending || lastPositionUs == AudioSink.CURRENT_POSITION_NOT_SET) return
        lastClockUs = PhoneSound.nowUs()
        PhoneSound.send(SoundClock(run, lastPositionUs, lastClockUs, speed, playing))
    }

    /** A phone started or stopped listening: only acted on here, between two calls of the player. */
    private fun follow() {
        PhoneSound.outOfReach = tunneled
        val wanted = PhoneSound.on.value && !tunneled
        if (wanted == sending) return
        sending = wanted
        newRun()
        super.setVolume(if (sending) 0f else volume)
    }

    private fun newRun() {
        piece.reset()
        pieceFrames = 0
        offered = null
        lastPositionUs = AudioSink.CURRENT_POSITION_NOT_SET
        lastClockUs = 0L
        run = PhoneSound.newRun()
    }

    override fun setVolume(volume: Float) {
        this.volume = volume
        super.setVolume(if (sending) 0f else volume)
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        speed = playbackParameters.speed
        super.setPlaybackParameters(playbackParameters)
    }

    override fun play() {
        super.play()
        playing = true
        lastClockUs = 0L // The first position after this goes out at once
    }

    override fun pause() {
        super.pause()
        playing = false
        sendClock()
    }

    override fun flush() {
        super.flush()
        if (sending) newRun()
    }

    override fun reset() {
        super.reset()
        playing = false
        if (sending) { sendClock(); newRun() }
    }

    override fun enableTunnelingV21() {
        tunneled = true
        super.enableTunnelingV21()
    }

    override fun disableTunneling() {
        tunneled = false
        super.disableTunneling()
    }

    companion object {
        private const val PIECES_A_SECOND = 25
        private const val CLOCK_US = 250_000L
        private const val GAP_US = 5_000L
        /** Center and surround channels join both sides a little softer. */
        private const val SHARED = 0.707f
        /** Leaves room for what several channels add up to. */
        private const val ROOM = 0.6f

        /** A copy of [buffer] as 16-bit stereo, leaving the buffer as it was; null for a kind of sound it can't read. */
        internal fun stereo16(buffer: ByteBuffer, encoding: Int, channels: Int): ByteArray? {
            val bytes = when (encoding) {
                C.ENCODING_PCM_16BIT -> 2
                C.ENCODING_PCM_24BIT -> 3
                C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4
                else -> return null
            }
            if (channels < 1) return null
            val from = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val start = from.position()
            fun sample(at: Int): Float {
                val i = start + at * bytes
                return when (encoding) {
                    C.ENCODING_PCM_16BIT -> from.getShort(i) / 32768f
                    C.ENCODING_PCM_24BIT -> ((from.get(i).toInt() and 0xff) or ((from.get(i + 1).toInt() and 0xff) shl 8) or (from.get(i + 2).toInt() shl 16)) / 8388608f
                    C.ENCODING_PCM_FLOAT -> from.getFloat(i)
                    else -> from.getInt(i) / 2147483648f
                }
            }
            val frames = from.remaining() / (bytes * channels)
            val out = ByteBuffer.allocate(frames * SoundPiece.FRAME_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            fun put(value: Float) { out.putShort((value.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()) }
            for (frame in 0 until frames) {
                val at = frame * channels
                if (channels <= 2) {
                    put(sample(at))
                    put(sample(at + channels - 1))
                    continue
                }
                var left = sample(at)
                var right = sample(at + 1)
                // Android's order: left, right, center, bass, then the surrounds in pairs. Three and four channels vary: the rest is shared.
                if (channels >= 5) {
                    val center = sample(at + 2) * SHARED
                    left += center
                    right += center
                    for (extra in (if (channels == 5) 3 else 4) until channels) {
                        val value = sample(at + extra) * SHARED
                        val onTheLeft = (extra - (if (channels == 5) 1 else 0)) % 2 == 0
                        if (onTheLeft || channels == 7) left += value // Of 6.1's three, which is the middle one differs
                        if (!onTheLeft || channels == 7) right += value
                    }
                } else for (extra in 2 until channels) {
                    val value = sample(at + extra) * SHARED
                    left += value
                    right += value
                }
                put(left * ROOM)
                put(right * ROOM)
            }
            return out.array()
        }
    }
}
