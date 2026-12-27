package com.nuvio.tv.songfilter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.mui.MuiItem
import com.nuvio.tv.livetv.mui.MuiMenu
import com.nuvio.tv.livetv.mui.MuiNameDialog
import com.nuvio.tv.music.MusicButton
import com.nuvio.tv.music.MusicPalette
import com.nuvio.tv.music.MusicType
import com.nuvio.tv.podcast.PODCAST_COUNTRIES
import com.nuvio.tv.radio.RadioCountryPicker
import com.nuvio.tv.radio.RadioLibrary
import com.nuvio.tv.ui.components.MenuButton

/** The filters as they were left, while the app is open. */
internal object SongFilterChoice {
    var filters by mutableStateOf(SongFilters())
}

private enum class Picking { MOOD, GENRE, DECADE, COUNTRY, ARTIST, KNOWN }

/** Whether Discover has filters ([SONG_FILTERS]). */
@Composable
internal fun rememberSongFiltersOn(): Boolean {
    val context = LocalContext.current
    return remember(context) { SONG_FILTERS.on(context) }.collectAsState().value
}

/** The filters over Discover, each with its choice on its button, and Find Songs, which opens their songs ([onFind], with the page's name). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SongFilterBar(onFind: (SongFilters, String) -> Unit, findFocus: FocusRequester) {
    val filters = SongFilterChoice.filters
    var picking by remember { mutableStateOf<Picking?>(null) }
    picking?.let { FilterMenu(it, filters, onPick = { new -> SongFilterChoice.filters = new }, onClose = { picking = null }) }
    val name = filterNames(filters).joinToString(" · ")
    Column(Modifier.padding(horizontal = 26.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.song_filter_title), color = MusicPalette.text, fontSize = MusicType.Headline, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Picking.entries.forEach { one ->
                val chosen = chosen(one, filters)
                MenuButton({ picking = one }) { place, open -> MusicButton(chosen ?: title(one), open, place, active = chosen != null) }
            }
            MusicButton(
                stringResource(R.string.song_filter_find), { onFind(filters, name) }, Modifier.focusRequester(findFocus),
                icon = Icons.Default.Search, enabled = filters.canFind
            )
            if (filters != SongFilters()) MusicButton(stringResource(R.string.song_filter_clear), { SongFilterChoice.filters = SongFilters() }, icon = Icons.Default.Close)
        }
    }
}

@Composable
private fun title(filter: Picking) = stringResource(
    when (filter) {
        Picking.MOOD -> R.string.song_filter_mood
        Picking.GENRE -> R.string.song_filter_genre
        Picking.DECADE -> R.string.song_filter_decade
        Picking.COUNTRY -> R.string.song_filter_country
        Picking.ARTIST -> R.string.song_filter_artist
        Picking.KNOWN -> R.string.song_filter_known
    }
)

/** The words of what was picked for [filter], or null. */
@Composable
private fun chosen(filter: Picking, filters: SongFilters): String? = when (filter) {
    Picking.MOOD -> filters.mood?.let { stringResource(it.label) }
    Picking.GENRE -> filters.genre?.let { stringResource(it.label) }
    Picking.DECADE -> filters.decade?.let { stringResource(R.string.song_filter_decade_name, it) }
    Picking.COUNTRY -> filters.country?.let(RadioLibrary::countryName)
    Picking.ARTIST -> filters.artist?.let { stringResource(R.string.song_filter_artist_picked, it) }
    Picking.KNOWN -> filters.known?.let { stringResource(it.label) }
}

/** What was picked, for the name of the page with the songs. */
@Composable
private fun filterNames(filters: SongFilters): List<String> = Picking.entries.map { chosen(it, filters) }.filterNotNull()

@Composable
private fun FilterMenu(filter: Picking, now: SongFilters, onPick: (SongFilters) -> Unit, onClose: () -> Unit) {
    val any = stringResource(R.string.song_filter_any)
    fun item(label: String, selected: Boolean, new: SongFilters) = MuiItem(label, selected = selected) { onPick(new); onClose() }
    when (filter) {
        Picking.COUNTRY -> return RadioCountryPicker(
            PODCAST_COUNTRIES, now.country, onPick = { onPick(now.copy(country = it)) }, onClose = onClose, first = item(any, now.country == null, now.copy(country = null))
        )
        Picking.ARTIST -> return MuiNameDialog(
            title = stringResource(R.string.song_filter_artist), initial = now.artist.orEmpty(), confirmLabel = stringResource(R.string.mui_done),
            onDone = { onPick(now.copy(artist = it.trim().ifEmpty { null })); onClose() }, onClose = onClose, hint = stringResource(R.string.song_filter_artist_hint)
        )
        else -> Unit
    }
    val items = when (filter) {
        Picking.MOOD -> listOf(item(any, now.mood == null, now.copy(mood = null))) + SongMood.entries.map { item(stringResource(it.label), it == now.mood, now.copy(mood = it)) }
        Picking.GENRE -> listOf(item(any, now.genre == null, now.copy(genre = null))) + SongGenre.entries.map { item(stringResource(it.label), it == now.genre, now.copy(genre = it)) }
        Picking.DECADE -> listOf(item(any, now.decade == null, now.copy(decade = null))) +
            SongFilters.DECADES.reversed().map { item(stringResource(R.string.song_filter_decade_name, it), it == now.decade, now.copy(decade = it)) }
        else -> listOf(item(any, now.known == null, now.copy(known = null))) + SongKnown.entries.map { item(stringResource(it.label), it == now.known, now.copy(known = it)) }
    }
    MuiMenu(title = title(filter), items = items, onClose = onClose, focusIndex = items.indexOfFirst { it.selected }.coerceAtLeast(0))
}
