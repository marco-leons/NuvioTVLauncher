package com.nuvio.tv.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.ownfiles.OwnFile
import com.nuvio.tv.core.ownfiles.OwnFilesStatus
import com.nuvio.tv.core.ownfiles.OwnFolders
import com.nuvio.tv.core.ownfiles.OwnItem
import com.nuvio.tv.core.ownfiles.OwnTitle
import com.nuvio.tv.livetv.ondemand.VodDownloadPlay
import com.nuvio.tv.livetv.ui.FixMatchDialog
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.EmptyScreenState
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.PosterCardStyle
import com.nuvio.tv.ui.screens.experimental.OwnFoldersDialog
import com.nuvio.tv.ui.theme.NuvioTheme

/** My Files: a poster for each of your own films and shows. */
internal fun LazyGridScope.libraryFilesContent(
    items: List<OwnItem>?,
    status: OwnFilesStatus,
    posterCardStyle: PosterCardStyle,
    isWatched: (OwnItem) -> Boolean,
    onOpen: (OwnItem) -> Unit,
    onMenu: (OwnItem) -> Unit
) {
    val note = when {
        status.reading -> R.string.own_files_reading
        status.looking -> R.string.own_files_looking
        else -> null
    }
    if (!items.isNullOrEmpty() && (note != null || status.problems.isNotEmpty())) item(key = "own_files_status", span = { GridItemSpan(maxLineSpan) }) {
        Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)) {
            (listOfNotNull(note?.let { stringResource(it) }) + status.problems).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
            }
        }
    }
    when {
        items == null || (items.isEmpty() && status.busy) -> item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
        }
        items.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
            val context = LocalContext.current
            val folders by remember { OwnFolders.all(context) }.collectAsState()
            EmptyScreenState(
                title = stringResource(if (folders.isEmpty()) R.string.own_files_no_folders_title else R.string.own_files_empty_title),
                subtitle = when {
                    folders.isEmpty() -> stringResource(R.string.own_files_no_folders_text)
                    status.problems.isNotEmpty() -> status.problems.joinToString("\n")
                    else -> stringResource(R.string.own_files_empty_text)
                },
                icon = Icons.Default.Folder,
                height = 260.dp
            )
        }
        else -> items(items, key = { "own_${it.keys.first()}" }) { item ->
            GridContentCard(
                item = remember(item) { item.toPreview() },
                posterCardStyle = posterCardStyle,
                isWatched = isWatched(item),
                isInLibrary = false,
                onClick = { onOpen(item) },
                onLongPress = { onMenu(item) }
            )
        }
    }
}

/** My Files' buttons beside Library's tabs. An upright phone has room for their icons only. */
@Composable
internal fun LibraryFilesButtons(busy: Boolean, onFolders: () -> Unit, onRefresh: () -> Unit) {
    val folders = stringResource(R.string.own_files_folders)
    val refresh = stringResource(R.string.cd_refresh)
    if (rememberIsMobileView()) {
        NuvioRoundButton(Icons.Default.Folder, folders, onFolders)
        NuvioRoundButton(Icons.Default.Refresh, refresh, onRefresh, enabled = !busy)
    } else {
        NuvioTab(text = folders, selected = false, onClick = onFolders)
        NuvioTab(text = refresh, selected = false, onClick = onRefresh, enabled = !busy)
    }
}

/** The pop-ups of My Files. */
@Composable
internal fun LibraryFilesDialogs(viewModel: LibraryFilesViewModel, onOpenDetails: (OwnTitle) -> Unit, onPlay: (VodDownloadPlay) -> Unit) {
    val open by viewModel.dialog.collectAsState()
    val close = { viewModel.show(null) }
    when (val dialog = open) {
        null -> Unit
        LibraryFilesDialog.Folders -> OwnFoldersDialog(onDismiss = close)
        is LibraryFilesDialog.Menu -> OwnItemMenu(
            dialog.item, onDismiss = close,
            onPlay = { viewModel.open(dialog.item, onPlay) },
            onDetails = { close(); dialog.item.title?.let(onOpenDetails) },
            onFix = { viewModel.show(LibraryFilesDialog.Fix(dialog.item)) }
        )
        is LibraryFilesDialog.Files -> OwnFilesMenu(dialog.item, onDismiss = close) { viewModel.play(dialog.item, it, onPlay) }
        is LibraryFilesDialog.Fix -> {
            val item = dialog.item
            FixMatchDialog(
                title = item.title?.name ?: item.name.title,
                initialQuery = item.name.title,
                initialSeries = item.series,
                initialYear = item.name.year,
                scopeNote = stringResource(R.string.own_files_fix_note),
                hasFix = item.title != null,
                current = item.title?.let { Triple(it.name, it.year, it.series) },
                search = viewModel::search,
                onPick = { viewModel.fix(item, it) },
                onReset = { viewModel.fix(item, null) },
                onDismiss = close
            )
        }
    }
}

@Composable
internal fun OwnItemMenu(item: OwnItem, onDismiss: () -> Unit, onPlay: () -> Unit, onDetails: () -> Unit, onFix: () -> Unit) {
    NuvioMenuDialog(item.title?.name ?: item.name.title, onDismiss, subtitle = pluralStringResource(R.plurals.own_files_count, item.files.size, item.files.size)) {
        NuvioMenuRow(stringResource(R.string.own_files_play), onPlay)
        if (item.title != null) NuvioMenuRow(stringResource(R.string.cw_action_go_to_details), onDetails)
        NuvioMenuRow(stringResource(R.string.iptv_od_fix_match), onFix)
    }
}

/** Which of [item]'s files to play: its episodes, or its versions. */
@Composable
internal fun OwnFilesMenu(item: OwnItem, onDismiss: () -> Unit, onPlay: (OwnFile) -> Unit) {
    NuvioMenuDialog(item.title?.name ?: item.name.title, onDismiss, suppressFirstKeyUp = false) {
        item.files.forEach { file ->
            val season = file.name.season
            val episode = file.name.episode
            if (season != null && episode != null) NuvioMenuRow(stringResource(R.string.own_files_episode, season, episode), { onPlay(file) }, description = file.fileName)
            else NuvioMenuRow(file.fileName, { onPlay(file) })
        }
    }
}
