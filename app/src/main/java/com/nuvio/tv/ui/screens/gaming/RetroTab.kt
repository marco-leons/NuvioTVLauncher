package com.nuvio.tv.ui.screens.gaming

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.gaming.GamingParts
import com.nuvio.tv.core.gaming.retro.RetroActivity
import com.nuvio.tv.core.gaming.retro.RetroGame
import com.nuvio.tv.core.gaming.retro.RetroSystem
import com.nuvio.tv.livetv.record.DriveFolders
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.components.NuvioTile
import com.nuvio.tv.ui.components.TabLine
import com.nuvio.tv.ui.screens.settings.DriveFolderDialog
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import com.nuvio.tv.ui.screens.today.SmallLine
import com.nuvio.tv.ui.theme.NuvioTheme
import java.util.Locale

/** What the tab's buttons do. */
internal class RetroActions(val onSetUp: () -> Unit = {}, val onFolder: () -> Unit = {}, val onLook: () -> Unit = {}, val onGame: (RetroGame) -> Unit = {}, val onMenu: (RetroGame) -> Unit = {})

private sealed interface RetroPopup {
    data object Download : RetroPopup
    data object Folder : RetroPopup
    data class Menu(val game: RetroGame) : RetroPopup
    data class Start(val game: RetroGame, val goOn: Boolean) : RetroPopup
}

@Composable
internal fun RetroTab(focus: FocusRequester, viewModel: RetroViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val shelf by viewModel.shelf.collectAsState()
    val changes by GamingParts.changed.collectAsState()
    val ready = remember(changes) { GamingParts.has(context, GamingParts.RETRO) }
    var popup by remember { mutableStateOf<RetroPopup?>(null) }
    // Also after a game: it now has a place to go on from.
    WhileOnPage(ready) { viewModel.look() }

    fun start(game: RetroGame, goOn: Boolean) {
        val parts = listOf(GamingParts.RETRO, GamingParts.key(game.system.core))
        if (parts.all { GamingParts.has(context, it) }) { popup = null; RetroActivity.open(context, game, goOn) } else popup = RetroPopup.Start(game, goOn)
    }
    RetroContent(ready, shelf, focus, RetroActions({ popup = RetroPopup.Download }, { popup = RetroPopup.Folder }, viewModel::look, { start(it, goOn = true) }, { popup = RetroPopup.Menu(it) }))
    val close = { popup = null }
    when (val open = popup) {
        null -> Unit
        RetroPopup.Download -> SettingsLockGate(close) {
            DownloadDialog(stringResource(R.string.gaming_retro_setup), listOf(GamingParts.RETRO), { popup = if (shelf.folder == null) RetroPopup.Folder else null }, close)
        }
        RetroPopup.Folder -> SettingsLockGate(close) { GameFolderDialog({ viewModel.choose(it); close() }, close) }
        is RetroPopup.Start -> DownloadDialog(
            stringResource(R.string.gaming_retro_part, open.game.system.title), listOf(GamingParts.RETRO, GamingParts.key(open.game.system.core)), { start(open.game, open.goOn) }, close
        )
        is RetroPopup.Menu -> GameMenu(open.game, open.game in shelf.recent, { start(open.game, it) }, { viewModel.forget(open.game); close() }, close)
    }
}

/** Android's own permission to read drives first, when it isn't on yet; then the folders. */
@Composable
private fun GameFolderDialog(onChosen: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(DriveFolders.hasAccess(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val listener = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) allowed = DriveFolders.hasAccess(context) }
        lifecycle.addObserver(listener)
        onDispose { lifecycle.removeObserver(listener) }
    }
    if (allowed) return DriveFolderDialog(Locale.getDefault(), onDismiss, onChosen, forReading = true)
    var failed by remember { mutableStateOf(false) }
    GamingMenu(stringResource(R.string.gaming_retro_folder), stringResource(if (failed) R.string.iptv_od_no_file_settings else R.string.gaming_retro_access), onDismiss) { first ->
        NuvioMenuRow(stringResource(R.string.gaming_retro_allow), { failed = !DriveFolders.openAccessSettings(context) }, Modifier.focusRequester(first))
        NuvioMenuRow(stringResource(R.string.action_cancel), onDismiss)
    }
}

@Composable
internal fun GameMenu(game: RetroGame, hasSave: Boolean, onStart: (Boolean) -> Unit, onForget: () -> Unit, onDismiss: () -> Unit) = GamingMenu(game.name, game.system.title, onDismiss) { first ->
    NuvioMenuRow(stringResource(if (hasSave) R.string.gaming_go_on else R.string.gaming_start), { onStart(true) }, Modifier.focusRequester(first))
    if (hasSave) {
        NuvioMenuRow(stringResource(R.string.gaming_retro_restart), { onStart(false) }, description = stringResource(R.string.gaming_retro_restart_sub))
        NuvioMenuRow(stringResource(R.string.gaming_retro_forget), onForget, description = stringResource(R.string.gaming_retro_forget_sub))
    }
}

@Composable
internal fun RetroContent(ready: Boolean, shelf: RetroShelf, focus: FocusRequester, actions: RetroActions) {
    if (!ready || shelf.folder == null) return Column(Modifier.fillMaxSize().padding(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = NuvioTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        val whole = Modifier.fillMaxWidth().focusRequester(focus)
        if (!ready) GamingEntry(Icons.Filled.Download, stringResource(R.string.gaming_retro_setup), stringResource(R.string.gaming_retro_setup_sub, megabytes(GamingParts.size(GamingParts.RETRO))), actions.onSetUp, whole)
        else GamingEntry(Icons.Filled.Folder, stringResource(R.string.gaming_retro_folder), stringResource(R.string.gaming_retro_folder_sub), actions.onFolder, whole)
        SmallLine(stringResource(R.string.gaming_retro_about), lines = 5)
        SmallLine(RetroSystem.entries.joinToString { it.title }, lines = 3)
    }
    val systems = remember(shelf.games) { shelf.games.map { it.system }.distinct() }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val system = systems.firstOrNull { it.name == picked } ?: if (shelf.recent.isEmpty()) systems.firstOrNull() else null
    val games = if (system == null) shelf.recent else shelf.games.filter { it.system == system }
    if (games.isEmpty()) return Box(Modifier.fillMaxSize(), Alignment.Center) {
        if (shelf.looking) LoadingIndicator()
        else NuvioMessage(
            stringResource(if (shelf.missing) R.string.gaming_retro_missing else R.string.gaming_retro_none), stringResource(if (shelf.missing) R.string.gaming_retro_missing_sub else R.string.gaming_retro_none_sub),
            button = {
                Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                    NuvioActionButton(stringResource(R.string.action_retry), actions.onLook, Modifier.focusRequester(focus))
                    NuvioActionButton(stringResource(R.string.gaming_retro_other_folder), actions.onFolder)
                }
            }
        )
    }
    Column(Modifier.fillMaxSize()) {
        TabLine {
            LazyRow(contentPadding = PaddingValues(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = NuvioTheme.spacing.sm), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                if (shelf.recent.isNotEmpty()) item { NuvioSubTab(stringResource(R.string.gaming_retro_recent), system == null, { picked = null }) }
                items(systems, key = { it.name }) { one -> NuvioSubTab(one.title, one == system, { picked = one.name }) }
                item { NuvioActionButton(stringResource(R.string.gaming_retro_other_folder), actions.onFolder, icon = Icons.Filled.Folder, compact = true) }
            }
        }
        LazyVerticalGrid(
            GridCells.Adaptive(CARD), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.md, bottom = NuvioTheme.spacing.xxxl),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            items(games, key = { it.id }) { game ->
                NuvioTile({ actions.onGame(game) }, if (game == games.first()) Modifier.focusRequester(focus) else Modifier, onLongClick = { actions.onMenu(game) }) {
                    Column(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                        // Two lines for every name, so the cards of a row are as high.
                        Text(game.name, style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextPrimary, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        SmallLine(game.system.title)
                    }
                }
            }
        }
    }
}

private val CARD = 190.dp
