@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nuvio.tv.ui.screens.addrow

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.discover.DiscoverSliceGroup
import com.nuvio.tv.core.discover.DiscoverSlices
import com.nuvio.tv.core.homerows.HomeRowFilter
import com.nuvio.tv.core.homerows.HomeRowShow
import com.nuvio.tv.core.homerows.HomeRowSort
import com.nuvio.tv.core.image.sizedHomeArtworkUrl
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.MenuButton
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioChoice
import com.nuvio.tv.ui.components.NuvioChoiceMenu
import com.nuvio.tv.ui.screens.addon.RowOffer
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.LocalDate
import java.util.Locale

private const val PREVIEW_WIDTH = 200
private val PREVIEW_HEIGHT = 168.dp
private const val FIRST_DECADE = 1950
private val RATINGS = listOf(5, 6, 7, 8)
private const val STALE = 0.4f

/** Streaming services by TMDB's numbers. Which of them a country has differs; the preview shows it at once. */
private val SERVICES = listOf(
    8 to "Netflix", 9 to "Prime Video", 119 to "Amazon Prime Video", 337 to "Disney+", 1899 to "HBO Max", 350 to "Apple TV+",
    15 to "Hulu", 531 to "Paramount+", 386 to "Peacock", 283 to "Crunchyroll"
)
private const val PRIME_US = 9
private const val PRIME_ELSEWHERE = 119

/** Prime Video has another number outside the few countries that share the American one, so only the viewer's is offered. */
internal fun services(region: String): List<Pair<Int, String>> {
    val american = region in setOf("US", "GB", "DE", "AT", "JP")
    return SERVICES.filter { it.first != if (american) PRIME_ELSEWHERE else PRIME_US }.map { (id, name) -> id to if (id == PRIME_ELSEWHERE) "Prime Video" else name }
}

/** Make Your Own: a row from filters, with what it gives shown at once. */
@Composable
internal fun AddOwnFilters(viewModel: AddRowViewModel) {
    LaunchedEffect(Unit) { viewModel.openFilters() }
    val state by viewModel.preview.collectAsState()
    val added by viewModel.added.collectAsState()
    val filter = state.filter
    val names = filterNames(filter)
    val name = names.title
    val onHome = AddRowViewModel.filterRow(filter, name).sourceKey in added

    val edit = LocalRowPreview.current
    val source = stringResource(R.string.add_row_own_rows)
    if (edit != null) LaunchedEffect(state, name, onHome) {
        edit.offer(if (onHome) null else RowOffer(name, source, state.items.mapNotNull { it.poster }, add = { viewModel.toggleFilter(name) }))
    }
    val addButton: @Composable () -> Unit = {
        NuvioActionButton(
            stringResource(if (onHome) R.string.add_row_remove else R.string.add_row_add),
            onClick = { viewModel.toggleFilter(name) },
            icon = if (onHome) Icons.Filled.Check else Icons.Filled.Add,
            primary = !onHome
        )
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(NuvioTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            val any = stringResource(R.string.add_row_any)
            FilterButton(stringResource(R.string.add_row_filter_show), HomeRowShow.entries.map { it to showName(it) }, filter.show) {
                viewModel.setFilter(filter.copy(show = it))
            }
            FilterButton(stringResource(R.string.discover_group_genre), listOf<Pair<String?, String>>(null to any) + names.genres, filter.genre) {
                viewModel.setFilter(filter.copy(genre = it))
            }
            FilterButton(stringResource(R.string.add_row_filter_service), listOf<Pair<Int?, String>>(null to any) + names.services, filter.service) {
                viewModel.setFilter(filter.copy(service = it))
            }
            FilterButton(stringResource(R.string.add_row_filter_years), listOf<Pair<Pair<Int, Int>?, String>>(null to any) + names.years, filter.years) {
                viewModel.setFilter(filter.copy(yearFrom = it?.first, yearTo = it?.second))
            }
            FilterButton(
                stringResource(R.string.add_row_filter_rating),
                listOf<Pair<Int?, String>>(null to any) + RATINGS.map { it to stringResource(R.string.add_row_rating_from, it) }, filter.minRating
            ) { viewModel.setFilter(filter.copy(minRating = it)) }
            FilterButton(stringResource(R.string.discover_group_language), listOf<Pair<String?, String>>(null to any) + names.languages, filter.language) {
                viewModel.setFilter(filter.copy(language = it))
            }
            FilterButton(stringResource(R.string.add_row_filter_sort), HomeRowSort.entries.map { it to sortName(it) }, filter.sort) {
                viewModel.setFilter(filter.copy(sort = it))
            }
            if (edit != null) addButton()
        }
        if (edit != null) { // Home itself shows what the filters give.
            if (state.failed || (state.items.isEmpty() && !state.loading)) PreviewNote(state)
            return@Column
        }
        Text(name, style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary)
        Preview(state)
        addButton()
    }
}

@Composable
private fun PreviewNote(state: AddRowPreview) = Text(
    stringResource(if (state.failed) R.string.add_row_failed_sub else R.string.add_row_preview_empty),
    style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary
)

@Composable
private fun Preview(state: AddRowPreview) = Box(Modifier.fillMaxWidth().height(PREVIEW_HEIGHT), contentAlignment = Alignment.Center) {
    if (state.items.isEmpty() && !state.loading) PreviewNote(state)
    LazyRow(
        Modifier.fillMaxSize().alpha(if (state.loading) STALE else 1f),
        contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        items(state.items, key = { it.apiType + it.id }) { item ->
            AsyncImage(
                model = item.poster?.let { sizedHomeArtworkUrl(it, PREVIEW_WIDTH) },
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.height(PREVIEW_HEIGHT).aspectRatio(2f / 3f).clip(RoundedCornerShape(NuvioTheme.radii.sm))
            )
        }
    }
    if (state.loading) LoadingIndicator()
}

/** A filter with what it is set to; it opens the list to pick from. */
@Composable
private fun <T> FilterButton(label: String, choices: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val value = choices.firstOrNull { it.first == selected }?.second.orEmpty()
    MenuButton({ open = true }) { place, press -> NuvioActionButton("$label: $value", press, place, compact = true) }
    if (open) NuvioChoiceMenu(
        title = label,
        choices = choices.map { (one, name) -> NuvioChoice(one, name) },
        selected = selected,
        onPick = { open = false; onPick(it) },
        onDismiss = { open = false }
    )
}

private val HomeRowFilter.years: Pair<Int, Int>? get() = yearFrom?.let { from -> yearTo?.let { from to it } }

@Composable
private fun showName(show: HomeRowShow) = stringResource(
    when (show) {
        HomeRowShow.ALL -> R.string.add_row_movies_and_series
        HomeRowShow.MOVIES -> R.string.home_rows_vod_movies
        HomeRowShow.SHOWS -> R.string.home_rows_vod_series
    }
)

@Composable
private fun sortName(sort: HomeRowSort) = stringResource(
    when (sort) {
        HomeRowSort.POPULAR -> R.string.add_row_sort_popular
        HomeRowSort.RATING -> R.string.add_row_sort_rating
        HomeRowSort.NEWEST -> R.string.add_row_sort_newest
    }
)

private class FilterNames(
    val genres: List<Pair<String, String>>,
    val services: List<Pair<Int, String>>,
    val years: List<Pair<Pair<Int, Int>, String>>,
    val languages: List<Pair<String, String>>,
    /** What the row is called until it is renamed: what was picked, one after the other. */
    val title: String
)

@Composable
private fun filterNames(filter: HomeRowFilter): FilterNames {
    val genres = DiscoverSlices.inGroup(DiscoverSliceGroup.GENRE).map { it.id to stringResource(it.titleRes) }
    val region = filter.region ?: remember { com.nuvio.tv.core.discover.discoverRegion() }
    val services = remember(region) { services(region) }
    val years = remember {
        val now = LocalDate.now().year
        listOf((now to now) to "$now") + (now / 10 * 10 downTo FIRST_DECADE step 10).map { (it to it + 9) to "$it–${it + 9}" }
    }
    val languages = remember(Locale.getDefault()) {
        DiscoverSlices.inGroup(DiscoverSliceGroup.LANGUAGE).mapNotNull { it.titleArg }.map { code -> code to Locale(code).displayLanguage.replaceFirstChar(Char::titlecase) }.sortedBy { it.second }
    }
    val parts = listOfNotNull(
        genres.firstOrNull { it.first == filter.genre }?.second,
        services.firstOrNull { it.first == filter.service }?.second,
        years.firstOrNull { it.first == filter.years }?.second,
        languages.firstOrNull { it.first == filter.language }?.second,
        showName(filter.show).takeIf { filter.show != HomeRowShow.ALL },
        sortName(filter.sort).takeIf { filter.sort != HomeRowSort.POPULAR }
    )
    val plain = sortName(HomeRowSort.POPULAR)
    return FilterNames(genres, services, years, languages, parts.joinToString(" · ").ifEmpty { plain })
}
