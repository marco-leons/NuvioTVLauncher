package com.nuvio.tv.ui.screens.ambient

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.core.aerial.AerialVideos
import com.nuvio.tv.ui.components.AerialPlayer
import com.nuvio.tv.ui.screens.home.ScreensaverClock
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.random.Random

/** Aerial videos one after another, with where each was filmed and by whom. A box too slow for them gets the sky. */
@Composable
internal fun ScreensaverAerial(playing: Boolean, playable: Boolean = AerialVideos.playable()) {
    if (!playable) return ScreensaverSky()
    val videos = AerialVideos.all
    var at by remember { mutableIntStateOf(Random.nextInt(videos.size)) }
    val video = videos[at]
    Box(Modifier.fillMaxSize().background(Color.Black)) { // theme-check: ok: behind a picture
        AerialPlayer(video, playing = playing, onNext = { at = (at + 1) % videos.size })
        Column(
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
            modifier = Modifier.align(Alignment.BottomStart).padding(NuvioTheme.spacing.xxxl)
        ) {
            Text(stringResource(video.title), style = MaterialTheme.typography.titleMedium.copy(shadow = TextShadow), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis) // theme-check: ok: on a picture
            Text(video.credit, style = MaterialTheme.typography.labelMedium.copy(shadow = TextShadow), color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis) // theme-check: ok: on a picture
        }
    }
}

internal val TextShadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 8f) // theme-check: ok: on a picture

private const val CLOCK_SCALE = 1.7f
private const val CLOCK_MOVES_MS = 60_000L
private const val CLOCK_FADE_MS = 1_500

/** Black with only the clock, which is somewhere else every minute so that it can't burn into an OLED screen. */
@Composable
internal fun ScreensaverClockOnly() {
    val spot by produceState(nextClockSpot(null)) {
        while (true) {
            delay(CLOCK_MOVES_MS)
            value = nextClockSpot(value)
        }
    }
    Crossfade(spot, Modifier.fillMaxSize().background(Color.Black), tween(CLOCK_FADE_MS), label = "clockSpot") { at -> // theme-check: ok: a black screen is the point
        Box(Modifier.fillMaxSize().padding(NuvioTheme.spacing.xxxl)) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density * CLOCK_SCALE, density.fontScale)) {
                ScreensaverClock(Modifier.align(at).alpha(0.8f), always = true)
            }
        }
    }
}

/** A place well away from the last one. */
internal fun nextClockSpot(last: BiasAlignment?, random: Random = Random): BiasAlignment {
    while (true) {
        val next = BiasAlignment(random.nextFloat() * 2f - 1f, random.nextFloat() * 2f - 1f)
        if (last == null || abs(next.horizontalBias - last.horizontalBias) + abs(next.verticalBias - last.verticalBias) > 0.7f) return next
    }
}
