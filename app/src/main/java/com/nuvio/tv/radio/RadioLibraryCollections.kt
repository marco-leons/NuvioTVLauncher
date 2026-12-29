package com.nuvio.tv.radio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.BrowseType
import com.nuvio.tv.R
import com.nuvio.tv.music.LibraryActionButton
import com.nuvio.tv.music.LibraryHeroModel
import com.nuvio.tv.music.LibraryHint
import com.nuvio.tv.music.LibraryTile
import com.nuvio.tv.music.LibraryTileGrid
import com.nuvio.tv.music.MusicBrowseRow
import com.nuvio.tv.music.MusicItemMenu
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow

/** The Library hero for Radio Collections: all of them, or the one [open]. */
@Composable
internal fun radioCollectionsHero(
    collections: List<RadioCollection>,
    open: RadioCollection?,
    onOpen: (String?) -> Unit,
    onPlayed: () -> Unit
): LibraryHeroModel {
    val context = LocalContext.current
    val logos by RadioLogos.found.collectAsState()
    val stations = open?.stations ?: collections.firstOrNull { it.stations.isNotEmpty() }?.stations.orEmpty()
    return LibraryHeroModel(
        badge = stringResource(R.string.radio_nav_label),
        title = open?.name ?: stringResource(R.string.radio_collections_library),
        subtitle = if (open != null) {
            pluralStringResource(R.plurals.radio_collection_station_count, open.stations.size, open.stations.size)
        } else {
            stringResource(R.string.radio_collections_library_hint)
        },
        artworkUrl = stations.firstOrNull()?.let { RadioLogos.logoFor(it, logos) },
        primaryLabel = stringResource(R.string.music_action_play),
        onPrimary = if (stations.isNotEmpty()) ({ RadioPlayback.play(context, stations, 0); onPlayed() }) else null,
        secondaryLabel = if (open != null) stringResource(R.string.radio_collections_all) else null,
        onSecondary = if (open != null) ({ onOpen(null) }) else null
    )
}

/**
 * Library's Radio Collections: each collection as a tile, or the one [open] with Rename and Delete,
 * then its stations. OK plays a station; the button at the end of its row takes it out.
 */
internal fun LazyListScope.radioCollectionsLibrary(
    collections: List<RadioCollection>,
    open: RadioCollection?,
    onOpen: (String?) -> Unit,
    onPlayed: () -> Unit
) {
    if (open == null) {
        item(key = "radio-collections-grid") {
            val logos by RadioLogos.found.collectAsState()
            LaunchedEffect(collections) { RadioLogos.prefetch(collections.mapNotNull { it.stations.firstOrNull() }) }
            LibraryTileGrid(
                items = collections.map { c ->
                    LibraryTile(
                        artworkUrl = c.stations.firstOrNull()?.let { RadioLogos.logoFor(it, logos) },
                        title = c.name,
                        subtitle = pluralStringResource(R.plurals.radio_collection_station_count, c.stations.size, c.stations.size),
                        onClick = { onOpen(c.id) }
                    )
                }
            )
        }
        return
    }
    item(key = "radio-collection-actions") {
        var renaming by remember { mutableStateOf(false) }
        var deleting by remember { mutableStateOf(false) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LibraryActionButton(Icons.Default.Edit, stringResource(R.string.radio_collection_rename)) { renaming = true }
            LibraryActionButton(Icons.Default.Delete, stringResource(R.string.radio_collection_delete)) { deleting = true }
        }
        if (renaming) RadioCollectionNameDialog(open, station = null, onDone = { renaming = false })
        if (deleting) {
            NuvioMenuDialog(title = open.name, subtitle = stringResource(R.string.radio_collection_delete_hint), onDismiss = { deleting = false }) {
                NuvioMenuRow(stringResource(R.string.radio_collection_delete), onClick = {
                    deleting = false
                    onOpen(null)
                    RadioCollections.delete(open.id)
                })
            }
        }
    }
    if (open.stations.isEmpty()) {
        item(key = "radio-collection-empty") {
            LibraryHint(icon = Icons.Default.Radio, text = stringResource(R.string.radio_collection_empty), horizontalPadding = 0.dp)
        }
    }
    itemsIndexed(open.stations, key = { _, s -> "radio-collection-${s.id}" }) { index, station ->
        val context = LocalContext.current
        val logos by RadioLogos.found.collectAsState()
        LaunchedEffect(station.id) { RadioLogos.prefetch(listOf(station)) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MusicBrowseRow(
                title = station.name,
                subtitle = station.subtitle,
                thumbnailUrl = RadioLogos.logoFor(station, logos),
                type = BrowseType.OTHER,
                onClick = { RadioPlayback.play(context, open.stations, index); onPlayed() },
                modifier = Modifier.weight(1f),
                onLongClick = { MusicItemMenu.openStation(station) }
            )
            RadioIconButton(
                icon = Icons.Default.RemoveCircleOutline,
                description = stringResource(R.string.radio_collection_remove, open.name),
                active = false,
                onClick = { RadioCollections.toggle(open.id, station) }
            )
        }
    }
}
