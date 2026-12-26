package com.nuvio.tv.ui.screens.apps

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.InstalledAppsViewModel
import com.nuvio.tv.mobile.touchHint
import com.nuvio.tv.ui.components.InstalledAppActionsDialog
import com.nuvio.tv.ui.components.InstalledAppCard
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.appMoveKeys
import com.nuvio.tv.ui.components.clampedStep
import com.nuvio.tv.ui.components.rememberAppMoveState
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus

/** The apps in a folder, in a pop-up over the page. OK opens one, holding OK opens its menu (move, take out). */
@Composable
internal fun AppFolderPanel(folderId: String, onDismiss: () -> Unit, viewModel: InstalledAppsViewModel = hiltViewModel()) {
    val all by viewModel.apps.collectAsStateWithLifecycle()
    if (all.isEmpty()) return // Not read yet
    val folder = all.firstOrNull { it.packageName == folderId }
    // Its last app was taken out.
    LaunchedEffect(folder == null) { if (folder == null) onDismiss() }
    val content = folder?.folder ?: return
    val apps = content.apps.mapNotNull { id -> all.firstOrNull { it.packageName == id } }
    val context = LocalContext.current
    val move = rememberAppMoveState()
    val grid = rememberLazyGridState()
    val focus = remember { mutableMapOf<String, FocusRequester>() }
    fun focusOf(id: String) = focus.getOrPut(id) { FocusRequester() }
    var menuFor by remember { mutableStateOf<String?>(null) }
    // Where the highlight was, for the app that takes the place of one that left.
    var last by remember { mutableStateOf(0) }
    val ids = apps.map { it.packageName }
    LaunchedEffect(ids.size) {
        val id = ids.getOrNull(last.coerceAtMost(ids.lastIndex)) ?: return@LaunchedEffect
        repeat(FOCUS_TRIES) {
            withFrameNanos { }
            if (focusOf(id).tryRequestFocus()) return@LaunchedEffect
        }
    }
    val carriedAt = ids.indexOf(move.carrying)
    LaunchedEffect(move.carrying, carriedAt) {
        if (carriedAt < 0) return@LaunchedEffect
        if (grid.layoutInfo.visibleItemsInfo.none { it.index == carriedAt }) grid.animateScrollToItem(carriedAt)
        focusOf(ids[carriedAt]).tryRequestFocus()
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = NuvioTheme.skin.drawerScrim))) // theme-check: ok: the dim behind the folder
    val room = LocalConfiguration.current.screenWidthDp.dp - NuvioTheme.spacing.xxxl
    val columns = ((room - NuvioTheme.skin.parts.panelRoom * 2 + GAP) / (TILE + GAP)).toInt().coerceIn(1, minOf(MOST_COLUMNS, maxOf(apps.size, FEWEST_COLUMNS)))
    NuvioDialog(
        onDismiss = { if (move.carrying != null) move.drop() else onDismiss() },
        title = folder.label,
        width = (TILE * columns + GAP * (columns - 1) + NuvioTheme.skin.parts.panelRoom * 2 + EDGE * 2).coerceAtMost(room),
        usePlatformDefaultWidth = false,
        suppressFirstKeyUp = false
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = grid,
            // Room for the highlighted tile, which grows: the list clips at its edges.
            contentPadding = PaddingValues(EDGE),
            horizontalArrangement = Arrangement.spacedBy(GAP),
            verticalArrangement = Arrangement.spacedBy(GAP),
            modifier = Modifier.weight(1f, fill = false).appMoveKeys(move, rowSize = { columns }) { delta ->
                val from = ids.indexOf(move.carrying)
                val step = if (from < 0) 0 else clampedStep(from, delta, ids.lastIndex)
                if (step != 0) viewModel.setFolderOrder(folderId, ids.toMutableList().apply { add(from + step, removeAt(from)) })
            }
        ) {
            items(apps, key = { it.packageName }) { app ->
                InstalledAppCard(
                    app = app,
                    loadImage = viewModel::image,
                    onClick = { if (!move.placeAt(app.packageName, ids) && viewModel.launchFrom(folderId, app)) onDismiss() },
                    onLongClick = { last = ids.indexOf(app.packageName); menuFor = app.packageName },
                    modifier = Modifier.focusRequester(focusOf(app.packageName)),
                    rootModifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                    moving = move.carrying == app.packageName,
                    quietFocus = move.carrying != null && move.carrying != app.packageName,
                    width = TILE,
                    menu = true
                )
            }
        }
    }
    menuFor?.let { id ->
        val app = apps.firstOrNull { it.packageName == id }
        if (app == null) menuFor = null else InstalledAppActionsDialog(
            app = app,
            canMove = apps.size > 1,
            onMove = {
                move.pickUp(id)
                Toast.makeText(context, touchHint(R.string.app_move_hint, R.string.mobile_move_hint_touch), Toast.LENGTH_SHORT).show()
            },
            onAppInfo = { viewModel.openAppInfo(app) },
            onRename = { viewModel.rename(app, it) },
            iconChooser = viewModel.iconChooser(app),
            onSetPinned = { viewModel.setPinned(app, it) },
            folders = viewModel.folderActions(app),
            onDismiss = { menuFor = null }
        )
    }
}

private val TILE = 168.dp
private val GAP = 16.dp
private val EDGE = 12.dp
private const val MOST_COLUMNS = 4
private const val FEWEST_COLUMNS = 2
private const val FOCUS_TRIES = 30
