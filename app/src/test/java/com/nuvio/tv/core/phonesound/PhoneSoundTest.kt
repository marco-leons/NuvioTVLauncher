package com.nuvio.tv.core.phonesound

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PhoneSoundTest {
    private var position = 0L
    private var takes = true
    private var volume = 1f
    private val sent = mutableListOf<Pair<String, JsonObject>>()
    private val pieces get() = sent.filter { it.first == SoundPiece.TYPE }.map { SoundPiece.from(it.second)!! }
    private val clocks get() = sent.filter { it.first == SoundClock.TYPE }.map { SoundClock.from(it.second)!! }

    private val player = PhoneSoundSink(
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AudioSink::class.java)) { _, method, args ->
            when (method.name) {
                "handleBuffer" -> takes
                "getCurrentPositionUs" -> position
                "setVolume" -> { volume = args[0] as Float; null }
                else -> null
            }
        } as AudioSink
    )

    @After fun quiet() = PhoneSound.stop()

    private fun listen() = PhoneSound.start { type, body -> sent += type to body() }
    private fun format() = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(C.ENCODING_PCM_16BIT).setSampleRate(48_000).setChannelCount(2).build()
    private fun sound(frames: Int) = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN).also { b ->
        repeat(frames * 2) { b.putShort((it % 1000).toShort()) }
        b.flip()
    }

    @Test
    fun `the phone gets each piece once, while the TV is silent and its picture waits`() {
        player.configure(format(), 0, null)
        player.setVolume(0.8f)
        player.play()
        position = 10_000_000
        assertEquals(10_000_000, player.getCurrentPositionUs(false))
        assertTrue(sent.isEmpty())

        listen()
        assertEquals(10_000_000 - PhoneSound.BEHIND_US, player.getCurrentPositionUs(false))
        assertEquals(0f, volume)
        assertEquals(10_000_000 - PhoneSound.BEHIND_US, clocks.single().positionUs)
        assertTrue(clocks.single().playing)

        val buffer = sound(1_920)
        takes = false
        player.handleBuffer(buffer, 10_200_000, 1)
        takes = true
        player.handleBuffer(buffer, 10_200_000, 1)
        val piece = pieces.single()
        assertEquals(10_200_000, piece.ptsUs)
        assertEquals(1_920, piece.frames)
        assertEquals(clocks.single().run, piece.run)

        player.setVolume(0.5f)
        assertEquals(0f, volume)
        PhoneSound.stop()
        assertEquals(10_000_000, player.getCurrentPositionUs(false))
        assertEquals(0.5f, volume)
    }

    @Test
    fun `small buffers go together, and a jump starts anew`() {
        player.configure(format(), 0, null)
        listen()
        var pts = 0L
        repeat(48) { player.handleBuffer(sound(40), pts, 1); pts += 40 * 1_000_000L / 48_000 }
        assertEquals(listOf(1_920), pieces.map { it.frames })
        player.handleBuffer(sound(40), pts, 1)
        player.flush()
        player.handleBuffer(sound(1_920), 60_000_000, 1)
        assertEquals(2, pieces.size)
        assertEquals(60_000_000, pieces[1].ptsUs)
        assertNotEquals(pieces[0].run, pieces[1].run)
    }

    @Test
    fun `pausing says where the picture stopped`() {
        player.configure(format(), 0, null)
        listen()
        player.play()
        position = 5_000_000
        player.getCurrentPositionUs(false)
        player.pause()
        val last = clocks.last()
        assertEquals(false, last.playing)
        assertEquals(last.positionUs, last.positionAt(last.atUs + 9_000_000))
        assertEquals(clocks.first().positionUs + 2_000_000, clocks.first().copy(speed = 2f).positionAt(clocks.first().atUs + 1_000_000))
    }

    @Test
    fun `tunneled sound stays on the TV`() {
        player.enableTunnelingV21()
        listen()
        position = 7
        assertEquals(7, player.getCurrentPositionUs(false))
        assertTrue(PhoneSound.outOfReach)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `surround becomes two channels with every side in its place`() {
        fun mix(vararg channels: Float): Pair<Short, Short> {
            val buffer = ByteBuffer.allocate(channels.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            channels.forEach { buffer.putFloat(it) }
            buffer.flip()
            val out = ByteBuffer.wrap(PhoneSoundSink.stereo16(buffer, C.ENCODING_PCM_FLOAT, channels.size)!!).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0, buffer.position())
            return out.short to out.short
        }
        fun side(p: Pair<Short, Short>) = when { p.first > 0 && p.second > 0 -> "both"; p.first > 0 -> "left"; p.second > 0 -> "right"; else -> "none" }
        fun only(at: Int, of: Int) = side(mix(*FloatArray(of) { if (it == at) 0.5f else 0f }))
        assertEquals(listOf("both"), (0 until 1).map { only(it, 1) })
        assertEquals(listOf("left", "right", "both", "left", "right"), (0 until 5).map { only(it, 5) })
        assertEquals(listOf("left", "right", "both", "none", "left", "right"), (0 until 6).map { only(it, 6) })
        assertEquals(listOf("left", "right", "both", "none", "left", "right", "left", "right"), (0 until 8).map { only(it, 8) })
        assertNull(PhoneSoundSink.stereo16(ByteBuffer.allocate(8), C.ENCODING_AC3, 2))
    }

    @Test
    fun `the TV's clock comes from the quickest answer`() {
        val clock = TvClock()
        assertNull(clock.aheadUs)
        clock.take(askedUs = 0, answeredUs = 100_000, tvUs = 1_090_000)
        clock.take(askedUs = 200_000, answeredUs = 204_000, tvUs = 1_202_000)
        clock.take(askedUs = 300_000, answeredUs = 360_000, tvUs = 1_301_000)
        assertEquals(1_000_000L, clock.aheadUs)
    }

    @Test
    fun `the sound is put right at once at the start, and later only when it stays off`() {
        val aligner = SoundAligner()
        assertEquals(24_000, aligner.correction(500_000, 48_000))
        assertEquals(480, aligner.correction(10_000, 48_000))
        // Settled now: one wrong reading does nothing.
        assertEquals(0, aligner.correction(-60_000, 48_000))
        repeat(SoundAligner.LOOK_AT - 1) { assertEquals(0, aligner.correction(0, 48_000)) }
        repeat(SoundAligner.LOOK_AT - 1) { assertEquals(0, aligner.correction(-30_000, 48_000)) }
        assertEquals(-1_440, aligner.correction(-30_000, 48_000))
        assertEquals(-48_000, aligner.correction(-1_000_000, 48_000))
    }
}
