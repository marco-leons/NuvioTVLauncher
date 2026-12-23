package com.nuvio.tv.radio

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.BrowseType
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicBrowseRow
import com.nuvio.tv.music.MusicItemMenu
import com.nuvio.tv.music.MusicSectionHeader

/** How many stations Music's search lists under Radio Stations in All, and with the Radio Stations filter. */
internal const val RADIO_SEARCH_SHOWN = 8
internal const val RADIO_SEARCH_SHOWN_ALL = 60

/**
 * Up to [limit] radio stations whose name matches [query], looked up again whenever [searchedAt]
 * changes (a new search) or [limit] does.
 */
@Composable
internal fun rememberRadioSearch(query: String, searchedAt: Any?, limit: Int = RADIO_SEARCH_SHOWN): List<RadioStation> {
    val context = LocalContext.current
    remember(context) { RadioLogos.init(context) }
    val hits by produceState(initialValue = emptyList<RadioStation>(), searchedAt, limit) {
        val text = query.trim()
        value = if (text.length < 2) emptyList()
        else runCatching { RadioBrowserApi.search(text).take(limit) }.getOrDefault(emptyList())
        RadioLogos.prefetch(value)
    }
    return hits
}

/**
 * A compact list of stations under a header: Music search's Radio Stations and the Radio tab's A to Z list.
 * OK plays a station and the others become its queue. Logos are looked up only for rows that show.
 */
internal fun LazyListScope.radioStationList(
    keyPrefix: String,
    title: @Composable () -> String,
    stations: List<RadioStation>,
    onPlayed: () -> Unit,
    /** Side space for the rows, where the list itself has none (the Radio tab). */
    horizontalPadding: Dp = 0.dp
) {
    if (stations.isEmpty()) return
    item(key = "$keyPrefix-header") {
        MusicSectionHeader(title = title())
    }
    itemsIndexed(stations, key = { _, s -> "$keyPrefix-${s.id}" }) { index, station ->
        val context = LocalContext.current
        val logos by RadioLogos.found.collectAsState()
        LaunchedEffect(station.id) { RadioLogos.prefetch(listOf(station)) }
        MusicBrowseRow(
            title = station.name,
            subtitle = station.subtitle,
            thumbnailUrl = RadioLogos.logoFor(station, logos),
            type = BrowseType.OTHER,
            modifier = Modifier.padding(horizontal = horizontalPadding),
            onClick = {
                RadioPlayback.play(context, stations, index)
                onPlayed()
            },
            onLongClick = { MusicItemMenu.openStation(station) }
        )
    }
}
