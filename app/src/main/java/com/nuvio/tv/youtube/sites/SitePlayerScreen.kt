package com.nuvio.tv.youtube.sites

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.KeepScreenAwake
import com.nuvio.tv.mobile.MobileFullscreenLandscape
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.youtube.Message
import com.nuvio.tv.youtube.NuTubeColors
import com.nuvio.tv.youtube.focusSoon
import com.nuvio.tv.youtube.twitch.BUTTONS_WIDTH
import com.nuvio.tv.youtube.twitch.OPTION_KEYS
import com.nuvio.tv.youtube.twitch.PANEL_ROW_SCALE
import com.nuvio.tv.youtube.twitch.PANEL_WIDTH
import com.nuvio.tv.youtube.twitch.PLAY_KEYS
import com.nuvio.tv.youtube.twitch.Pointer
import com.nuvio.tv.youtube.twitch.WebPicture
import com.nuvio.tv.youtube.twitch.press
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/*
 * A Dailymotion video or a Kick channel in the site's own web player (SitePlayer). As with Twitch, nothing of ours
 * covers it: the options stand beside it.
 */

internal fun NavGraphBuilder.sitePlayer(nav: NavHostController) = composable(
    Screen.SitePlayer.route,
    arguments = listOf(
        navArgument("site") { type = NavType.StringType },
        navArgument("id") { type = NavType.StringType },
        navArgument("name") { type = NavType.StringType; defaultValue = "" }
    )
) { entry ->
    val id = entry.arguments?.getString("id").orEmpty()
    val site = VideoSite.of(entry.arguments?.getString("site")) ?: return@composable
    SitePlayerScreen(site, id, entry.arguments?.getString("name").orEmpty().ifBlank { id }) { nav.popBackStack() }
}

@Composable
internal fun SitePlayerScreen(site: VideoSite, id: String, name: String, onBack: () -> Unit) {
    MobileFullscreenLandscape()
    var attempt by remember { mutableIntStateOf(0) }
    key(site, id, attempt) { Stage(site, id, name, onBack) { attempt++ } }
}

@Composable
private fun Stage(site: VideoSite, id: String, name: String, onBack: () -> Unit, onRetry: () -> Unit) {
    val context = LocalContext.current
    val player = remember { SitePlayer(context, if (site == VideoSite.KICK) KickChannels.player(id) else Dailymotion.player(id)) }
    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleStartEffect(player) {
        player.resume()
        onStopOrDispose { player.suspend() }
    }
    LaunchedEffect(player) {
        while (isActive) {
            player.look()
            delay(1_000)
        }
    }
    KeepScreenAwake(player.playing)
    if (player.failed) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focusSoon(focus) }
        Message(
            stringResource(R.string.nutube_twitch_failed, name),
            stringResource(R.string.nutube_twitch_failed_detail),
            stringResource(R.string.nutube_try_again),
            actionFocus = focus,
            onAction = onRetry
        )
        return
    }
    if (rememberIsPhoneDevice()) PhoneStage(player, onBack) else TvStage(player, name, canStep = site != VideoSite.KICK)
}

/** The video, and what the remote does with it: OK opens the options beside it, Left and Right go back and on. */
@Composable
private fun TvStage(player: SitePlayer, name: String, canStep: Boolean) {
    var options by remember { mutableStateOf(false) }
    var pointing by remember { mutableStateOf(false) }
    val stage = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    LaunchedEffect(options, pointing) { focusSoon(if (options) first else stage) }
    BackHandler(enabled = options || pointing) {
        options = false
        pointing = false
    }
    Row(
        Modifier.fillMaxSize().background(NuTubeColors.Shade).onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            if (key.keyCode !in PLAY_KEYS) return@onPreviewKeyEvent false
            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) when (key.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY -> player.play()
                KeyEvent.KEYCODE_MEDIA_PAUSE -> player.pause()
                else -> if (player.playing) player.pause() else player.play()
            }
            true
        }
    ) {
        Box(
            Modifier.weight(1f).fillMaxHeight().focusRequester(stage)
                .onPreviewKeyEvent { event ->
                    val key = event.nativeKeyEvent
                    if (pointing || key.keyCode !in OPTION_KEYS) return@onPreviewKeyEvent false
                    val sideways = key.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || key.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    if (sideways && canStep) {
                        if (key.action == KeyEvent.ACTION_DOWN) player.step(forward = key.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
                    } else if (key.action == KeyEvent.ACTION_UP) options = true // On the way up, so the same press doesn't also pick the first option.
                    true
                }
                .focusable(!options) // theme-check: ok: the video itself; a phone gets PhoneStage
        ) {
            player.view?.let { WebPicture(it, player.ready, touch = false) }
            if (pointing) Pointer { x, y -> player.view?.press(x, y) }
        }
        if (options) Options(player, name, first) { options = false; pointing = true }
    }
}

@Composable
private fun Options(player: SitePlayer, name: String, first: FocusRequester, onPoint: () -> Unit) {
    Column(
        Modifier.width(PANEL_WIDTH).fillMaxHeight().padding(NuvioTheme.spacing.md)
            .skinPanel(RoundedCornerShape(NuvioTheme.radii.xxl), kind = SkinPanelKind.OVER_VIDEO)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.xl),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        Text(
            name, style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.spokenHeading().padding(bottom = NuvioTheme.spacing.sm)
        )
        NuvioMenuRow(
            stringResource(if (player.playing) R.string.now_playing_pause else R.string.now_playing_play),
            onClick = { if (player.playing) player.pause() else player.play() },
            modifier = Modifier.focusRequester(first), focusedScale = PANEL_ROW_SCALE
        )
        NuvioMenuRow(
            stringResource(if (player.muted) R.string.nutube_twitch_unmute else R.string.camera_mute),
            onClick = { player.mute(!player.muted) }, focusedScale = PANEL_ROW_SCALE
        )
        NuvioMenuRow(
            stringResource(R.string.nutube_twitch_pointer), onClick = onPoint,
            description = stringResource(R.string.video_pointer_sub), focusedScale = PANEL_ROW_SCALE
        )
    }
}

/** On a phone the site's own buttons take the finger; the way back stands beside the video. */
@Composable
private fun PhoneStage(player: SitePlayer, onBack: () -> Unit) {
    Row(Modifier.fillMaxSize().background(NuTubeColors.Shade).displayCutoutPadding()) {
        Column(Modifier.width(BUTTONS_WIDTH).fillMaxHeight().padding(vertical = NuvioTheme.spacing.md), horizontalAlignment = Alignment.CenterHorizontally) {
            NuvioRoundButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back), onBack)
        }
        Box(Modifier.weight(1f).fillMaxHeight()) { player.view?.let { WebPicture(it, player.ready, touch = true) } }
    }
}
