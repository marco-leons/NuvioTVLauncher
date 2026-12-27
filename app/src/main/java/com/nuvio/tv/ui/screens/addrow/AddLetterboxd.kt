package com.nuvio.tv.ui.screens.addrow

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.mobile.MobileTouchDialog
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.OpenLinkButton
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus

private val CODE_SIZE = 200.dp

/** What somebody watched last by their name on Letterboxd, and the lists in the file they exported there. */
@Composable
internal fun AddLetterboxd(viewModel: AddRowViewModel, toPageName: () -> Unit, letterboxd: AddLetterboxdViewModel = hiltViewModel()) = AddRowPageColumn {
    val profile by letterboxd.profile.collectAsState()
    val lists by letterboxd.lists.collectAsState()
    val upload by letterboxd.upload.collectAsState()
    val added by viewModel.added.collectAsState()
    AddRowSearch(profile.query, stringResource(R.string.letterboxd_name_hint)) { letterboxd.find(it) }
    NuvioActionButton(stringResource(R.string.letterboxd_from_file), letterboxd::openUpload, Modifier.padding(horizontal = NuvioTheme.spacing.sm), compact = true)
    val asked = profile.query.isNotBlank()
    if (asked && profile.failed) AddRowNothing(profile) { toPageName(); letterboxd.find(profile.query, now = true) }
    else AddRowGrid {
        if (asked) when {
            profile.loading -> item(key = "loading", span = { GridItemSpan(maxLineSpan) }) { Note(stringResource(R.string.letterboxd_looking)) }
            profile.cards.isEmpty() -> item(key = "none", span = { GridItemSpan(maxLineSpan) }) { Note(stringResource(R.string.letterboxd_none)) }
            else -> listCards(profile.cards, added, viewModel)
        }
        itemsIndexed(lists, key = { index, _ -> "file:$index" }) { _, list ->
            AddRowCard(list.title, list.line(), emptyList(), list.row?.sourceKey in added, onClick = { letterboxd.pick(list, viewModel::toggle) })
        }
        if (!asked && lists.isEmpty()) item(key = "about", span = { GridItemSpan(maxLineSpan) }) { Note(stringResource(R.string.letterboxd_about)) }
    }
    if (upload != null) MobileTouchDialog(onDismissRequest = letterboxd::closeUpload, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LetterboxdUploadPage(upload ?: return@MobileTouchDialog, letterboxd::closeUpload)
    }
}

@Composable
private fun LetterboxdFileList.line(): String = when {
    failed -> stringResource(R.string.letterboxd_not_found)
    done != null -> stringResource(R.string.letterboxd_matching, done, count)
    else -> pluralStringResource(R.plurals.letterboxd_films, count, count)
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)

/** The code to scan with the phone or computer that has the file. */
@Composable
internal fun LetterboxdUploadPage(state: LetterboxdUpload, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val done = remember { FocusRequester() }
    LaunchedEffect(Unit) { done.tryRequestFocus() }
    Box(Modifier.fillMaxSize().pageBackground(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(NuvioTheme.spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            Text(
                state.problem ?: stringResource(R.string.letterboxd_scan),
                style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center
            )
            if (state.code != null) Image(state.code.asImageBitmap(), stringResource(R.string.cd_qr_code), Modifier.size(CODE_SIZE))
            if (state.address != null) Text(state.address, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                if (state.address != null) OpenLinkButton(state.address)
                NuvioActionButton(stringResource(R.string.action_cancel), onClose, Modifier.focusRequester(done))
            }
        }
    }
}
