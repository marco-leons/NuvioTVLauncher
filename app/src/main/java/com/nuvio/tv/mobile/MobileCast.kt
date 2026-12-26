package com.nuvio.tv.mobile

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.cast.CastController
import com.nuvio.tv.core.cast.CastDevice
import com.nuvio.tv.core.cast.CastPlayback
import com.nuvio.tv.core.cast.CastRequest
import com.nuvio.tv.core.cast.CastState
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.livetv.ui.LiveTvFullscreen
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.navigation.openCastHere
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

/** What a Cast button sends to the screen that is picked. */
internal class CastPick(
    /** What plays now; asked when a screen is picked, before [leave]. */
    val request: () -> CastRequest?,
    /** Stops it here and closes its page. */
    val leave: () -> Unit,
)

/** Casting's sheets, opened from any page. */
internal object MobileCast {
    /** The list of screens is open, for this. */
    var picking by mutableStateOf<((CastDevice) -> Unit)?>(null)
    var controls by mutableStateOf(false)

    /** A Cast button was pressed: straight to the screen in use, or a list to pick one from. */
    fun press(send: (CastDevice) -> Unit) {
        val now = CastController.state.value
        val device = now.device?.takeUnless { now.connecting }
        if (device != null) send(device) else picking = send
    }

    fun press(pick: CastPick) = press { device ->
        val request = pick.request() ?: return@press
        pick.leave()
        CastController.cast(request, device)
        controls = true
    }
}

/** True on a phone or tablet that can cast: the pages show their Cast button then. */
@Composable
internal fun rememberCanCast(): Boolean = rememberIsPhoneDevice() && CastController.state.collectAsState().value.available

/** The Cast button's icon, filled in while something is cast. */
@Composable
internal fun castIcon(): ImageVector = if (CastController.state.collectAsState().value.device != null) Icons.Default.CastConnected else Icons.Default.Cast

/**
 * Casting on a phone or tablet, whatever page is open: it gets ready, shows its sheets and its errors, and opens what
 * is taken back. Held sideways, where there is no bottom bar, the bar of what is cast floats at the bottom.
 */
@Composable
internal fun MobileCastHost(nav: NavHostController) {
    if (!rememberIsPhoneDevice()) return
    val context = LocalContext.current
    val state by CastController.state.collectAsState()
    LaunchedEffect(Unit) { CastController.start(context) }
    LaunchedEffect(nav) {
        CastController.takenBack.collect { request ->
            if (request != null) {
                CastController.takenBack.value = null
                nav.openCastHere(context, request)
            }
        }
    }
    LaunchedEffect(state.error) {
        // The controls show it themselves, while there is something they are open for.
        val error = state.error ?: return@LaunchedEffect
        if (MobileCast.controls && state.request != null) return@LaunchedEffect
        Toast.makeText(context, context.withAppLocale().getString(error), Toast.LENGTH_LONG).show()
        CastController.clearError()
    }
    MobileCast.picking?.let { send -> CastPickerSheet(state, onPick = send, onDismiss = { MobileCast.picking = null }) }
    if (MobileCast.controls && state.request != null) MobileCastControls(state) { MobileCast.controls = false }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val liveFull by LiveTvFullscreen.active.collectAsState()
    if (state.request != null && !rememberUprightLayout() && hasBottomBar(route) && !liveFull) {
        Popup(alignment = Alignment.BottomEnd) {
            Box(Modifier.navigationBarsPadding().padding(NuvioTheme.spacing.lg).widthIn(max = FLOATING_WIDTH).skinPanel(RoundedCornerShape(NuvioTheme.radii.xl))) { CastBarRow(state) }
        }
    }
}

/** What is cast, above the bottom bar; a tap opens its controls. */
@Composable
internal fun MobileCastBar() {
    val state by CastController.state.collectAsState()
    if (state.request == null) return
    Box(Modifier.fillMaxWidth().skinPanel(RectangleShape, border = null, kind = SkinPanelKind.IN_PAGE)) { CastBarRow(state) }
}

@Composable
internal fun CastBarRow(state: CastState) {
    val request = state.request ?: return
    val playing = state.playback.phase == CastPlayback.Phase.PLAYING
    Column(Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.cast_open_controls)) { MobileCast.controls = true }) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
            Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically
        ) {
            if (request.art != null) AsyncImage(
                request.art, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(NuvioTheme.spacing.xxxl).clip(RoundedCornerShape(NuvioTheme.radii.sm)).background(NuvioTheme.colors.BackgroundCard)
            )
            Column(Modifier.weight(1f)) {
                Text(request.title, style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(castStatus(state), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (state.connecting || state.playback.phase == CastPlayback.Phase.LOADING) LoadingIndicator(size = NuvioTheme.spacing.xxl)
            else NuvioRoundButton(
                if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                stringResource(if (playing) R.string.music_p2_pause else R.string.music_action_play), CastController::togglePlay
            )
        }
        if (!request.live) CastProgressLine(state.playback)
    }
}

/** "Playing on Living Room", or that it is still connecting. */
@Composable
internal fun castStatus(state: CastState): String {
    val name = state.device?.name.orEmpty()
    return stringResource(if (state.connecting) R.string.cast_connecting else R.string.cast_playing_on, name)
}

/** The screens on the Wi-Fi, to pick one. They are looked for while this is open. */
@Composable
internal fun CastPickerSheet(state: CastState, onPick: (CastDevice) -> Unit, onDismiss: () -> Unit) {
    DisposableEffect(Unit) {
        CastController.search(true)
        onDispose { CastController.search(false) }
    }
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(NOTHING_FOUND_MS); long = true }
    MobileSheet(onDismiss) { close ->
        Text(
            stringResource(R.string.cast_to), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.sm)
        )
        state.devices.forEach { device ->
            MobileSheetRow(
                if (device.paired) device.name else stringResource(R.string.cast_pair), above = device.name.takeUnless { device.paired },
                onClick = { close { if (device.paired) onPick(device) else MobileRemote.open = true } }
            ) {
                Icon(if (device.kind == CastDevice.Kind.NUVIO_TV) Icons.Default.Tv else Icons.Default.Cast, contentDescription = null, tint = NuvioTheme.colors.TextPrimary)
            }
        }
        if (state.devices.isEmpty()) Row(
            Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.md),
            Arrangement.spacedBy(NuvioTheme.spacing.lg), Alignment.CenterVertically
        ) {
            LoadingIndicator(size = NuvioTheme.spacing.xxl)
            Text(
                stringResource(if (long) R.string.cast_none_found else R.string.cast_searching),
                style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary
            )
        }
    }
}

private const val NOTHING_FOUND_MS = 12_000L
private val FLOATING_WIDTH = 360.dp
