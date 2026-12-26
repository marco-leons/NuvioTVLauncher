package com.nuvio.tv.mobile

import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.ButtonAction
import com.nuvio.tv.core.homerows.TvHomeFeature
import com.nuvio.tv.core.launcher.MappablePage
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.TvLink
import com.nuvio.tv.core.phonelink.TvLinkState
import com.nuvio.tv.core.phonesound.PhoneSoundPlayer
import com.nuvio.tv.core.tvremote.EverywhereState
import com.nuvio.tv.core.tvremote.RemoteState
import com.nuvio.tv.core.tvremote.TvRemote
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.settings.PhonePairingCode
import com.nuvio.tv.ui.screens.settings.mappablePageName
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface TvRemoteEntryPoint {
    fun tvLink(): TvLink
    fun tvRemote(): TvRemote
    fun phoneSound(): PhoneSoundPlayer
}

/** The phone as the TV's remote. Setting [open] shows it over whatever page is up. */
internal object MobileRemote {
    var open by mutableStateOf(false)
}

/** At the app's root: on a phone the remote, on a TV the code for a phone that wants to be one. */
@Composable
internal fun PhoneRemoteHost() {
    if (!rememberIsPhoneDevice()) PhonePairingCode()
    else if (MobileRemote.open) MobileRemotePage { MobileRemote.open = false }
}

/** What is open over the remote. */
internal sealed interface RemoteStep {
    data object Tvs : RemoteStep
    data object Address : RemoteStep
    data class Pair(val tv: com.nuvio.tv.core.phonelink.LinkedTv) : RemoteStep
    data object Everywhere : RemoteStep
    data object Home : RemoteStep
}

@Composable
private fun MobileRemotePage(onClose: () -> Unit) {
    val context = LocalContext.current
    val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, TvRemoteEntryPoint::class.java) }
    val link = remember { entry.tvLink() }
    val remote = remember { entry.tvRemote() }
    DisposableEffect(remote) {
        val open = remote.open()
        onDispose { open.close() }
    }
    val connection by link.state.collectAsState()
    val chosen by link.selectedId.collectAsState()
    var step by remember { mutableStateOf<RemoteStep?>(RemoteStep.Tvs.takeIf { link.selectedId.value == null }) }
    MobileTouchDialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        RemoteLayout(remote, connection, chosen != null, entry.phoneSound()) { step = it }
        RemoteSteps(step, link, remote) { step = it }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoteLayout(remote: TvRemote, connection: TvLinkState, chosen: Boolean, sound: PhoneSoundPlayer, onStep: (RemoteStep) -> Unit) {
    val state by remote.state.collectAsState()
    val listening by sound.state.collectAsState()
    val connected = connection is TvLinkState.Connected
    val page = remember { FocusRequester() }
    val field = remember { FocusRequester() }
    val typing = WindowInsets.isImeVisible
    var touchpad by rememberRemoteTouchpad()
    // The page has the focus whenever the text field hasn't, so the phone's volume buttons get here
    LaunchedEffect(typing, state.box == null) { if (!typing) requestFocusWhenReady(page) }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(NuvioTheme.colors.Background).systemBarsPadding().imePadding()
            .onPreviewKeyEvent { connected && !listening.listening && remote.takeVolumeKey(it.nativeKeyEvent) }
            .focusRequester(page).focusable() // theme-check: ok: a phone's page, it only listens for the volume buttons
    ) {
        val wide = maxWidth > maxHeight
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            RemoteTop(remote, connection, state, chosen, field, onStep)
            RemoteNotice(connection, state, onStep)
            ListenHere(sound, connection)
            val box = state.box
            val onHome = { onStep(RemoteStep.Home) }.takeIf { (connection as? TvLinkState.Connected)?.features.orEmpty().contains(TvHomeFeature.PREFIX) }
            if (connected && box != null) RemoteTextField(box, remote, field, Modifier.padding(horizontal = NuvioTheme.spacing.lg))
            val pad: @Composable (Modifier) -> Unit = { if (touchpad) RemoteTouchpad(remote, it) else RemoteDpad(remote, it) }
            if (wide) Row(
                Modifier.fillMaxWidth().weight(1f).padding(horizontal = NuvioTheme.spacing.lg).padding(bottom = NuvioTheme.spacing.md),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl), verticalAlignment = Alignment.CenterVertically
            ) {
                pad(Modifier.weight(1f).fillMaxHeight())
                if (!typing) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                    RemoteButtons(remote, touchpad) { touchpad = it }
                    RemotePages(remote, onHome)
                }
            } else {
                pad(Modifier.fillMaxWidth().weight(1f).padding(horizontal = NuvioTheme.spacing.lg))
                if (!typing) {
                    RemoteButtons(remote, touchpad, Modifier.align(Alignment.CenterHorizontally).widthIn(max = 480.dp).padding(horizontal = NuvioTheme.spacing.lg)) { touchpad = it }
                    RemotePages(remote, onHome)
                }
            }
        }
    }
}

/** The way back, the TV everything goes to (a tap: another one), the keyboard and the TV's power. */
@Composable
private fun RemoteTop(remote: TvRemote, connection: TvLinkState, state: RemoteState, chosen: Boolean, field: FocusRequester, onStep: (RemoteStep) -> Unit) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val name = when (connection) {
        is TvLinkState.Connected -> connection.tv.name
        is TvLinkState.Connecting -> connection.tv.name
        is TvLinkState.Reconnecting -> connection.tv.name
        is TvLinkState.NotPaired -> connection.tv.name
        TvLinkState.Off -> null
    }
    val connected = connection is TvLinkState.Connected
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().padding(end = NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        MobileBackButton()
        Column(
            Modifier.weight(1f).clickable(role = Role.Button) { onStep(RemoteStep.Tvs) }.padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs)
        ) {
            Text(
                name ?: stringResource(if (chosen) R.string.phone_remote_title else R.string.phone_remote_choose),
                style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (chosen) Text(
                stringResource(if (connected) R.string.debrid_connected else if (connection is TvLinkState.Connecting) R.string.phone_remote_connecting else R.string.phone_remote_title),
                style = MaterialTheme.typography.bodySmall, color = if (connected) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary, maxLines = 1
            )
        }
        RemoteIconButton(Icons.Default.Keyboard, stringResource(R.string.phone_remote_keyboard)) {
            when {
                state.box != null && connected -> { runCatching { field.requestFocus() }; keyboard?.show() }
                connected && !state.nuvioInFront && state.everywhere == EverywhereState.NOT_PAIRED -> onStep(RemoteStep.Everywhere)
                else -> Toast.makeText(context, R.string.phone_remote_keyboard_help, Toast.LENGTH_LONG).show()
            }
        }
        RemoteIconButton(Icons.Default.PowerSettingsNew, stringResource(R.string.phone_remote_power)) {
            scope.launch { if (!remote.power()) onStep(RemoteStep.Everywhere) }
        }
    }
}

/** What stands between the phone and the TV, and what a tap does about it. */
@Composable
private fun RemoteNotice(connection: TvLinkState, state: RemoteState, onStep: (RemoteStep) -> Unit) {
    val (text, step) = when {
        connection is TvLinkState.Reconnecting -> R.string.phone_remote_reconnecting to null
        connection is TvLinkState.NotPaired -> R.string.phone_remote_pair_again to RemoteStep.Pair(connection.tv)
        connection is TvLinkState.Connected && state.limited -> R.string.phone_remote_limited to RemoteStep.Everywhere
        else -> return
    }
    Text(
        stringResource(text),
        Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg)
            .skinCard(RoundedCornerShape(NuvioTheme.radii.lg), NuvioTheme.colors.BackgroundCard)
            .then(if (step != null) Modifier.clickable(role = Role.Button) { onStep(step) } else Modifier)
            .padding(NuvioTheme.spacing.md)
            .semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary
    )
}

@Composable
private fun RemoteButtons(remote: TvRemote, touchpad: Boolean, modifier: Modifier = Modifier, onTouchpad: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            RemoteKey(remote, KeyEvent.KEYCODE_BACK, Icons.AutoMirrored.Filled.ArrowBack, R.string.action_back)
            RemoteKey(remote, KeyEvent.KEYCODE_HOME, Icons.Default.Home, R.string.nav_home)
            RemoteWideButton(Icons.Default.Settings, R.string.hidden_apps_place_gear) { scope.perform(remote, ButtonAction.OpenQuickSettings) }
            RemoteWideButton(
                if (touchpad) Icons.Default.Gamepad else Icons.Default.TouchApp, if (touchpad) R.string.phone_remote_buttons else R.string.phone_remote_touchpad
            ) { onTouchpad(!touchpad) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            RemoteKey(remote, KeyEvent.KEYCODE_VOLUME_DOWN, Icons.AutoMirrored.Filled.VolumeDown, R.string.phone_remote_volume_down)
            RemoteKey(remote, KeyEvent.KEYCODE_VOLUME_MUTE, Icons.AutoMirrored.Filled.VolumeOff, R.string.camera_mute)
            RemoteKey(remote, KeyEvent.KEYCODE_VOLUME_UP, Icons.AutoMirrored.Filled.VolumeUp, R.string.phone_remote_volume_up)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            RemoteKey(remote, KeyEvent.KEYCODE_MEDIA_REWIND, Icons.Default.FastRewind, R.string.phone_remote_rewind)
            RemoteKey(remote, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, Icons.Default.PlayArrow, R.string.phone_remote_play)
            RemoteKey(remote, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, Icons.Default.FastForward, R.string.phone_remote_forward)
        }
    }
}

/** Straight to a page of Nuvio, also from another app. */
@Composable
private fun RemotePages(remote: TvRemote, onHome: (() -> Unit)?) {
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = NuvioTheme.spacing.lg).padding(bottom = NuvioTheme.spacing.md),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        if (onHome != null) NuvioActionButton(stringResource(R.string.arrange_home_title), onHome, compact = true)
        for ((name, action) in listOf(
            stringResource(R.string.nav_search) to ButtonAction.OpenSearch,
            stringResource(R.string.mui_live_tv) to ButtonAction.OpenLiveTv,
            stringResource(R.string.iptv_simple_live_tv_guide) to ButtonAction.OpenTvGuide,
            stringResource(R.string.apps_title) to ButtonAction.OpenApps,
            mappablePageName(MappablePage.NUTUBE) to ButtonAction.OpenPage(MappablePage.NUTUBE),
            mappablePageName(MappablePage.MUSIC) to ButtonAction.OpenPage(MappablePage.MUSIC),
            stringResource(R.string.nav_library) to ButtonAction.OpenLibrary,
        )) NuvioActionButton(name, onClick = { scope.perform(remote, action) }, compact = true)
    }
}

private fun kotlinx.coroutines.CoroutineScope.perform(remote: TvRemote, action: ButtonAction) = launch {
    try { remote.perform(action.storageKey) } catch (_: PhoneLinkException) { /* The notice on the page says why */ }
}
