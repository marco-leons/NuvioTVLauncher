package com.nuvio.tv.ui.screens.settings

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.network.LineSpeedTest
import com.nuvio.tv.core.player.LIGHTER_SOURCES
import com.nuvio.tv.core.player.StreamThroughputStore
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Experimental › Settings › Check My Device: the internet, the sound and the TV in one go, each with what to change. */
@Composable
internal fun CheckMyDeviceRow() {
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(title = stringResource(R.string.check_device), subtitle = stringResource(R.string.check_device_sub), onClick = { open = true })
    if (!open) return
    NuvioDialog(
        onDismiss = { open = false },
        title = stringResource(R.string.check_device),
        width = 760.dp,
        usePlatformDefaultWidth = false,
        suppressFirstKeyUp = false
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            InternetCheck()
            SoundCheck()
            TestPicturesRow()
            PlaybackTvSetupSection()
        }
    }
}

/** What a speed is enough for. */
internal enum class LineVerdict(@param:StringRes val about: Int) {
    HUGE(R.string.check_device_speed_huge),
    UHD(R.string.check_device_speed_4k),
    HD(R.string.check_device_speed_hd),
    SMALL(R.string.check_device_speed_small);

    companion object {
        fun of(mbps: Double) = when {
            mbps >= 100 -> HUGE
            mbps >= 40 -> UHD
            mbps >= 15 -> HD
            else -> SMALL
        }
    }
}

@Composable
private fun InternetCheck() {
    val context = LocalContext.current
    var run by remember { mutableIntStateOf(0) }
    var testing by remember { mutableStateOf(true) }
    var mbps by remember { mutableStateOf<Double?>(null) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.tryRequestFocus() }
    LaunchedEffect(run) {
        testing = true
        mbps = withTimeoutOrNull(TEST_MS) { runCatching { LineSpeedTest.measureDownloadMbps(context) }.getOrNull() }?.takeIf { it > 0 }
        mbps?.let(StreamThroughputStore::saveBaseline)
        testing = false
    }
    val speed = mbps
    InternetRow(testing, speed, Modifier.focusRequester(first)) { if (!testing) run++ }
    val lighter by remember { LIGHTER_SOURCES.on(context) }.collectAsState()
    var offered by remember { mutableStateOf(false) }
    if (speed != null && LineVerdict.of(speed) != LineVerdict.HUGE && !lighter) offered = true
    // It stays once it was offered, so the switch doesn't disappear from under the highlight.
    if (offered) SettingsToggleRow(
        title = stringResource(R.string.lighter_sources),
        subtitle = stringResource(R.string.check_device_lighter),
        checked = lighter,
        onToggle = { LIGHTER_SOURCES.set(context, !lighter) }
    )
}

@Composable
internal fun InternetRow(testing: Boolean, speed: Double?, modifier: Modifier = Modifier, onTest: () -> Unit) {
    SettingsActionRow(
        title = stringResource(R.string.check_device_internet),
        subtitle = stringResource(
            when {
                testing -> R.string.check_device_internet_testing
                speed == null -> R.string.check_device_internet_failed
                else -> LineVerdict.of(speed).about
            }
        ),
        value = if (testing || speed == null) null else stringResource(R.string.check_device_mbps, speed.roundToInt()),
        onClick = onTest,
        modifier = modifier
    )
}

@Composable
internal fun SoundCheck() {
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf<Job?>(null) }
    @Composable
    fun row(@StringRes title: Int, left: Boolean) = SettingsActionRow(
        title = stringResource(title),
        subtitle = stringResource(R.string.check_device_speaker_sub),
        onClick = {
            playing?.cancel()
            playing = scope.launch { playTone(left) }
        }
    )
    row(R.string.check_device_left, left = true)
    row(R.string.check_device_right, left = false)
}

private const val TEST_MS = 45_000L
private const val TONE_RATE = 48_000
private const val TONE_MS = 1_200L

/** A soft note in one speaker of two, 16-bit stereo: it swells and fades so the speakers don't click. */
internal fun toneSamples(left: Boolean, rate: Int = TONE_RATE, millis: Long = TONE_MS): ShortArray {
    val frames = (rate * millis / 1000).toInt()
    val fade = rate / 20
    return ShortArray(frames * 2).also { out ->
        for (i in 0 until frames) {
            val loud = minOf(1f, i / fade.toFloat(), (frames - 1 - i) / fade.toFloat())
            out[i * 2 + if (left) 0 else 1] = (sin(2 * PI * 440 * i / rate) * loud * 0.25 * Short.MAX_VALUE).toInt().toShort()
        }
    }
}

private suspend fun playTone(left: Boolean) = withContext(Dispatchers.IO) {
    val samples = toneSamples(left)
    val track = runCatching {
        AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(TONE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
    }.getOrNull() ?: return@withContext
    try {
        track.write(samples, 0, samples.size)
        track.play()
        delay(TONE_MS + 300)
    } finally {
        track.release()
    }
}
