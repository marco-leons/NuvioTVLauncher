package com.nuvio.tv.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.MIN_GAP_MS
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.core.util.knownText
import com.nuvio.tv.ui.util.spokenHeading

/** The light on a line takes this long to reach the position it is given, so it is given where the song will be by then. */
private const val LEAD_MS = 200L

/** The countdown to the singing is this many seconds, a dot for each. */
private const val COUNT_FROM = 3

/** The seconds (3, 2, 1) until the singing starts, before the song's first line and after an instrumental stretch; otherwise null. */
internal fun singingIn(lines: List<LyricLine>, positionMs: Long): Int? {
    val next = lines.indexOfFirst { !it.isGap && it.timeMs > positionMs }
    if (next < 0) return null
    val last = lines.subList(0, next).indexOfLast { !it.isGap }
    val quietFrom = when {
        last < 0 -> 0L
        lines[last].hasKnownEnd -> lines[last].endMs
        else -> lines.subList(last + 1, next).firstOrNull()?.timeMs ?: return null
    }
    val start = lines[next].timeMs
    if (start - quietFrom < MIN_GAP_MS || positionMs < quietFrom) return null
    return ((start - positionMs + 999) / 1000).toInt().takeIf { it <= COUNT_FROM }
}

/** The song that plays after this one, if there is one to announce. */
internal fun MusicPlayerStore.State.songAfter(): Song? = when (repeatMode) {
    RepeatMode.ONE -> null
    RepeatMode.ALL -> upNext.firstOrNull() ?: queue.firstOrNull()?.takeIf { queue.size > 1 }
    RepeatMode.OFF -> upNext.firstOrNull()
}

/**
 * Karaoke Mode: the lyrics as large as they go, in time with the singing, over Now Playing's background. It stays open from
 * song to song, and names the next one with the friend who added it in Party.
 */
@Composable
internal fun MusicKaraoke(state: MusicPlayerStore.State, lyrics: MusicLyricsViewModel.State, playFocus: FocusRequester, onClose: () -> Unit) {
    val sizes = rememberNowPlayingSizes()
    val position = state.positionMs + LEAD_MS
    Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = sizes.sidePadding, vertical = 14.dp)) {
        GlassButtons {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                MusicRoundButton(Icons.Default.KeyboardArrowDown, stringResource(R.string.music_p2_close), onClose)
                Column(Modifier.weight(1f)) {
                    Text(
                        state.song?.title ?: stringResource(R.string.music_p2_nothing_playing), color = MusicPalette.text, fontSize = MusicType.Large,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.spokenHeading()
                    )
                    state.song?.let { SmallLine(listOfNotNull(it.artist, addedBy(it))) }
                }
                MusicRoundButton(
                    if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    stringResource(if (state.isPlaying) R.string.music_p2_pause else R.string.music_action_play),
                    { MusicPlayer.toggle() }, Modifier.focusRequester(playFocus)
                )
                MusicRoundButton(Icons.Default.SkipNext, stringResource(R.string.music_p2_next), { MusicPlayer.next() })
            }
        }
        val timed = (lyrics as? MusicLyricsViewModel.State.Ready)?.lyrics?.takeIf { it.hasTiming }
        Countdown(timed?.let { singingIn(it.lines, state.positionMs) } ?: 0)
        LyricsPanel(lyrics, position, LyricsSize.KARAOKE, Modifier.weight(1f).fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        val next = state.songAfter()
        when {
            state.error != null -> Text(knownText(state.error), color = MusicPalette.error, fontSize = MusicType.Small, maxLines = 2, overflow = TextOverflow.Ellipsis)
            next != null -> SmallLine(listOfNotNull(stringResource(R.string.music_p2_up_next), next.title, next.artist, addedBy(next)))
        }
    }
}

/** "Added by Dana" for a song a friend added in Party. */
@Composable
private fun addedBy(song: Song): String? =
    MusicPartyManager.addedBy(song.videoId)?.let { stringResource(R.string.music_party_added_by, it) }

@Composable
private fun SmallLine(parts: List<String>) = Text(
    parts.filter { it.isNotBlank() }.joinToString(" · "), color = MusicLook.OnImage.copy(alpha = 0.62f), fontSize = MusicType.Body,
    maxLines = 1, overflow = TextOverflow.Ellipsis
)

/** A dot for each second until the singing starts, going out one by one. Its room stays without them, so the lyrics don't move. */
@Composable
private fun Countdown(seconds: Int) = Row(Modifier.padding(top = 20.dp).height(18.dp), Arrangement.spacedBy(14.dp)) {
    repeat(seconds) { Spacer(Modifier.size(18.dp).background(MusicLook.OnImage, CircleShape)) }
}
