@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nuvio.tv.ui.screens.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.discover.DiscoverMood
import com.nuvio.tv.core.discover.DiscoverSpareTime
import com.nuvio.tv.core.discover.DiscoverWatch
import com.nuvio.tv.domain.model.DiscoverPick
import com.nuvio.tv.mobile.mobilePageScroll
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme

private const val PICK_TIME = "pick_time_"
private const val PICK_MOOD = "pick_mood_"
private const val PICK_TILE = "pick_tile_"
private const val PICK_ANY_MOOD = "any"
private const val PICK_MORE = "pick_more"
private const val PICK_FOCUS_TRIES = 8

private fun moodKey(mood: DiscoverMood?) = PICK_MOOD + (mood?.code ?: PICK_ANY_MOOD)

/** Where focus lands coming down from the top row, and first on each step: the answer given before, or the first choice. */
internal fun discoverPickEntryKey(state: DiscoverPickForMeState): String = when (state.step) {
    DiscoverPickStep.TIME -> PICK_TIME + (state.time ?: DiscoverSpareTime.entries.first()).name
    DiscoverPickStep.MOOD -> moodKey(state.mood)
    DiscoverPickStep.PICKS -> PICK_TILE + state.focusedPick?.key
}

/** Pick for me: how much time, what mood, and then three titles from the profile's own lists. */
@Composable
internal fun DiscoverPickForMe(
    state: DiscoverPickForMeState,
    viewModel: DiscoverPickForMeViewModel,
    kids: Boolean,
    family: Boolean,
    page: Modifier,
    place: Alignment,
    tileHeight: Dp,
    focus: (String) -> Modifier,
    entry: (String) -> FocusRequester,
    lastFocus: String?,
    onOpen: (DiscoverPick) -> Unit,
    onLongPress: (DiscoverPick) -> Unit,
    hero: @Composable (DiscoverShownPick, logo: String?) -> Unit
) {
    val shown = state.focusedPick
    Box(page, contentAlignment = place) {
        when (state.step) {
            DiscoverPickStep.TIME -> DiscoverPickQuestion(stringResource(R.string.discover_pick_time_question), state) {
                DiscoverSpareTime.entries.forEach { time ->
                    DiscoverChip(spareTimeName(time), { viewModel.pressTime(time) }, focus(PICK_TIME + time.name), on = time == state.time)
                }
            }
            DiscoverPickStep.MOOD -> DiscoverPickQuestion(stringResource(R.string.discover_mood_question), state) {
                (listOf(null) + DiscoverMood.choicesFor(DiscoverWatch.ANYTHING, family, kids)).forEach { mood ->
                    DiscoverChip(
                        label = stringResource(mood?.labelRes ?: R.string.discover_pick_any_mood),
                        onClick = { viewModel.pressMood(mood) },
                        modifier = focus(moodKey(mood)),
                        on = state.moodChosen && mood == state.mood
                    )
                }
            }
            DiscoverPickStep.PICKS -> if (shown != null) hero(DiscoverShownPick(shown, state.details[shown.key]), state.logos[shown.key])
        }
    }
    if (state.step == DiscoverPickStep.PICKS) key(state.turn) {
        DiscoverStrip(tileHeight, up = entry(DISCOVER_FOCUS_PLAY), first = state.picks.firstOrNull()?.let { entry(PICK_TILE + it.pick.key) }) {
            items(state.picks, key = { it.pick.key }) { found ->
                val pick = found.pick
                DiscoverWideTile(
                    picture = pick.backdrop ?: pick.poster,
                    title = pick.name,
                    line = found.minutes?.takeIf { it > 0 }?.let { discoverMinutes(it) },
                    height = tileHeight,
                    onClick = { onOpen(pick) },
                    onLongClick = { onLongPress(pick) },
                    onFocused = { viewModel.focusPick(pick) },
                    modifier = focus(PICK_TILE + pick.key)
                )
            }
            if (state.more) item(key = PICK_MORE) {
                DiscoverWideTile(
                    picture = null,
                    title = stringResource(if (state.loading) R.string.discover_loading else R.string.discover_tune_more),
                    line = null,
                    height = tileHeight,
                    onClick = viewModel::threeMore,
                    modifier = focus(PICK_MORE)
                )
            }
        }
    }
    // Coming back from a title, focus returns to what was pressed.
    LaunchedEffect(state.step, state.turn) {
        val first = discoverPickEntryKey(state)
        val back = lastFocus?.takeIf { state.step == DiscoverPickStep.PICKS && (it == DISCOVER_FOCUS_PLAY || state.picks.any { found -> it == PICK_TILE + found.pick.key }) }
        repeat(PICK_FOCUS_TRIES) { if (entry(back ?: first).requestFocusAfterFrames()) return@LaunchedEffect }
    }
}

/** One question with its answers. What came of the last answer stands under them, so focus never has to move. */
@Composable
private fun DiscoverPickQuestion(question: String, state: DiscoverPickForMeState, answers: @Composable () -> Unit) {
    Column(Modifier.mobilePageScroll(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        DiscoverArtLabel(stringResource(R.string.discover_pick_for_me), picture = null)
        Text(question, style = MaterialTheme.typography.headlineMedium, color = NuvioTheme.colors.TextPrimary)
        FlowRow(
            modifier = Modifier.discoverRowBounds(),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) { answers() }
        when {
            state.loading -> LoadingIndicator()
            state.problem == DiscoverPickProblem.NOTHING_FITS -> DiscoverPageMessage(stringResource(R.string.discover_nothing_fits), stringResource(R.string.discover_pick_nothing_sub))
            state.problem == DiscoverPickProblem.EMPTY_LISTS -> DiscoverPageMessage(stringResource(R.string.discover_pick_empty), stringResource(R.string.discover_pick_empty_sub))
            state.problem == DiscoverPickProblem.NO_ANSWER -> DiscoverPageMessage(stringResource(R.string.discover_question_error_network))
        }
    }
}

@Composable
private fun spareTimeName(time: DiscoverSpareTime): String =
    time.minutes?.let { stringResource(R.string.discover_meta_minutes, it) } ?: stringResource(R.string.discover_pick_evening)
