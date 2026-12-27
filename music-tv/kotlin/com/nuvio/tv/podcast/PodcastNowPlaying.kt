package com.nuvio.tv.podcast

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicLook
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.music.MusicPlayerButton
import com.nuvio.tv.music.MusicType
import com.nuvio.tv.music.musicHighlight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/*
 * What Now Playing shows for an episode in place of a song's Like, Shuffle, Repeat and Info.
 */

/** Follows the podcast [episode] is from, or stops following it. */
@Composable
internal fun PodcastFollowButton(episode: Song, focusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    remember(context) { PodcastLibrary.init(context) }
    val followed by PodcastLibrary.followed.collectAsState()
    val on = followed.any { it.id == PodcastEpisode.showId(episode) }
    MusicPlayerButton(
        if (on) Icons.Default.Check else Icons.Default.Add, stringResource(if (on) R.string.podcast_following else R.string.podcast_follow),
        onClick = { PodcastLibrary.toggleFollow(PodcastLibrary.showOf(episode)) }, focusRequester = focusRequester, active = on
    )
}

/** The next of the speeds podcasts can play at; Music's own speed stays as it is. */
@Composable
internal fun PodcastSpeedButton(quiet: Boolean = false) {
    val speed by PodcastLibrary.speed.collectAsState()
    MusicPlayerButton(
        Icons.Default.Speed, stringResource(R.string.podcast_speed, speed.toString().removeSuffix(".0")),
        onClick = { PodcastLibrary.nextSpeed(); MusicPlayer.applySpeed() }, active = speed != 1f, quiet = quiet
    )
}

/** Skips 30 seconds [forward], or goes back 15. */
@Composable
internal fun PodcastSkipButton(forward: Boolean, quiet: Boolean = false) = MusicPlayerButton(
    if (forward) Icons.Default.FastForward else Icons.Default.FastRewind,
    stringResource(if (forward) R.string.podcast_forward_30 else R.string.podcast_back_15),
    onClick = {
        val length = MusicPlayer.state.value.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
        MusicPlayer.seekTo((MusicPlayer.currentPositionMs() + if (forward) 30_000L else -15_000L).coerceIn(0L, length))
    },
    quiet = quiet
)

/** When the episode came out and what it is about. Up and Down scroll it while there is more. */
@Composable
internal fun PodcastEpisodeInfo(song: Song) {
    val episode by produceState<PodcastEpisode?>(null, song.videoId) {
        value = try {
            PodcastApi.feed(PodcastLibrary.showOf(song)).episodes.firstOrNull { it.id == song.videoId }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
    }
    val shown = episode ?: return
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 120.dp.toPx() }
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .musicHighlight(focused)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val by = when (event.key) {
                    Key.DirectionDown -> step.takeIf { scroll.canScrollForward }
                    Key.DirectionUp -> (-step).takeIf { scroll.canScrollBackward }
                    else -> null
                } ?: return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(by) }
                true
            }
            .focusable()
            .verticalScroll(scroll)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val day = episodeDay(shown.publishedMs)
        if (day.isNotEmpty()) Text(day, color = MusicLook.OnImage, fontSize = MusicType.Title, fontWeight = FontWeight.SemiBold)
        Text(shown.about, color = MusicLook.OnImage.copy(alpha = 0.86f), fontSize = MusicType.Body, lineHeight = MusicType.TitleLine)
    }
}
