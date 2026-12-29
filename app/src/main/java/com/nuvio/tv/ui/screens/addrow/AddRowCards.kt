@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.addrow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.onFocusChanged
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.screens.addon.EditHomeViewModel
import com.nuvio.tv.ui.screens.addon.RowOffer
import com.nuvio.tv.ui.screens.addon.name
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.image.sizedHomeArtworkUrl
import com.nuvio.tv.mobile.mobileDp
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioTile
import com.nuvio.tv.ui.theme.NuvioTheme

private const val POSTER_WIDTH = 200
private const val POSTERS_MOST = 5
private val PICTURES_HEIGHT = 104.dp
private val CARD_WIDTH = 230.dp
private val MARK = 28.dp

/** Set in the picker under Home: its highlighted card is shown up there, in the place it would get. */
internal val LocalRowPreview = staticCompositionLocalOf<EditHomeViewModel?> { null }

/** One thing that can be a row: a strip of its [pictures], its name, a [line] saying what it is, and whether it is on Home. [opens]: it leads to more cards instead. */
@Composable
internal fun AddRowCard(
    title: String, line: String, pictures: List<String>, added: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, opens: Boolean = false,
    /** Its posters, for its preview in Home, when [pictures] is only a cover. */
    load: (suspend () -> List<String>)? = null
) {
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    val edit = LocalRowPreview.current
    val touch = rememberIsPhoneDevice()
    val offer = if (added || opens) null else RowOffer(title, line, pictures, load, onClick)
    val offered = edit?.offered?.collectAsState()?.value
    // A finger looks first: the row shows in its place, and Add Here (or a second tap) adds it.
    val press = { if (touch && edit != null && offer != null && offered?.name != offer.name) edit.offer(offer) else onClick() }
    NuvioTile(
        onClick = press, shape = shape,
        modifier = modifier.then(if (edit != null) Modifier.width(CARD_WIDTH) else Modifier.fillMaxWidth())
            .onFocusChanged { if (it.isFocused) edit?.offer(offer) }.semantics { selected = added }
    ) {
        Column(Modifier.fillMaxWidth().then(if (edit != null) Modifier.fillMaxHeight() else Modifier).background(NuvioTheme.colors.BackgroundCard)) {
            if (pictures.isNotEmpty()) Row(Modifier.fillMaxWidth().then(if (edit != null) Modifier.weight(1f) else Modifier.height(PICTURES_HEIGHT))) {
                pictures.take(POSTERS_MOST).forEach { picture ->
                    AsyncImage(
                        model = sizedHomeArtworkUrl(picture, POSTER_WIDTH),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(NuvioTheme.spacing.md),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (added) stringResource(R.string.add_row_on_home) else line,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (added) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!opens) AddRowMark(added)
            }
        }
    }
}

/** A plus on what can be added, a tick on what is on Home. */
@Composable
internal fun AddRowMark(added: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.size(MARK).background(if (added) NuvioTheme.colors.Secondary else NuvioTheme.colors.BackgroundElevated, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (added) Icons.Filled.Check else Icons.Filled.Add,
            contentDescription = null,
            tint = if (added) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextPrimary,
            modifier = Modifier.size(NuvioTheme.spacing.lg)
        )
    }
}

/** The cards every page of Add a Row has: one line of them under Home, a grid on a page of their own. With room for a highlighted card at the edges. */
@Composable
internal fun AddRowGrid(modifier: Modifier = Modifier, state: LazyGridState = rememberLazyGridState(), content: LazyGridScope.() -> Unit) = if (LocalRowPreview.current != null) LazyHorizontalGrid(
    rows = GridCells.Fixed(1),
    modifier = modifier.fillMaxSize(),
    state = state,
    contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
    content = content
) else LazyVerticalGrid(
    columns = GridCells.Adaptive(mobileDp(230.dp, 160.dp)),
    modifier = modifier.fillMaxSize(),
    state = state,
    contentPadding = PaddingValues(mobileDp(NuvioTheme.spacing.lg, NuvioTheme.spacing.xs)),
    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
    content = content
)

@Composable
internal fun AddRowLoading() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }

/** What stands in place of the cards when there are none. */
@Composable
internal fun AddRowNothing(state: AddRowCards, onRetry: () -> Unit) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    if (state.failed) NuvioMessage(
        stringResource(R.string.add_row_failed), stringResource(R.string.add_row_failed_sub),
        action = stringResource(R.string.action_retry), onAction = onRetry
    ) else NuvioMessage(
        stringResource(R.string.add_row_none_found),
        stringResource(if (state.badLink) R.string.add_row_bad_link else R.string.add_row_none_found_sub)
    )
}
