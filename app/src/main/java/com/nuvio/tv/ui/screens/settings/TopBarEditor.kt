package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.components.overlayEdge
import com.nuvio.tv.ui.components.overlayShape
import com.nuvio.tv.ui.components.NUVIO_OVERLAY_HEIGHT
import com.nuvio.tv.ui.screens.home.HomeProfile
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.screens.home.HomeTopBarClock
import com.nuvio.tv.ui.screens.home.HomeTopBarItem
import com.nuvio.tv.ui.screens.home.HomeTopBarOrder
import com.nuvio.tv.ui.screens.home.HomeTopBarWeather
import com.nuvio.tv.ui.screens.home.HomeVpnBadge
import com.nuvio.tv.ui.screens.home.HomeWeather
import com.nuvio.tv.ui.screens.home.LauncherClockVisibility
import com.nuvio.tv.ui.screens.home.LocalHomeProfile
import com.nuvio.tv.ui.screens.home.loadPassthroughInputs
import com.nuvio.tv.ui.screens.home.rememberHiddenClockSpots
import com.nuvio.tv.ui.screens.home.rememberHomeTopBarOrder
import com.nuvio.tv.ui.screens.home.rememberVpnActive
import com.nuvio.tv.ui.screens.home.rememberVpnConfigured
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.components.NuvioActionButton

/**
 * Settings → Launcher → Quick Settings Bar → Arrange Your Info Bar: Home's top bar as it looks, laid out as it is, to put in
 * order and to hide pieces of ([ArrangeStrip]). Down goes to the button that hides or shows the chosen piece. Pieces this TV
 * can't have (no HDMI inputs, no VPN set up) are left out, keeping their place in the order.
 */
@Composable
internal fun TopBarEditor(onDone: () -> Unit) {
    val context = LocalContext.current
    val order = rememberHomeTopBarOrder()
    val hidden = rememberHiddenClockSpots()
    val hasInputs = remember { loadPassthroughInputs(context).isNotEmpty() }
    val vpnOn = rememberVpnActive()
    val hasVpn = rememberVpnConfigured() || vpnOn
    val hasProfile = LocalHomeProfile.current != null
    val together = LauncherClockVisibility.Spot.PROFILE_AS_SETTINGS !in hidden
    val pieces = order.filter {
        when (it) {
            HomeTopBarItem.TV_INPUTS -> hasInputs
            HomeTopBarItem.VPN -> hasVpn
            HomeTopBarItem.PROFILE -> hasProfile && !together
            else -> true
        }
    }

    var chosen by remember { mutableStateOf(HomeTopBarItem.SETTINGS) }
    val isHidden = chosen.hiddenBy in hidden
    val name = stringResource(if (chosen == HomeTopBarItem.SETTINGS && !(hasProfile && together)) R.string.top_bar_settings else chosen.labelRes)
    val spokenName = if (isHidden) stringResource(R.string.top_bar_editor_hidden, name) else name

    NuvioDialog(
        onDismiss = onDone,
        title = stringResource(R.string.launcher_settings_top_bar_order),
        subtitle = stringResource(com.nuvio.tv.mobile.touchHint(R.string.top_bar_editor_hint, R.string.top_bar_editor_hint_touch)),
        width = 800.dp,
        usePlatformDefaultWidth = false
    ) {
        ArrangeStrip(
            pieces = pieces,
            chosen = chosen,
            onChoose = { chosen = it },
            onMoveTo = { HomeTopBarOrder.set(context, order.movedTo(chosen, it)) },
            isHidden = { it.hiddenBy in hidden },
            spokenName = spokenName
        ) { Piece(it, vpnOn, together) }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            Column(Modifier.weight(1f)) {
                Text(spokenName, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
                chosen.note(hasProfile, together)?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary) }
            }
            val spot = chosen.hiddenBy
            // The settings button can't be hidden; with a profile to show, its button splits the two or joins them.
            val splits = chosen == HomeTopBarItem.SETTINGS && hasProfile
            val toggle = {
                if (splits) {
                    if (together) HomeTopBarOrder.set(context, (order - HomeTopBarItem.PROFILE).flatMap { if (it == HomeTopBarItem.SETTINGS) listOf(HomeTopBarItem.PROFILE, it) else listOf(it) })
                    LauncherClockVisibility.setShown(context, LauncherClockVisibility.Spot.PROFILE_AS_SETTINGS, !together)
                } else if (spot != null) LauncherClockVisibility.setShown(context, spot, isHidden)
            }
            NuvioActionButton(
                text = stringResource(
                    when {
                        splits -> if (together) R.string.top_bar_editor_separate else R.string.top_bar_editor_combine
                        spot == null -> R.string.top_bar_editor_always
                        isHidden -> R.string.top_bar_editor_show
                        else -> R.string.top_bar_editor_hide
                    }
                ),
                onClick = toggle,
                enabled = spot != null || splits
            )
            NuvioActionButton(text = stringResource(R.string.cameras_done), onClick = onDone)
        }
    }
}

private fun HomeTopBarItem.note(hasProfile: Boolean, together: Boolean): Int? = when (this) {
    HomeTopBarItem.PROFILE -> R.string.top_bar_editor_profile_note
    HomeTopBarItem.SETTINGS -> if (!hasProfile) null else if (together) R.string.top_bar_editor_together_note else R.string.top_bar_editor_apart_note
    HomeTopBarItem.NOTIFICATIONS -> R.string.top_bar_editor_notifications_note
    HomeTopBarItem.TV_INPUTS -> R.string.top_bar_editor_inputs_note
    HomeTopBarItem.WEATHER -> R.string.top_bar_editor_weather_note
    HomeTopBarItem.VPN -> R.string.top_bar_editor_vpn_note
    else -> null
}

/** A piece of the bar as it looks on Home, with nothing in it to press. */
@Composable
private fun Piece(piece: HomeTopBarItem, vpnOn: Boolean, together: Boolean) {
    when (piece) {
        HomeTopBarItem.NOW_PLAYING -> PieceButton {
            Icon(Icons.Default.MusicNote, contentDescription = null, tint = NuvioTheme.skin.overlayInk, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.launcher_settings_section_now_playing), style = MaterialTheme.typography.labelMedium, color = NuvioTheme.skin.overlayInk, maxLines = 1)
            Icon(Icons.Default.Pause, contentDescription = null, tint = NuvioTheme.skin.overlayInk, modifier = Modifier.size(16.dp))
            Icon(Icons.Default.SkipNext, contentDescription = null, tint = NuvioTheme.skin.overlayInk, modifier = Modifier.size(16.dp))
        }
        HomeTopBarItem.VPN -> HomeVpnBadge(vpnOn)
        HomeTopBarItem.TV_INPUTS -> PieceIcon(Icons.Default.Tv)
        HomeTopBarItem.NOTIFICATIONS -> PieceIcon(Icons.Default.Notifications)
        HomeTopBarItem.PROFILE -> LocalHomeProfile.current?.let { PiecePicture(it) }
        HomeTopBarItem.SETTINGS -> LocalHomeProfile.current?.takeIf { together }?.let { PiecePicture(it) } ?: PieceIcon(Icons.Default.Settings)
        HomeTopBarItem.CLOCK -> HomeTopBarClock()
        HomeTopBarItem.WEATHER -> {
            val now by HomeWeather.now.collectAsState()
            HomeTopBarWeather(now?.icon ?: Icons.Default.Cloud, now?.let { "${it.degrees}°" } ?: "--°")
        }
    }
}

@Composable
private fun PiecePicture(profile: HomeProfile) = Box(Modifier.border(overlayEdge(), CircleShape)) {
    ProfileAvatarCircle(profile.name, profile.colorHex, size = PIECE_HEIGHT, avatarImageUrl = profile.avatarImageUrl, imageCrossfade = false)
}

@Composable
private fun PieceIcon(icon: ImageVector) = PieceButton { Icon(icon, contentDescription = null, tint = NuvioTheme.skin.overlayInk, modifier = Modifier.size(18.dp)) }

@Composable
private fun PieceButton(content: @Composable () -> Unit) {
    val shape = overlayShape()
    Row(
        Modifier
            .height(PIECE_HEIGHT)
            .background(NuvioTheme.skin.overlayButton, shape)
            .border(overlayEdge(), shape)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) { content() }
}

private val PIECE_HEIGHT = NUVIO_OVERLAY_HEIGHT
