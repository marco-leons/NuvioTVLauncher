package com.nuvio.tv.podcast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicButton
import com.nuvio.tv.music.MusicCollectionCover
import com.nuvio.tv.music.MusicCollectionHeader
import com.nuvio.tv.music.MusicEmptyState
import com.nuvio.tv.music.MusicErrorState
import com.nuvio.tv.music.MusicLoading
import com.nuvio.tv.music.MusicPageArt
import com.nuvio.tv.music.MusicPalette
import com.nuvio.tv.music.MusicRoundButton
import com.nuvio.tv.music.MusicType
import com.nuvio.tv.music.Show
import com.nuvio.tv.music.musicHighlight
import com.nuvio.tv.music.rememberArtTint
import com.nuvio.tv.music.rememberHoldKeys
import com.nuvio.tv.music.rememberPlayingSong
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.youtube.focusSoon
import kotlinx.coroutines.CancellationException

/** One podcast: what it is about, and its episodes. OK plays one from where you left it, hold OK opens its menu. */
@Composable
internal fun PodcastPage(show: PodcastShow, onBack: () -> Unit, onPlayed: () -> Unit, modifier: Modifier = Modifier, pageArt: MusicPageArt = remember { MusicPageArt() }) {
    val context = LocalContext.current
    remember(context) { PodcastLibrary.init(context) }
    var tries by remember { mutableIntStateOf(0) }
    val answer by produceState<Result<PodcastFeed>?>(null, show.id, tries) {
        value = null
        value = try { Result.success(PodcastApi.feed(show)) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }
    val feed = answer?.getOrNull()
    val followed by PodcastLibrary.followed.collectAsState()
    val heard by PodcastLibrary.heard.collectAsState()
    val progress = remember(heard) { heard.associateBy { it.episode.id } }
    var oldestFirst by remember(show.id) { mutableStateOf(false) }
    val episodes = remember(feed, oldestFirst) { feed?.episodes.orEmpty().let { if (oldestFirst) it.reversed() else it } }
    // Play carries on with the episode heard last, or starts the newest one.
    val started = heard.firstOrNull { !it.done && it.show.id == show.id }?.let { last -> feed?.episodes?.firstOrNull { it.id == last.episode.id } }
    var menu by remember { mutableStateOf<PodcastEpisode?>(null) }
    val play = { episode: PodcastEpisode ->
        PodcastPlayback.play(context, show, episode, feed?.episodes.orEmpty())
        onPlayed()
    }
    menu?.let { PodcastMenu(PodcastMenuTarget(show, it), onOpen = null, onPlay = { _, episode -> play(episode) }, onClose = { menu = null }) }

    val listState = rememberLazyListState()
    val (tint, onArt) = rememberArtTint(show.artUrl)
    pageArt.Show(photo = null, tint = tint, list = listState, onBack = onBack)
    val playFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(show.id, answer) { focusSoon(if (episodes.isEmpty()) backFocus else playFocus) }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().listTopFade(listState),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "podcast-header") {
            val count = if (episodes.isEmpty()) null else pluralStringResource(R.plurals.podcast_episodes, episodes.size, episodes.size)
            MusicCollectionHeader(
                kind = stringResource(R.string.podcast),
                title = show.title,
                line = listOfNotNull(show.author.ifBlank { null }, count).joinToString(" · "),
                description = feed?.about.orEmpty(),
                glow = tint,
                onBack = onBack,
                backFocus = backFocus,
                cover = { size -> MusicCollectionCover(size, show.title, show.artUrl, onArtColor = onArt) }
            ) {
                feed?.episodes?.firstOrNull()?.let { latest ->
                    MusicButton(
                        icon = Icons.Default.PlayArrow,
                        label = stringResource(if (started != null) R.string.podcast_carry_on else R.string.podcast_play_latest),
                        modifier = Modifier.focusRequester(playFocus),
                        onClick = { play(started ?: latest) }
                    )
                }
                val following = followed.any { it.id == show.id }
                MusicButton(
                    icon = if (following) Icons.Default.Check else Icons.Default.Add,
                    label = stringResource(if (following) R.string.podcast_following else R.string.podcast_follow),
                    active = following,
                    onClick = { PodcastLibrary.toggleFollow(show) }
                )
                if (episodes.size > 1) MusicRoundButton(
                    Icons.AutoMirrored.Filled.Sort,
                    stringResource(if (oldestFirst) R.string.podcast_newest_first else R.string.podcast_oldest_first),
                    named = true,
                    onClick = { oldestFirst = !oldestFirst }
                )
            }
        }
        val room = Modifier.fillMaxWidth().height(260.dp)
        when {
            answer == null -> item(key = "podcast-loading") { MusicLoading(room) }
            feed == null -> item(key = "podcast-error") { MusicErrorState(stringResource(R.string.podcast_failed_page), onRetry = { tries++ }, modifier = room) }
            episodes.isEmpty() -> item(key = "podcast-empty") { MusicEmptyState(stringResource(R.string.podcast_no_episodes), stringResource(R.string.podcast_no_episodes_sub), room) }
            // By place, not by id: turning the order round would take the highlight along.
            else -> itemsIndexed(episodes) { _, episode -> EpisodeRow(episode, progress[episode.id], onPlay = { play(episode) }, onHold = { menu = episode }) }
        }
    }
}

/** An episode: its name, when it came out and how long it is, and what it is about. */
@Composable
private fun EpisodeRow(episode: PodcastEpisode, heard: PodcastHeard?, onPlay: () -> Unit, onHold: () -> Unit) {
    val playing by rememberPlayingSong()
    var focused by remember { mutableStateOf(false) }
    val current = playing.videoId == episode.id
    Column(
        Modifier
            .padding(horizontal = 26.dp)
            .fillMaxWidth()
            .musicHighlight(focused, rest = if (current) MusicPalette.accentSoft else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .then(rememberHoldKeys(onHold))
            .clickable(role = Role.Button, onClick = onPlay)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            episode.title, color = if (current) MusicPalette.accent else if (heard?.done == true) MusicPalette.textMuted else MusicPalette.text,
            fontSize = MusicType.Title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        val line = listOf(episodeDay(episode.publishedMs), episodeTime(episode.durationMs, heard)).filter { it.isNotEmpty() }.joinToString(" · ")
        if (line.isNotEmpty()) Text(line, color = if (heard?.done == false) MusicPalette.accent else MusicPalette.textSecondary, fontSize = MusicType.Small, maxLines = 1)
        if (episode.about.isNotBlank()) Text(
            remember(episode) { episode.about.replace(Regex("\\s+"), " ") }, color = MusicPalette.textMuted,
            fontSize = MusicType.Small, lineHeight = MusicType.SmallLine, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
}
