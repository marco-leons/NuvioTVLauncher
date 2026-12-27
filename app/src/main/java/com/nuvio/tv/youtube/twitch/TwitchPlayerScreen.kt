package com.nuvio.tv.youtube.twitch

import android.content.Context
import android.view.KeyEvent
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.OpenInNew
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
import com.nuvio.tv.ui.components.LoadingIndicator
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

/*
 * A Twitch channel's live stream. The picture is Twitch's own player (TwitchPlayer), and Twitch doesn't allow anything
 * on top of it: the options, the chat and a phone's buttons stand beside it, and the video makes room.
 */

/** The options beside the video. With them open the video still has the 400 x 300 Twitch asks for on every TV. */
internal val PANEL_WIDTH = 300.dp

/** The video's 400 and a chat wide enough to read. */
private val ROOM_FOR_CHAT = 640.dp

private val POINTER_SIZE = 18.dp
private val POINTER_STEP = 14.dp

internal fun NavGraphBuilder.twitchPlayer(nav: NavHostController) = composable(
    Screen.TwitchPlayer.route,
    arguments = listOf(
        navArgument("login") { type = NavType.StringType },
        navArgument("name") { type = NavType.StringType; defaultValue = "" }
    )
) { entry ->
    val login = entry.arguments?.getString("login").orEmpty()
    TwitchPlayerScreen(login, entry.arguments?.getString("name").orEmpty().ifBlank { login }) { nav.popBackStack() }
}

@Composable
internal fun TwitchPlayerScreen(login: String, name: String, onBack: () -> Unit) {
    MobileFullscreenLandscape()
    var attempt by remember { mutableIntStateOf(0) }
    key(login, attempt) { TwitchStage(login, name, onBack) { attempt++ } }
}

@Composable
private fun TwitchStage(login: String, name: String, onBack: () -> Unit, onRetry: () -> Unit) {
    val context = LocalContext.current
    val player = remember { TwitchPlayer(context, login) }
    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleStartEffect(player) {
        player.resume()
        onStopOrDispose { player.suspend() }
    }
    KeepScreenAwake(player.playing)
    if (player.failed && !player.ready) {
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
    if (rememberIsPhoneDevice()) PhoneStage(player, login, name, onBack) else TvStage(player, login, name)
}

/** The video, and what the remote does with it: OK or an arrow opens the options beside it. */
@Composable
private fun TvStage(player: TwitchPlayer, login: String, name: String) {
    val context = LocalContext.current
    var chat by remember { mutableStateOf(chatShown(context)) }
    var options by remember { mutableStateOf(false) }
    var pointing by remember { mutableStateOf(false) }
    val stage = remember { FocusRequester() }
    val firstOption = remember { FocusRequester() }
    LaunchedEffect(chat, options) { player.showChat(chat && !options) }
    LaunchedEffect(options, pointing) { focusSoon(if (options) firstOption else stage) }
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
                    // On the way up, so the same press doesn't also pick the first option.
                    if (key.action == KeyEvent.ACTION_UP) options = true
                    true
                }
                .focusable(!options) // theme-check: ok: the video itself; a phone gets PhoneStage
        ) {
            player.view?.let { WebPicture(it, player.ready, touch = false) }
            if (pointing) Pointer(player::tap)
        }
        if (options) OptionsPanel(
            player, login, name, chat, firstOption,
            onChat = { chat = !chat; saveChatShown(context, chat); options = false },
            onPoint = { options = false; pointing = true }
        )
    }
}

@Composable
private fun OptionsPanel(
    player: TwitchPlayer,
    login: String,
    name: String,
    chat: Boolean,
    first: FocusRequester,
    onChat: () -> Unit,
    onPoint: () -> Unit
) {
    val context = LocalContext.current
    var choosingQuality by remember { mutableStateOf(false) }
    val quality = player.qualities.firstOrNull { it.id == player.quality }?.name
    val qualityRow = remember { FocusRequester() }
    val firstQuality = remember { FocusRequester() }
    var backFromQuality by remember { mutableStateOf(false) }
    LaunchedEffect(choosingQuality) {
        if (choosingQuality) focusSoon(firstQuality) else if (backFromQuality) focusSoon(qualityRow)
        backFromQuality = choosingQuality
    }
    BackHandler(choosingQuality) { choosingQuality = false }
    Column(
        Modifier.width(PANEL_WIDTH).fillMaxHeight().padding(NuvioTheme.spacing.md)
            .skinPanel(RoundedCornerShape(NuvioTheme.radii.xxl), kind = SkinPanelKind.OVER_VIDEO)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.xl),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        Text(
            if (choosingQuality) stringResource(R.string.mpb_quality) else name,
            style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.spokenHeading().padding(bottom = NuvioTheme.spacing.sm)
        )
        if (choosingQuality) {
            player.qualities.forEachIndexed { i, option ->
                NuvioMenuRow(
                    option.name,
                    onClick = { player.pick(option); choosingQuality = false },
                    modifier = if (i == 0) Modifier.focusRequester(firstQuality) else Modifier,
                    value = if (option.id == player.quality) stringResource(R.string.nutube_settings_in_use) else null,
                    focusedScale = PANEL_ROW_SCALE
                )
            }
        } else {
            NuvioMenuRow(
                stringResource(if (player.playing) R.string.now_playing_pause else R.string.now_playing_play),
                onClick = { if (player.playing) player.pause() else player.play() },
                modifier = Modifier.focusRequester(first), focusedScale = PANEL_ROW_SCALE
            )
            NuvioMenuRow(
                stringResource(if (player.muted) R.string.nutube_twitch_unmute else R.string.camera_mute),
                onClick = { player.mute(!player.muted) }, focusedScale = PANEL_ROW_SCALE
            )
            if (player.qualities.isNotEmpty()) NuvioMenuRow(
                stringResource(R.string.mpb_quality),
                onClick = { choosingQuality = true },
                modifier = Modifier.focusRequester(qualityRow), value = quality, focusedScale = PANEL_ROW_SCALE
            )
            NuvioMenuRow(
                stringResource(if (chat) R.string.nutube_twitch_hide_chat else R.string.nutube_twitch_show_chat),
                onClick = onChat, focusedScale = PANEL_ROW_SCALE
            )
            NuvioMenuRow(
                stringResource(R.string.nutube_twitch_pointer),
                onClick = onPoint, description = stringResource(R.string.nutube_twitch_pointer_detail), focusedScale = PANEL_ROW_SCALE
            )
            NuvioMenuRow(
                stringResource(R.string.nutube_twitch_open_app),
                onClick = { openTwitchApp(context, login) }, focusedScale = PANEL_ROW_SCALE
            )
        }
    }
}

/** On a phone Twitch's own buttons take the finger; ours stand in a slim column beside the video. */
@Composable
private fun PhoneStage(player: TwitchPlayer, login: String, name: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var chat by remember { mutableStateOf(chatShown(context)) }
    BoxWithConstraints(Modifier.fillMaxSize().background(NuTubeColors.Shade).displayCutoutPadding()) {
        val room = maxWidth - BUTTONS_WIDTH >= ROOM_FOR_CHAT
        LaunchedEffect(chat, room) { player.showChat(chat && room) }
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier.width(BUTTONS_WIDTH).fillMaxHeight().padding(vertical = NuvioTheme.spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                NuvioRoundButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back), onBack)
                if (room) NuvioRoundButton(
                    Icons.AutoMirrored.Filled.Chat, stringResource(R.string.nutube_live_chat),
                    { chat = !chat; saveChatShown(context, chat) }, selected = chat
                )
                NuvioRoundButton(
                    Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.nutube_twitch_open_app),
                    { openTwitchApp(context, login) }
                )
            }
            Box(Modifier.weight(1f).fillMaxHeight()) { player.view?.let { WebPicture(it, player.ready, touch = true) } }
        }
    }
}

/** A site's page with its player. The spinner is there only until that player is [ready], so it never covers it. */
@Composable
internal fun WebPicture(view: WebView, ready: Boolean, touch: Boolean) {
    AndroidView(
        factory = {
            // The remote's keys are ours: a page that takes the focus would swallow them, Back included.
            view.isFocusable = touch
            view.isFocusableInTouchMode = touch
            view
        },
        modifier = Modifier.fillMaxSize()
    )
    if (!ready) Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
}

/** A pointer the arrows move and OK presses with, for what only the site's own page can ask (a content warning). */
@Composable
internal fun Pointer(onPress: (x: Float, y: Float) -> Unit) {
    val density = LocalDensity.current
    val step = with(density) { POINTER_STEP.toPx() }
    val half = with(density) { (POINTER_SIZE / 2).toPx() }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var at by remember { mutableStateOf(Offset.Unspecified) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(focus) }
    Box(
        Modifier.fillMaxSize()
            .onSizeChanged {
                area = it
                if (at == Offset.Unspecified) at = Offset(it.width / 2f, it.height / 2f)
            }
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                // Held down, it goes faster.
                val by = step * (1 + key.repeatCount / 4).coerceAtMost(5)
                val move = when (key.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> Offset(-by, 0f)
                    KeyEvent.KEYCODE_DPAD_RIGHT -> Offset(by, 0f)
                    KeyEvent.KEYCODE_DPAD_UP -> Offset(0f, -by)
                    KeyEvent.KEYCODE_DPAD_DOWN -> Offset(0f, by)
                    in OK_KEYS -> null
                    else -> return@onPreviewKeyEvent false
                }
                if (move != null && key.action == KeyEvent.ACTION_DOWN) {
                    at = Offset((at.x + move.x).coerceIn(0f, area.width - 1f), (at.y + move.y).coerceIn(0f, area.height - 1f))
                } else if (move == null && key.action == KeyEvent.ACTION_UP) {
                    onPress(at.x, at.y)
                }
                true
            }
            .focusRequester(focus).focusable() // theme-check: ok: moved by the arrows only, TV only
    ) {
        if (at != Offset.Unspecified) Box(
            Modifier.offset { IntOffset((at.x - half).toInt(), (at.y - half).toInt()) }.size(POINTER_SIZE)
                .background(NuvioTheme.colors.Secondary, CircleShape)
                .border(NuvioTheme.spacing.xxs, NuTubeColors.OnImage, CircleShape)
        )
    }
}

internal val BUTTONS_WIDTH = 64.dp
internal const val PANEL_ROW_SCALE = 1.04f

private val OK_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
internal val OPTION_KEYS = OK_KEYS + setOf(
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MENU
)
internal val PLAY_KEYS = setOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE)

private fun preferences(context: Context) = context.getSharedPreferences("twitch_player", Context.MODE_PRIVATE)
private fun chatShown(context: Context) = preferences(context).getBoolean("chat", false)
private fun saveChatShown(context: Context, on: Boolean) = preferences(context).edit().putBoolean("chat", on).apply()
