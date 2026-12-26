package com.nuvio.tv.mobile

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.cast.CastController
import com.nuvio.tv.core.cast.CastPlayback
import com.nuvio.tv.core.cast.CastState
import com.nuvio.tv.core.cast.PlayTarget
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenSlider

/** The controls of what is cast: its place, play and pause, the volume, and the way back to this phone. */
@Composable
internal fun MobileCastControls(state: CastState, onDismiss: () -> Unit) = MobileSheet(onDismiss) { close ->
    val request = state.request ?: return@MobileSheet
    val playback = state.playback
    Column(
        Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.sm),
        Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterHorizontally
    ) {
        Text(castStatus(state), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (request.art != null) AsyncImage(
            request.art, contentDescription = null, contentScale = ContentScale.Fit,
            modifier = Modifier.heightIn(max = ART_HEIGHT).clip(RoundedCornerShape(NuvioTheme.radii.md))
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(request.title, style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            request.subtitle?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        state.error?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.Error, textAlign = TextAlign.Center) }
        if (request.live) Text(stringResource(R.string.radio_live), style = MaterialTheme.typography.labelLarge, color = NuvioTheme.colors.TextSecondary)
        else SeekLine(playback)
        PlayButtons(state)
        playback.volume?.let { VolumeLine(it) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            NuvioActionButton(
                stringResource(if (request.target is PlayTarget.Music) R.string.cast_listen_here else R.string.cast_watch_here),
                onClick = { close(CastController::takeBack) }, modifier = Modifier.weight(1f), primary = true, maxLines = 2
            )
            NuvioActionButton(stringResource(R.string.cast_stop), onClick = { close(CastController::stop) }, modifier = Modifier.weight(1f), maxLines = 2)
        }
    }
}

@Composable
private fun PlayButtons(state: CastState) {
    val playback = state.playback
    val playing = playback.phase == CastPlayback.Phase.PLAYING
    val seeks = state.request?.live == false
    Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl), verticalAlignment = Alignment.CenterVertically) {
        val songs = state.request?.target is PlayTarget.Music
        if (songs) NuvioRoundButton(Icons.Default.SkipPrevious, stringResource(R.string.music_p2_previous), { CastController.skip(forward = false) })
        else if (seeks) NuvioRoundButton(Icons.Default.Replay10, stringResource(R.string.cast_back_10), { CastController.seekTo(playback.positionMs - BACK_MS) })
        if (state.connecting || playback.phase == CastPlayback.Phase.LOADING) LoadingIndicator()
        else NuvioRoundButton(
            if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
            stringResource(if (playing) R.string.music_p2_pause else R.string.music_action_play), CastController::togglePlay, selected = true
        )
        if (songs) NuvioRoundButton(Icons.Default.SkipNext, stringResource(R.string.music_p2_next), { CastController.skip(forward = true) })
        else if (seeks) NuvioRoundButton(Icons.Default.Forward30, stringResource(R.string.cast_forward_30), { CastController.seekTo(playback.positionMs + FORWARD_MS) })
    }
}

/** The place in the video or song, which a finger moves. The screen follows when it lets go. */
@Composable
private fun SeekLine(playback: CastPlayback) {
    val length = playback.durationMs
    var dragged by remember { mutableStateOf<Long?>(null) }
    val shown = (dragged ?: playback.positionMs).coerceIn(0L, length.coerceAtLeast(0L))
    val name = stringResource(R.string.cast_position)
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth()
                .semantics { contentDescription = name }
                .spokenSlider(shown.toFloat(), 0f..length.coerceAtLeast(1L).toFloat(), FORWARD_MS.toFloat(), clock(shown), enabled = length > 0) { CastController.seekTo(it.toLong()) }
                .mobileSeek(
                    shown, length,
                    onSeekPreview = { by -> dragged = ((dragged ?: playback.positionMs) + by).coerceIn(0L, length) },
                    onSeekCommit = { dragged?.let(CastController::seekTo); dragged = null }
                )
                .padding(vertical = NuvioTheme.spacing.md)
        ) { Line(if (length > 0) shown.toFloat() / length else 0f) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(clock(shown), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
            if (length > 0) Text(clock(length), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
        }
    }
}

@Composable
private fun VolumeLine(volume: Float) {
    var asked by remember { mutableFloatStateOf(volume) }
    val name = stringResource(R.string.cast_volume)
    fun set(to: Float) {
        // In steps: a drag would otherwise send the screen a message for every pixel.
        val step = (to * VOLUME_STEPS).toInt() / VOLUME_STEPS.toFloat()
        if (step != asked) { asked = step; CastController.setVolume(step) }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = NuvioTheme.colors.TextSecondary)
        Box(
            Modifier.weight(1f)
                .semantics { contentDescription = name }
                .spokenSlider(volume, 0f..1f, 1f / VOLUME_STEPS, null, onChange = ::set)
                .mobileScrub(thin = true, onChange = ::set)
        ) { Line(volume) }
    }
}

/** How far a video is, as a thin line along the bottom of the bar. */
@Composable
internal fun CastProgressLine(playback: CastPlayback) =
    Line(if (playback.durationMs > 0) (playback.positionMs.toFloat() / playback.durationMs).coerceIn(0f, 1f) else 0f, thin = true)

@Composable
private fun Line(fraction: Float, thin: Boolean = false) {
    val shape = RoundedCornerShape(NuvioTheme.radii.full)
    Box(Modifier.fillMaxWidth().height(if (thin) NuvioTheme.spacing.xxs else NuvioTheme.spacing.xs).clip(shape).background(NuvioTheme.colors.Border)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(shape).background(NuvioTheme.colors.Secondary))
    }
}

private fun clock(ms: Long): String = DateUtils.formatElapsedTime(ms / 1000)

private const val BACK_MS = 10_000L
private const val FORWARD_MS = 30_000L
private const val VOLUME_STEPS = 20
private val ART_HEIGHT = 200.dp
