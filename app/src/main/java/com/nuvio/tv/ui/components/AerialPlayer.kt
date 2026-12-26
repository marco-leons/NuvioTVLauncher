package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nuvio.tv.core.aerial.AerialVideo

/** So many videos in a row that didn't play: there is no internet, or Commons doesn't answer. */
private const val GIVE_UP_AFTER = 4

/**
 * An aerial video filling its place, without sound, over the sky of this time of day: that shows until the video has
 * come, and when none can be played. [onNext] is asked for the next one when it has ended or can't be played.
 * Shared by Home's aerial hero and anything else that plays them.
 */
@Composable
fun AerialPlayer(video: AerialVideo, playing: Boolean, onNext: () -> Unit, modifier: Modifier = Modifier) {
    var failed by remember { mutableIntStateOf(0) }
    Box(modifier.fillMaxSize()) {
        DaySky()
        TrailerPlayer(
            trailerUrl = video.url,
            isPlaying = playing && failed < GIVE_UP_AFTER,
            muted = true,
            cropToFill = true,
            onFirstFrameRendered = { failed = 0 },
            onEnded = onNext,
            onError = { failed++; if (failed < GIVE_UP_AFTER) onNext() },
            modifier = Modifier.fillMaxSize()
        )
    }
}
