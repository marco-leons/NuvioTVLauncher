package com.nuvio.tv.ui.screens.discover

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.mobile.touchHint
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.TrailerPlayer
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.today.Line
import com.nuvio.tv.ui.screens.today.SmallLine
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.NuTubeColors

/** Trailers one after another, filling the screen: Down for the next, Up for the one before, OK for the title's own page. */
@Composable
internal fun TrailerFeedScreen(onOpenTitle: (id: String, type: String) -> Unit, viewModel: TrailerFeedViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TrailerFeedContent(state, viewModel::go, onOpenTitle) { source, paused ->
        TrailerPlayer(
            trailerUrl = source.videoUrl, trailerAudioUrl = source.audioUrl, isPlaying = true, isPaused = paused,
            onEnded = { viewModel.go(1) }, onError = { viewModel.go(1) }, modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
internal fun TrailerFeedContent(
    state: TrailerFeedState, onGo: (Int) -> Unit, onOpenTitle: (id: String, type: String) -> Unit,
    video: @Composable (com.nuvio.tv.data.trailer.TrailerPlaybackSource, paused: Boolean) -> Unit
) {
    val focus = remember { FocusRequester() }
    var paused by remember(state.title) { mutableStateOf(false) }
    val title = state.title
    if (state.over) return NuvioMessage(
        stringResource(R.string.video_trailers_over), stringResource(R.string.video_trailers_over_sub), Modifier.fillMaxSize(),
        action = stringResource(R.string.action_retry), onAction = { onGo(1) }
    )
    LaunchedEffect(Unit) { requestFocusWhenReady(focus) }
    val open by rememberUpdatedState { if (title != null) onOpenTitle(title.id, title.type) }
    val go by rememberUpdatedState(onGo)
    Box(
        Modifier.fillMaxSize().background(NuTubeColors.Shade)
            .pointerInput(Unit) {
                var moved = 0f
                detectVerticalDragGestures(onDragStart = { moved = 0f }, onDragEnd = { if (moved < -SWIPE.toPx()) go(1) else if (moved > SWIPE.toPx()) go(-1) }) { _, by -> moved += by }
            }
            .pointerInput(Unit) { detectTapGestures { open() } }
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                val first = key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0
                when (key.keyCode) {
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_DOWN -> if (first) onGo(1)
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_UP -> if (first) onGo(-1)
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (first) paused = !paused
                    KeyEvent.KEYCODE_MEDIA_PLAY -> paused = false
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> paused = true
                    // On the way up, so the same press doesn't also press something on the page it opens.
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (key.action == KeyEvent.ACTION_UP) open()
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .focusRequester(focus).focusable() // theme-check: ok: the video itself; a finger swipes and taps it
    ) {
        state.source?.let { video(it, paused) } ?: LoadingIndicator(Modifier.align(Alignment.Center))
        if (title != null) Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, NuTubeColors.Shade.copy(alpha = 0.8f))))
                .padding(start = NuvioTheme.spacing.xxxl, end = NuvioTheme.spacing.xxxl, top = NuvioTheme.spacing.xxxl, bottom = NuvioTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
        ) {
            Line(listOf(title.name, title.year).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.headlineSmall, color = NuTubeColors.OnImage)
            if (title.about.isNotBlank()) Line(title.about, Modifier.fillMaxWidth(ABOUT_WIDE), color = NuTubeColors.OnImage, lines = 2)
            SmallLine(stringResource(touchHint(R.string.video_trailers_hint, R.string.video_trailers_hint_touch)))
        }
    }
}

private val SWIPE = 60.dp
private const val ABOUT_WIDE = 0.7f
