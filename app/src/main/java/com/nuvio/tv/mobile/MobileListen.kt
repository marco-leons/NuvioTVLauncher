package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.phonelink.TvLinkState
import com.nuvio.tv.core.phonesound.ListenState
import com.nuvio.tv.core.phonesound.PhoneSoundFeature
import com.nuvio.tv.core.phonesound.PhoneSoundPlayer
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlin.math.abs

/** On the remote: listen to the TV on this phone, when the TV allows it. While listening, how it goes and the sound's timing. */
@Composable
internal fun ListenHere(sound: PhoneSoundPlayer, connection: TvLinkState) {
    val state by sound.state.collectAsState()
    val tv = connection as? TvLinkState.Connected
    val offered by produceState(false, tv?.tv?.id, state) {
        value = tv?.features.orEmpty().contains(PhoneSoundFeature.PREFIX) && sound.offered()
    }
    if (!state.listening && !offered) return
    val later by sound.laterMs.collectAsState()
    ListenCard(state, later, onListen = { if (it) sound.start() else sound.stop() }, onLater = sound::setLater)
}

@Composable
internal fun ListenCard(state: ListenState, later: Int, onListen: (Boolean) -> Unit, onLater: (Int) -> Unit) {
    val problem = when (state) {
        ListenState.CONNECTING -> R.string.phone_remote_connecting
        ListenState.WAITING -> R.string.listen_waiting
        ListenState.OUT_OF_REACH -> R.string.listen_out_of_reach
        ListenState.SWITCHED_OFF -> R.string.listen_switched_off
        ListenState.FAILED -> R.string.listen_failed
        ListenState.OFF, ListenState.PLAYING -> null
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg)
            .skinCard(RoundedCornerShape(NuvioTheme.radii.lg), NuvioTheme.colors.BackgroundCard)
            .padding(NuvioTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        if (problem != null) Text(
            stringResource(problem), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary
        )
        NuvioActionButton(
            stringResource(if (state.listening) R.string.listen_stop else R.string.listen_start),
            onClick = { onListen(!state.listening) },
            icon = Icons.Default.Headphones,
            compact = true
        )
        if (state.listening) Timing(later, onLater)
    }
}

/** Headphones that don't say how slow they are leave the sound late: a tap at a time puts it right. */
@Composable
private fun Timing(later: Int, onLater: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RemoteIconButton(Icons.Default.Remove, stringResource(R.string.listen_earlier)) { onLater(later - PhoneSoundPlayer.LATER_STEP_MS) }
        Text(
            when {
                later == 0 -> stringResource(R.string.listen_timing)
                later > 0 -> stringResource(R.string.listen_timing_later, later)
                else -> stringResource(R.string.listen_timing_earlier, abs(later))
            },
            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        RemoteIconButton(Icons.Default.Add, stringResource(R.string.listen_later)) { onLater(later + PhoneSoundPlayer.LATER_STEP_MS) }
    }
}
