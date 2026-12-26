package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.aerial.AerialVideo
import com.nuvio.tv.core.aerial.AerialVideos
import com.nuvio.tv.core.performance.PerformanceMode
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.ui.components.AerialPlayer
import com.nuvio.tv.ui.components.underSideMenu
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Aerial videos fill the top of Home, where the carousel of titles is. */
val AERIAL_ON_HOME = ExperimentalSwitch("home_aerial_videos", R.string.home_aerial_videos, R.string.home_aerial_videos_sub)

/** Without a press of the remote for this long, the videos stop and the sky shows. */
private const val STOP_AFTER_MS = 5 * 60_000L

/** Whether Home opens on aerial videos: turned on, on a TV, and a box that can play them. */
@Composable
internal fun rememberAerialOnHome(mobile: Boolean): Boolean {
    val context = LocalContext.current
    val on by remember { AERIAL_ON_HOME.on(context) }.collectAsState()
    val performance by PerformanceMode.active.collectAsState()
    return on && !mobile && AerialVideos.playable(performance)
}

/** The full-screen hero with an aerial video in it, and low on the left where it was filmed and by whom. */
@Composable
internal fun HomeAerialHero(
    video: AerialVideo,
    visible: Boolean,
    /** How much of the screen's bottom (its height in px given) the row under the hero takes. */
    textBottomPx: Density.(Float) -> Float,
    /** Goes up with every press of the remote on Home. */
    presses: () -> Int,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val background = NuvioTheme.colors.Background
    val fade by produceState<ImageBitmap?>(null, background) { value = withContext(Dispatchers.Default) { bakeHeroFade(background) } }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val running = visible && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    // A playing video keeps the TV awake and uses data: with nobody there it stops, and the TV may start its screensaver.
    var watched by remember { mutableStateOf(true) }
    LaunchedEffect(running, presses()) {
        watched = true
        if (!running) return@LaunchedEffect
        delay(STOP_AFTER_MS)
        watched = false
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().underSideMenu().clipToBounds()) {
            AerialPlayer(video, playing = running && watched, onNext = onNext)
            Box(Modifier.fillMaxSize().drawBehind { fade?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt())) } })
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset { IntOffset(0, -textBottomPx(constraints.maxHeight.toFloat()).roundToInt()) }
                .padding(start = HERO_START_PADDING, end = NuvioTheme.spacing.xxxl, bottom = NuvioTheme.spacing.xxxl)
        ) {
            Text(stringResource(video.title), style = MaterialTheme.typography.headlineMedium.onArt(), color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(video.credit, style = MaterialTheme.typography.labelMedium.onArt(), color = NuvioTheme.colors.TextPrimary.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
