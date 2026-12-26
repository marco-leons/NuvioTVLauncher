package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.R
import com.nuvio.tv.core.discover.ask.AskSummaryOutcome
import com.nuvio.tv.core.discover.ask.RecapMaterial
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.ui.screens.discover.ask.failureText
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val RECAP_IN_PLAYER = ExperimentalSwitch("recap_in_player", R.string.recap_in_player, R.string.recap_in_player_sub)

/** The recap window: [text] once it is written; [pausedHere] when opening it paused the video. */
data class PlayerRecap(val text: String? = null, val pausedHere: Boolean = false)

internal const val RECAP_SPOKEN_LIMIT = 40_000
private const val RECAP_EPISODES = 30
private const val RECAP_OVERVIEW_LIMIT = 300

/** What is said in [lines] before [positionMs]. Past [limit] letters the last part stays whole and the rest is thinned out evenly. */
internal fun spokenSoFar(lines: List<SubtitleSyncCue>, positionMs: Long, limit: Int = RECAP_SPOKEN_LIMIT): String {
    val said = lines.filter { it.endTimeMs <= positionMs }.map { it.text.replace('\n', ' ').trim() }.filter { it.isNotEmpty() }
    val total = said.sumOf { it.length + 1 }
    if (total <= limit) return said.joinToString("\n")
    var recent = 0
    val lastPart = said.takeLastWhile { recent += it.length + 1; recent <= limit / 2 }
    val earlier = said.dropLast(lastPart.size)
    val every = (earlier.sumOf { it.length + 1 } + limit / 2 - 1) / (limit / 2)
    return (earlier.filterIndexed { i, _ -> i % every == 0 } + lastPart).joinToString("\n").takeLast(limit)
}

/** The episodes before [season] and [episode] that say what happens in them, oldest first; never the one playing or a later one. */
internal fun earlierEpisodes(videos: List<Video>, season: Int, episode: Int): List<String> =
    videos.filter { video ->
        val s = video.season ?: return@filter false
        val e = video.episode ?: return@filter false
        s > 0 && (s < season || (s == season && e < episode)) && !video.overview.isNullOrBlank()
    }
        .sortedWith(compareBy({ it.season }, { it.episode }))
        .takeLast(RECAP_EPISODES)
        .map { "S${it.season}E${it.episode} ${it.title}: ${it.overview.orEmpty().trim().take(RECAP_OVERVIEW_LIMIT)}" }

/** Opens the recap window and asks for the recap; [pause] stops the video while it is read. */
internal fun PlayerRuntimeController.showRecap(pause: Boolean) {
    if (_uiState.value.recap != null) return
    val pausedHere = pause && _uiState.value.isPlaying
    _uiState.update { it.copy(recap = PlayerRecap(pausedHere = pausedHere)) }
    if (pausedHere) onEvent(PlayerEvent.OnSetPlaybackPaused(true))
    scope.launch {
        val text = writeRecap()
        _uiState.update { state -> state.copy(recap = state.recap?.copy(text = text)) }
    }
}

internal fun PlayerRuntimeController.closeRecap() {
    val recap = _uiState.value.recap ?: return
    _uiState.update { it.copy(recap = null) }
    if (recap.pausedHere) onEvent(PlayerEvent.OnSetPlaybackPaused(false))
}

private suspend fun PlayerRuntimeController.writeRecap(): String {
    val state = _uiState.value
    val season = currentSeason
    val episode = currentEpisode
    val position = currentPlaybackPositionMs() ?: 0L
    val earlier = if (season != null && episode != null) earlierEpisodes(metaVideos, season, episode) else emptyList()
    val spoken = spokenSoFar(spokenLines(), position)
    if (earlier.isEmpty() && spoken.isBlank()) return context.getString(R.string.recap_nothing_to_go_on)
    val material = RecapMaterial(
        title = state.contentName ?: state.title,
        episode = if (season != null && episode != null) "S${season}E$episode" else null,
        earlier = earlier,
        spoken = spoken
    )
    return when (val outcome = playerAsk(context).recap(material)) {
        is AskSummaryOutcome.Written -> outcome.text
        is AskSummaryOutcome.Failed -> context.getString(failureText(outcome.failure))
    }
}
