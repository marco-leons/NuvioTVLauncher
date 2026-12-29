@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.addrow

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.homerows.CollectionPack
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme

/** A folder's picture is a wide one, so fewer fit a card than posters do. */
private const val COVERS = 3

private fun List<Collection>.covers(): List<String> = flatMap { it.folders }.mapNotNull { it.coverImageUrl?.ifBlank { null } }.take(COVERS)

/** The packs people share, each a card that opens it. [closed]: the one opened last, whose card [card] gives the highlight back to. */
internal fun LazyGridScope.packCards(
    states: Map<CollectionPack, PackState>, closed: CollectionPack?, card: FocusRequester, onOpen: (CollectionPack) -> Unit, onRetry: () -> Unit
) =
    items(CollectionPack.entries, key = { "pack:$it" }) { pack ->
        val state = states[pack]
        val collections = state?.collections
        val line = when {
            state?.failed == true -> stringResource(R.string.add_row_failed)
            collections == null -> stringResource(R.string.add_row_pack_by, pack.maker)
            else -> pluralStringResource(R.plurals.add_row_collections, collections.size, collections.size) + " · " +
                collections.sumOf { it.folders.size }.let { pluralStringResource(R.plurals.music_folder_count, it, it) }
        }
        AddRowCard(
            pack.title, line, collections.orEmpty().covers(), added = false, opens = true,
            modifier = if (pack == closed) Modifier.focusRequester(card) else Modifier,
            onClick = { if (state?.failed == true) onRetry() else onOpen(pack) }
        )
    }

/** One pack opened: its collections, to add one by one or all at once. */
@Composable
internal fun AddPackCollections(pack: CollectionPack, viewModel: CollectionPacksViewModel, onBack: () -> Unit) {
    val states by viewModel.states.collectAsState()
    val added by viewModel.added.collectAsState()
    val collections = states[pack]?.collections
    val first = remember { FocusRequester() }
    BackHandler(onBack = onBack)
    LaunchedEffect(pack) { first.requestFocusAfterFrames() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.xs), // Room for the highlight
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            pack.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        NuvioActionButton(
            stringResource(R.string.add_row_pack_all), onClick = { viewModel.addAll(pack) }, modifier = Modifier.focusRequester(first), compact = true
        )
        NuvioActionButton(stringResource(R.string.action_back), onClick = onBack, compact = true)
    }
    if (collections == null) AddRowLoading()
    else AddRowGrid {
        items(collections, key = { it.id }) { collection ->
            AddRowCard(
                collection.title, collection.folders.size.let { pluralStringResource(R.plurals.music_folder_count, it, it) },
                listOf(collection).covers(), collection.id in added, onClick = { viewModel.toggle(collection) }
            )
        }
    }
}
