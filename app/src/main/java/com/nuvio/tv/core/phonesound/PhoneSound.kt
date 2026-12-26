package com.nuvio.tv.core.phonesound

import android.util.Base64
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ExperimentalSwitch
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** The picture on the TV, its sound on a phone that is the TV's remote. Switched on at the TV. */
val LISTEN_ON_PHONE = ExperimentalSwitch("listen_on_phone", R.string.listen_on_phone, R.string.listen_on_phone_sub)

/** A piece of the TV's sound, 16-bit stereo. [ptsUs] is the player's own time of its start; a new [run] follows a jump. */
internal class SoundPiece(val run: Int, val ptsUs: Long, val rate: Int, val pcm: ByteArray) {
    val frames: Int get() = pcm.size / FRAME_BYTES

    fun toJson(): JsonObject = buildJsonObject {
        put("run", run)
        put("pts", ptsUs)
        put("rate", rate)
        put("pcm", Base64.encodeToString(pcm, Base64.NO_WRAP))
    }

    companion object {
        const val TYPE = "sound.pcm"
        const val FRAME_BYTES = 4

        fun from(body: JsonObject): SoundPiece? {
            val pcm = body["pcm"]?.jsonPrimitive?.contentOrNull?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() } ?: return null
            val rate = body["rate"]?.jsonPrimitive?.intOrNull?.takeIf { it in 8_000..192_000 } ?: return null
            return SoundPiece(body["run"]?.jsonPrimitive?.intOrNull ?: return null, body["pts"]?.jsonPrimitive?.longOrNull ?: return null, rate, pcm)
        }
    }
}

/** Where the picture is: at [atUs] on the TV's clock it showed [positionUs], and moves on at [speed] while [playing]. */
internal data class SoundClock(val run: Int, val positionUs: Long, val atUs: Long, val speed: Float, val playing: Boolean) {
    fun positionAt(tvUs: Long): Long = if (playing) positionUs + ((tvUs - atUs) * speed.toDouble()).toLong() else positionUs

    fun toJson(): JsonObject = buildJsonObject {
        put("run", run)
        put("position", positionUs)
        put("at", atUs)
        put("speed", speed)
        put("playing", playing)
    }

    companion object {
        const val TYPE = "sound.clock"

        fun from(body: JsonObject): SoundClock? = SoundClock(
            run = body["run"]?.jsonPrimitive?.intOrNull ?: return null,
            positionUs = body["position"]?.jsonPrimitive?.longOrNull ?: return null,
            atUs = body["at"]?.jsonPrimitive?.longOrNull ?: return null,
            speed = body["speed"]?.jsonPrimitive?.doubleOrNull?.toFloat()?.takeIf { it in 0.1f..8f } ?: 1f,
            playing = body["playing"]?.jsonPrimitive?.booleanOrNull == true
        )
    }
}

/** The TV's side: whether a phone listens, and where the players' sound goes then ([PhoneSoundSink] puts it in). */
internal object PhoneSound {
    private val listening = MutableStateFlow(false)
    private val runs = AtomicInteger()

    /** A phone has the sound now: the TV is silent and its picture runs [BEHIND_US] later. */
    val on: StateFlow<Boolean> = listening

    /** Takes what goes to the phone. Called on the player's thread, so it must return at once. */
    @Volatile private var out: ((type: String, body: () -> JsonObject) -> Unit)? = null

    /** The player sends its sound out in a way that can't be taken along (tunneled playback). */
    @Volatile var outOfReach = false

    fun start(to: (type: String, body: () -> JsonObject) -> Unit) {
        out = to
        listening.value = true
    }

    fun stop() {
        listening.value = false
        out = null
    }

    fun newRun(): Int = runs.incrementAndGet()
    fun send(piece: SoundPiece) { out?.invoke(SoundPiece.TYPE, piece::toJson) }
    fun send(clock: SoundClock) { out?.invoke(SoundClock.TYPE, clock::toJson) }

    /** The clock both ends time by, each its own: the one AudioTrack counts in too. */
    fun nowUs(): Long = System.nanoTime() / 1_000

    /** How much later the picture is shown while a phone listens: time for the sound to travel and for headphones to play it. */
    const val BEHIND_US = 500_000L
}
