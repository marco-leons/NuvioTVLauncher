package com.nuvio.tv.core.night

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.nuvio.tv.core.phonesound.PhoneSound
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Night Mode turns loud scenes down, and a phone gets the sound ([PhoneSound]): both only work on decoded sound. */
internal val soundMustBeDecoded: Boolean get() = NightSchedule.lowersLoudScenes.value || PhoneSound.on.value

/** AC-4 has no decoder of ours: decoding it could leave a film without sound, so it stays as it is. */
internal fun canBeDecodedForNight(format: Format): Boolean =
    format.sampleMimeType != MimeTypes.AUDIO_AC4 && format.codecs?.contains("ac-4", ignoreCase = true) != true

/** Live TV's sound with Audio Passthrough on: Dolby and DTS are decoded while [soundMustBeDecoded]. */
internal class NightAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    @Volatile
    var playsUndecoded = false
        private set

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        playsUndecoded = inputFormat.sampleMimeType != MimeTypes.AUDIO_RAW
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun supportsFormat(format: Format): Boolean = !mustDecode(format) && super.supportsFormat(format)

    override fun getFormatSupport(format: Format): Int =
        if (mustDecode(format)) SINK_FORMAT_UNSUPPORTED else super.getFormatSupport(format)

    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport =
        if (mustDecode(format)) AudioOffloadSupport.DEFAULT_UNSUPPORTED else super.getFormatOffloadSupport(format)

    private fun mustDecode(format: Format) =
        soundMustBeDecoded && format.sampleMimeType != MimeTypes.AUDIO_RAW && canBeDecodedForNight(format)
}

/**
 * Whether sound is decoded is settled when it starts, so Night Mode or a phone that listens coming on during Dolby or DTS that goes out
 * undecoded starts the sound again (a short gap). Going off, the next film or channel is soon enough.
 */
internal suspend fun followNightAudio(player: () -> ExoPlayer?, playsUndecoded: () -> Boolean) = coroutineScope {
    for (needed in listOf(NightSchedule.lowersLoudScenes, PhoneSound.on)) launch {
        needed.collect { on ->
            val now = player() ?: return@collect
            if (!on || !playsUndecoded() || C.TRACK_TYPE_AUDIO in now.trackSelectionParameters.disabledTrackTypes) return@collect
            now.setAudioOff(true)
            delay(RESTART_GAP_MS) // The player has to see it off before it's on again.
            now.setAudioOff(false)
        }
    }
}

private const val RESTART_GAP_MS = 150L

private fun ExoPlayer.setAudioOff(off: Boolean) {
    trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, off).build()
}
