@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.addon

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.image.sizedHomeArtworkUrl
import com.nuvio.tv.mobile.rememberIsCompact
import com.nuvio.tv.mobile.rowDragHandle
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioPageTop
import com.nuvio.tv.ui.components.NuvioRowButton
import com.nuvio.tv.ui.components.TvReorderList
import com.nuvio.tv.ui.screens.collection.NuvioTextField
import com.nuvio.tv.ui.screens.settings.settingsArrowRoom
import com.nuvio.tv.ui.theme.NuvioTheme

private const val PICTURE_WIDTH = 200
private const val NAME_MOST = 80
private val PICTURE_HEIGHT = 66.dp

/** The first posters of a row, so it is recognised at a glance; none on a phone, where the name needs the room. */
@Composable
internal fun RowPictures(pictures: List<String>) {
    if (pictures.isEmpty() || rememberIsCompact()) return
    Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
        pictures.forEach { picture ->
            AsyncImage(
                model = sizedHomeArtworkUrl(picture, PICTURE_WIDTH),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.height(PICTURE_HEIGHT).aspectRatio(2f / 3f).clip(RoundedCornerShape(NuvioTheme.radii.xs))
            )
        }
    }
}

/** What can be done with a row besides moving it and turning it off; null for a row with nothing more. */
internal class RowActions(val options: (() -> Unit)?, val rename: (() -> Unit)?, val sortApps: (() -> Unit)?, val remove: (() -> Unit)?) {
    val any: Boolean get() = listOf(options, rename, sortApps, remove).any { it != null }
}

@Composable
internal fun RowMenu(item: CatalogOrderItem, actions: RowActions, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val rows = listOf(
        R.string.home_rows_edit to actions.options,
        R.string.arrange_home_sort_apps to actions.sortApps,
        R.string.arrange_home_rename to actions.rename,
        R.string.add_row_remove to actions.remove
    ).filter { it.second != null }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    NuvioMenuDialog(title = item.catalogName, onDismiss = onDismiss) {
        rows.forEachIndexed { index, (label, act) ->
            NuvioMenuRow(
                stringResource(label),
                onClick = { onDismiss(); act?.invoke() },
                modifier = if (index == 0) Modifier.focusRequester(first) else Modifier
            )
        }
    }
}

@Composable
internal fun RenameRowDialog(item: CatalogOrderItem, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(item.catalogName) }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.arrange_home_rename), width = 460.dp) {
        NuvioTextField(text, { text = it.take(NAME_MOST) }, Modifier.fillMaxWidth(), focusRequester = field)
        NuvioMenuRow(stringResource(R.string.app_rename_save), onClick = { onSave(text); onDismiss() }, enabled = text.isNotBlank())
        if (!item.canRemove) NuvioMenuRow(stringResource(R.string.arrange_home_rename_reset), onClick = { onSave(null); onDismiss() })
    }
}

/** The Apps row opened: its apps in Home's order, moved like the rows. Each step is kept at once; Back while moving puts the app back. */
@Composable
internal fun SortAppsPage(viewModel: ArrangeHomeViewModel, onBack: () -> Unit) {
    val apps by viewModel.apps.collectAsState()
    var moving by remember { mutableStateOf<String?>(null) }
    var from by remember { mutableStateOf(0) }
    val side = if (rememberIsCompact()) NuvioTheme.spacing.lg else NuvioTheme.spacing.xxxl
    val scroll = rememberScrollState()
    BackHandler(enabled = moving == null, onBack = onBack)
    fun at(key: String) = apps.indexOfFirst { it.packageName == key }
    TvReorderList(
        items = apps,
        key = { it.packageName },
        canMove = { moving == null },
        movingKey = moving,
        onStartMove = { from = at(it); moving = it },
        onMoveBy = viewModel::moveApp,
        onConfirmMove = { moving = null },
        onCancelMove = {
            moving?.let { key ->
                val now = at(key)
                repeat(kotlin.math.abs(from - now)) { viewModel.moveApp(key, if (from < now) -1 else 1) }
            }
            moving = null
        },
        modifier = Modifier.fillMaxSize().settingsArrowRoom(scroll),
        scrollState = scroll,
        rowSpacing = NuvioTheme.spacing.md,
        contentPadding = PaddingValues(start = side, end = side, top = NuvioTheme.spacing.xl, bottom = NuvioTheme.spacing.xxxl),
        header = { Box(Modifier.padding(bottom = NuvioTheme.spacing.lg)) { NuvioPageTop(stringResource(R.string.arrange_home_sort_apps)) } },
        useHeaderAwareBringIntoView = true,
        scrollToTopOnEdgeItem = true
    ) { app, isMoving, onStart, onConfirm ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            Column(Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            NuvioRowButton(onClick = if (isMoving) onConfirm else onStart, modifier = Modifier.rowDragHandle(), strong = isMoving) {
                Icon(Icons.Default.Reorder, contentDescription = stringResource(R.string.cd_reorder))
            }
        }
    }
}
