package com.nuvio.tv.radio

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.music.bitchord.data.model.BrowseType
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicBrowseRow
import com.nuvio.tv.music.MusicSectionHeader

/** How many stations Music's search lists under Radio Stations. */
private const val SHOWN = 8

/** Radio stations whose name matches [query], looked up again whenever [searchedAt] changes (a new search). */
@Composable
internal fun rememberRadioSearch(query: String, searchedAt: Any?): List<RadioStation> {
    val context = LocalContext.current
    remember(context) { RadioLogos.init(context) }
    val hits by produceState(initialValue = emptyList<RadioStation>(), searchedAt) {
        val text = query.trim()
        value = if (text.length < 2) emptyList()
        else runCatching { RadioBrowserApi.search(text).take(SHOWN) }.getOrDefault(emptyList())
        RadioLogos.prefetch(value)
    }
    return hits
}

/** Music search's Radio Stations section: OK plays a station, the others become its queue. */
internal fun LazyListScope.radioSearchResults(stations: List<RadioStation>, onPlayed: () -> Unit) {
    if (stations.isEmpty()) return
    item(key = "search-radio-header") {
        MusicSectionHeader(title = stringResource(R.string.radio_search_results))
    }
    itemsIndexed(stations, key = { _, s -> "search-radio-${s.id}" }) { index, station ->
        val context = LocalContext.current
        val logos by RadioLogos.found.collectAsState()
        MusicBrowseRow(
            title = station.name,
            subtitle = station.subtitle,
            thumbnailUrl = RadioLogos.logoFor(station, logos),
            type = BrowseType.OTHER,
            onClick = {
                RadioPlayback.play(context, stations, index)
                onPlayed()
            }
        )
    }
}
