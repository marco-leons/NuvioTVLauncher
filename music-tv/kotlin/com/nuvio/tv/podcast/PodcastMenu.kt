package com.nuvio.tv.podcast

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.youtube.NuTubeSheet
import com.nuvio.tv.youtube.NuTubeSheetRow

/** What a podcast's menu is for: the podcast itself, or one [episode] of it. */
internal class PodcastMenuTarget(val show: PodcastShow, val episode: PodcastEpisode? = null)

/** Hold OK on a podcast or an episode. [onOpen] is null on the podcast's own page. */
@Composable
internal fun PodcastMenu(target: PodcastMenuTarget, onOpen: ((PodcastShow) -> Unit)?, onPlay: (PodcastShow, PodcastEpisode) -> Unit, onClose: () -> Unit) {
    val show = target.show
    val episode = target.episode
    val followed by PodcastLibrary.followed.collectAsState()
    val heard by PodcastLibrary.heard.collectAsState()
    NuTubeSheet(title = episode?.title ?: show.title, subtitle = if (episode != null) show.title else show.author.ifBlank { null }, onClose = onClose) { first ->
        if (episode != null) {
            NuTubeSheetRow(stringResource(R.string.music_action_play), requester = first, onClick = { onClose(); onPlay(show, episode) })
            val done = heard.any { it.done && it.episode.id == episode.id }
            NuTubeSheetRow(
                stringResource(if (done) R.string.podcast_mark_unplayed else R.string.podcast_mark_played),
                onClick = { onClose(); PodcastLibrary.setDone(show, episode, !done) }
            )
        }
        if (onOpen != null) {
            val open = { onClose(); onOpen(show) }
            if (episode == null) NuTubeSheetRow(stringResource(R.string.podcast_open), requester = first, onClick = open)
            else NuTubeSheetRow(stringResource(R.string.podcast_open), onClick = open)
        }
        NuTubeSheetRow(
            stringResource(if (followed.any { it.id == show.id }) R.string.podcast_unfollow else R.string.podcast_follow),
            onClick = { onClose(); PodcastLibrary.toggleFollow(show) }
        )
    }
}

/** How long an episode is, or how much of it is left once you started it. */
@Composable
internal fun episodeTime(durationMs: Long, heard: PodcastHeard?): String {
    val whole = heard?.durationMs?.takeIf { it > 0 } ?: durationMs
    return when {
        heard?.done == true -> stringResource(R.string.podcast_played)
        whole <= 0 -> ""
        heard != null -> stringResource(R.string.podcast_minutes_left, minutes(whole - heard.positionMs))
        else -> stringResource(R.string.podcast_minutes, minutes(whole))
    }
}

private fun minutes(ms: Long): Int = ((ms + 59_999) / 60_000).toInt().coerceAtLeast(1)

/** "26 December", with the year when it is another one. */
@Composable
internal fun episodeDay(publishedMs: Long): String =
    if (publishedMs <= 0) "" else DateUtils.formatDateTime(LocalContext.current, publishedMs, DateUtils.FORMAT_SHOW_DATE)
