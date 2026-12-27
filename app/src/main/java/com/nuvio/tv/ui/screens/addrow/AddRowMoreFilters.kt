package com.nuvio.tv.ui.screens.addrow

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.discover.discoverCountryChoices
import com.nuvio.tv.core.discover.discoverRegionName
import com.nuvio.tv.core.homerows.HomeRowFilter
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.ui.components.MenuButton
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import java.text.NumberFormat
import java.util.Locale

/** Make Your Own asks for more: several genres and services, a country, and how many people rated a title. */
val MORE_ROW_FILTERS = ExperimentalSwitch("home_rows_more_filters", R.string.home_rows_more_filters, R.string.home_rows_more_filters_sub)

private val VOTES = listOf(50, 100, 500, 1_000, 5_000, 10_000)

/** The buttons [MORE_ROW_FILTERS] adds, with the two that then take more than one answer. */
@Composable
internal fun MoreFilters(filter: HomeRowFilter, genres: List<Pair<String, String>>, services: List<Pair<Int, String>>, onChange: (HomeRowFilter) -> Unit) {
    val any = stringResource(R.string.add_row_any)
    PickSeveralButton(stringResource(R.string.discover_group_genre), genres, filter.genres) { onChange(filter.withGenres(it)) }
    if (filter.genres.size > 1) FilterButton(
        stringResource(R.string.add_row_filter_genres_match),
        listOf(false to stringResource(R.string.add_row_filter_genres_any), true to stringResource(R.string.add_row_filter_genres_all)),
        filter.allGenres
    ) { onChange(filter.copy(allGenres = it)) }
    PickSeveralButton(stringResource(R.string.add_row_filter_service), services, filter.services) { onChange(filter.withServices(it)) }
    val locale = Locale.getDefault()
    val countries = remember(locale) { discoverCountryChoices(null, locale).map { it to discoverRegionName(it, locale) } }
    FilterButton(stringResource(R.string.discover_group_country), listOf<Pair<String?, String>>(null to any) + countries, filter.country) {
        onChange(filter.copy(country = it))
    }
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    FilterButton(
        stringResource(R.string.add_row_filter_votes),
        listOf<Pair<Int?, String>>(null to any) + VOTES.map { it to stringResource(R.string.add_row_filter_votes_from, numbers.format(it)) },
        filter.minVotes
    ) { onChange(filter.copy(minVotes = it)) }
}

/** A filter that takes several answers; its list stays open while they are turned on and off. */
@Composable
private fun <T> PickSeveralButton(label: String, choices: List<Pair<T, String>>, picked: List<T>, onPick: (List<T>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val names = choices.filter { it.first in picked }.map { it.second }
    val value = when (names.size) {
        0 -> stringResource(R.string.add_row_any)
        1 -> names.single()
        else -> stringResource(R.string.add_row_filter_and_more, names.first(), names.size - 1)
    }
    MenuButton({ open = true }) { place, press -> NuvioActionButton("$label: $value", press, place, compact = true) }
    if (!open) return
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    NuvioMenuDialog(title = label, onDismiss = { open = false }) { PickSeveral(choices, picked, onPick, first) }
}

/** The rows of [PickSeveralButton]'s list. */
@Composable
internal fun <T> PickSeveral(choices: List<Pair<T, String>>, picked: List<T>, onPick: (List<T>) -> Unit, first: FocusRequester) {
    choices.forEachIndexed { index, (one, name) ->
        val on = one in picked
        NuvioMenuRow(
            name,
            onClick = { onPick(if (on) picked - one else picked + one) },
            modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
            value = if (on) stringResource(R.string.launcher_settings_on) else null
        )
    }
}
