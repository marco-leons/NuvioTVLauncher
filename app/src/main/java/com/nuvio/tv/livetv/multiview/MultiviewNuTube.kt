package com.nuvio.tv.livetv.multiview

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.livetv.mui.MuiPickerOption
import com.nuvio.tv.livetv.mui.MuiPickerSection
import com.nuvio.tv.livetv.mui.MuiPickerVideo
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.LiveTextField
import com.nuvio.tv.livetv.ui.spokenCursor
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus
import com.nuvio.tv.youtube.YouTubeSettings
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtSearchFilter
import com.nuvio.tv.youtube.YtTab
import com.nuvio.tv.youtube.YtUiState
import com.nuvio.tv.youtube.back
import com.nuvio.tv.youtube.loadMore
import com.nuvio.tv.youtube.retryPage
import com.nuvio.tv.youtube.search
import com.nuvio.tv.youtube.selectTab
import com.nuvio.tv.youtube.setSearchFilter

/** The Multiview picker's nuTube tab. [viewModel] is made the first time the tab is used. */
internal class MultiviewNuTubeTab(
    val on: Boolean,
    val viewModel: YouTubeViewModel?,
    val onShow: () -> Unit,
    val onPick: (YtItem) -> Unit,
)

/** The picker's places the remote moves between, top to bottom. */
internal class MultiviewNuTubeFocus(
    val tabs: FocusRequester,
    val actions: FocusRequester,
    val field: FocusRequester,
    val list: FocusRequester,
)

/** One line of the nuTube list: a section's title, or a video under it. */
internal sealed interface NuTubePickerItem {
    data class Title(val text: String) : NuTubePickerItem
    data class Video(val item: YtItem) : NuTubePickerItem
}

/** What a nuTube page has that can play in a pane, as one list. A video in several rows is listed once. */
internal fun nuTubePickerItems(state: YtUiState): List<NuTubePickerItem> = buildList {
    val seen = HashSet<String>()
    fun videos(items: List<YtItem>) = items.filter { NuTubePanes.canPlay(it) && seen.add(checkNotNull(it.videoId)) }
    state.rows.forEach { row ->
        val videos = videos(row.items)
        if (videos.isNotEmpty()) {
            if (row.title.isNotBlank()) add(NuTubePickerItem.Title(row.title))
            videos.forEach { add(NuTubePickerItem.Video(it)) }
        }
    }
    videos(state.grid).forEach { add(NuTubePickerItem.Video(it)) }
}

/** Live first, as that is what Multiview is mostly for, then your nuTube tabs that list videos. */
internal fun nuTubePickerTabs(visible: List<YtTab>): List<YtTab> =
    (listOf(YtTab.LIVE) + visible).distinct() - setOf(YtTab.PLAYLISTS, YtTab.SHORTS, YtTab.TWITCH, YtTab.KICK, YtTab.DAILYMOTION, YtTab.ARCHIVE)

private val SEARCH_FILTERS = listOf(YtSearchFilter.ALL, YtSearchFilter.LIVE, YtSearchFilter.VIDEOS)

/** How near the list's end the next page is asked for. */
private const val LOAD_AHEAD = 6

/**
 * The nuTube tab: Search, Clear and Retry, a chip for each feed (or search filter), then the videos.
 * The list is one focus target with a cursor, like the picker's other lists.
 */
@Composable
internal fun MultiviewNuTubePanel(
    tab: MultiviewNuTubeTab,
    searching: Boolean,
    onSearching: (Boolean) -> Unit,
    paneId: Int,
    panes: List<MultiviewPaneState>,
    focus: MultiviewNuTubeFocus,
    onClear: () -> Unit,
    onRetry: () -> Unit,
    onMakePrimary: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val viewModel = tab.viewModel ?: return
    val context = LocalContext.current
    val page by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        if (!viewModel.feedRequested) {
            viewModel.feedRequested = true
            viewModel.selectTab(YtTab.LIVE, remember = false)
        }
    }
    val items = remember(page.rows, page.grid) { nuTubePickerItems(page) }
    val videoAt = remember(items) { items.indices.filter { items[it] is NuTubePickerItem.Video } }
    var cursor by remember { mutableIntStateOf(0) }
    var hasFocus by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val chipFocus = remember { FocusRequester() }
    val pane = panes.firstOrNull { it.id == paneId }
    var query by remember { mutableStateOf(page.search?.query.orEmpty()) }
    val signInFirst = page.search == null && page.tab.needsSignIn && !page.signedIn

    // Another feed, search or filter: from its top.
    LaunchedEffect(page.tab, page.search) {
        cursor = 0
        listState.scrollToItem(0)
    }
    LaunchedEffect(videoAt) { cursor = cursor.coerceIn(0, videoAt.lastIndex.coerceAtLeast(0)) }
    LaunchedEffect(cursor, videoAt) {
        val at = videoAt.getOrNull(cursor) ?: return@LaunchedEffect
        // Moving up to a section's first video shows its title too.
        listState.keepRowVisible(if (items.getOrNull(at - 1) is NuTubePickerItem.Title) at - 1 else at)
        if (cursor >= videoAt.size - LOAD_AHEAD) viewModel.loadMore()
    }
    // Closing the search (Done or Back) goes back to the feed that was there.
    LaunchedEffect(searching) {
        if (searching) {
            focus.field.tryRequestFocus()
        } else if (viewModel.state.value.search != null) {
            while (viewModel.back()) Unit
            query = ""
            val feed = viewModel.state.value
            if (feed.isEmpty) viewModel.selectTab(feed.tab, remember = false)
            focus.actions.tryRequestFocus()
        }
    }

    fun reload() {
        if (page.search != null) viewModel.retryPage() else viewModel.selectTab(page.tab, remember = false)
    }
    fun submit() {
        val wanted = query.trim()
        if (wanted.isNotEmpty() && wanted != page.search?.query) viewModel.search(wanted)
        focus.list.tryRequestFocus()
    }

    Column(modifier) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (searching) Row(
                Modifier.fillMaxWidth().onDown { submit() },
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) {
                    LiveTextField(
                        value = query, onValueChange = { query = it }, hint = stringResource(R.string.search_placeholder_nutube),
                        focusRequester = focus.field, onDone = ::submit
                    )
                }
                MultiviewChip(stringResource(R.string.iptv_multiview_done)) { onSearching(false) }
            } else Row(
                Modifier.fillMaxWidth().onDown { chipFocus.tryRequestFocus() },
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MultiviewChip(
                    stringResource(R.string.iptv_multiview_title_search), Modifier.weight(1f).focusRequester(focus.actions),
                    icon = Icons.Default.Search, center = true
                ) { onSearching(true) }
                if (pane?.channelKey != null || pane?.error != null) {
                    MultiviewChip(stringResource(R.string.iptv_multiview_clear), icon = Icons.Default.Close, onClick = onClear)
                }
                if (pane?.error != null) MultiviewChip(stringResource(R.string.action_retry), icon = Icons.Default.Refresh, onClick = onRetry)
                if (onMakePrimary != null) MultiviewChip(stringResource(R.string.iptv_multiview_make_primary), onClick = onMakePrimary)
            }
            val chips = Modifier.fillMaxWidth().onDown { focus.list.tryRequestFocus() }
            val chipState = rememberLazyListState()
            if (!searching) {
                val tabs = remember { nuTubePickerTabs(YouTubeSettings.visibleTabs(context)) }
                LazyRow(chips, chipState, contentPadding = PaddingValues(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(tabs, key = { _, t -> t.name }) { _, t ->
                        MultiviewChip(
                            stringResource(t.titleRes), if (t == page.tab) Modifier.focusRequester(chipFocus) else Modifier,
                            selected = t == page.tab, subtle = true
                        ) { if (t != page.tab) viewModel.selectTab(t, remember = false) }
                    }
                }
            } else page.search?.let { search ->
                LazyRow(chips, chipState, contentPadding = PaddingValues(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(SEARCH_FILTERS, key = { _, f -> f.name }) { _, f ->
                        MultiviewChip(
                            stringResource(f.labelRes), if (f == search.filter) Modifier.focusRequester(chipFocus) else Modifier,
                            selected = f == search.filter, subtle = true
                        ) { viewModel.setSearchFilter(f) }
                    }
                }
            }
        }
        val failed = items.isEmpty() && !page.loading && !signInFirst
        val current = (items.getOrNull(videoAt.getOrNull(cursor) ?: -1) as? NuTubePickerItem.Video)?.item
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .onPreviewKeyEvent { event ->
                    if (!isPickerKey(event.key)) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) when {
                        event.key == Key.DirectionDown -> { if (cursor < videoAt.lastIndex) cursor++ }
                        event.key == Key.DirectionUp -> {
                            if (cursor > 0) cursor--
                            else if (!chipFocus.tryRequestFocus()) (if (searching) focus.field else focus.actions).tryRequestFocus()
                        }
                        // Left: back to the top of the list, then up to the tabs.
                        event.key == Key.DirectionLeft -> if (event.nativeKeyEvent.repeatCount == 0) {
                            if (cursor > 0) cursor = 0 else focus.tabs.tryRequestFocus()
                        }
                        isPickerOk(event.key) && event.nativeKeyEvent.repeatCount == 0 ->
                            if (current != null) tab.onPick(current) else if (failed) reload()
                    }
                    true
                }
                .onFocusChanged { hasFocus = it.hasFocus }
                .focusRequester(focus.list)
                .spokenCursor(listOf(current?.title, current?.author))
                .focusable()
        ) {
            when {
                items.isEmpty() && page.loading -> PanelNote(stringResource(R.string.iptv_multiview_loading))
                items.isEmpty() && signInFirst -> PanelNote(stringResource(R.string.nutube_sign_in_first))
                failed -> Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    MuiPickerOption(stringResource(R.string.action_retry), page.error ?: stringResource(R.string.nutube_nothing_here), hasFocus, ::reload)
                }
                else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 4.dp)) {
                    itemsIndexed(items, key = { i, item ->
                        when (item) { is NuTubePickerItem.Title -> "t:$i"; is NuTubePickerItem.Video -> "v:${item.item.videoId}" }
                    }) { i, item ->
                        when (item) {
                            is NuTubePickerItem.Title -> MuiPickerSection(item.text)
                            is NuTubePickerItem.Video -> VideoRow(item.item, panes, paneId, on = hasFocus && videoAt.getOrNull(cursor) == i) {
                                cursor = videoAt.indexOf(i).coerceAtLeast(0)
                                tab.onPick(item.item)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoRow(item: YtItem, panes: List<MultiviewPaneState>, paneId: Int, on: Boolean, onClick: () -> Unit) {
    val key = item.videoId?.let(NuTubePanes::keyOf)
    val playingIn = panes.filter { it.channelKey == key }.map { it.id }
    val here = paneId in playingIn
    MuiPickerVideo(
        picture = item.thumbnail,
        badge = if (item.isLive) stringResource(R.string.iptv_gx_tag_live) else item.badge,
        title = item.title,
        line = when {
            here -> stringResource(R.string.iptv_multiview_playing_here)
            playingIn.isNotEmpty() -> stringResource(R.string.mmv_playing_in_pane, playingIn.first() + 1)
            else -> listOfNotNull(item.author, item.meta).filter { it.isNotBlank() }.joinToString(" · ")
        },
        lineAccent = playingIn.isNotEmpty(),
        playingHere = here,
        on = on,
        onClick = onClick,
    )
}

@Composable
private fun PanelNote(text: String) =
    LiveText(text, Modifier.padding(18.dp), color = NuvioTheme.colors.TextSecondary, maxLines = 3)

/** Down leaves this row for the one below by [action], not for whatever sits nearest. */
private fun Modifier.onDown(action: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    if (event.key != Key.DirectionDown) return@onPreviewKeyEvent false
    if (event.type == KeyEventType.KeyDown) action()
    true
}
