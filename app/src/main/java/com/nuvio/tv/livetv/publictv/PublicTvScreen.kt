package com.nuvio.tv.livetv.publictv

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.livetv.record.RecordingResume
import com.nuvio.tv.mobile.besideMenuPill
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.components.NuvioTile
import com.nuvio.tv.ui.components.TabLine
import com.nuvio.tv.ui.components.fittedCardWidth
import com.nuvio.tv.ui.components.menuReturn
import com.nuvio.tv.ui.screens.appstore.StoreSearch
import com.nuvio.tv.livetv.ui.rememberHomeWideCardSize
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.today.Credit
import com.nuvio.tv.ui.screens.today.Line
import com.nuvio.tv.ui.screens.today.SmallLine
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.sites.clockLength
import java.util.Locale

/** Whether On Demand offers the Public TV page; follows its switches in Experimental. */
@Composable
internal fun rememberPublicTvOn(): Boolean {
    val context = LocalContext.current
    val public by PUBLIC_TV.on(context).collectAsState()
    val free by FREE_CHANNELS.on(context).collectAsState()
    return public || free
}

/** What to play, for On Demand's own player call. A program keeps its place as a recording does; [id] is blank for a live channel. */
internal class PublicTvPlay(val address: String, val title: String, val type: String, val id: String)

/** Public TV by country. [onBack] null: it stands in for On Demand, which has nothing else to show. */
@Composable
internal fun PublicTvScreen(onPlay: (PublicTvPlay) -> Unit, onBack: (() -> Unit)?, viewModel: PublicTvViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BackHandler(enabled = onBack != null) { onBack?.invoke() }
    PublicTvContent(state, rememberHomeWideCardSize().width, viewModel::pick, viewModel::search, viewModel::again, onPlay, onBack)
}

@Composable
internal fun PublicTvContent(
    state: PublicTvState, cardWidth: Dp, onTab: (String) -> Unit, onSearch: (String) -> Unit, onAgain: () -> Unit, onPlay: (PublicTvPlay) -> Unit, onBack: (() -> Unit)?
) {
    val edge = if (rememberIsMobileView()) NuvioTheme.spacing.lg else NuvioTheme.spacing.xl
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(start) }
    Column(Modifier.fillMaxSize().menuReturn().padding(start = edge, end = edge, top = edge)) {
        TabLine(selectedTab = start) {
            Row(Modifier.fillMaxWidth().besideMenuPill(edge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                if (onBack != null) NuvioRoundButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back), onBack)
                LazyRow(
                    Modifier.weight(1f), contentPadding = PaddingValues(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = NuvioTheme.spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                ) { items(state.tabs, key = { it }) { NuvioSubTab(tabName(it), it == state.tab, { onTab(it) }) } }
                NuvioRoundButton(Icons.Filled.Refresh, stringResource(R.string.cd_refresh), onAgain)
            }
        }
        if (state.programs != null) StoreSearch(
            state.query, onSearch, Modifier.fillMaxWidth().padding(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = NuvioTheme.spacing.sm), hint = stringResource(R.string.public_tv_search)
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gap = NuvioTheme.spacing.lg
            Tab(state, fittedCardWidth(maxWidth - NUVIO_TAB_LIFT_ROOM * 2, cardWidth, gap), gap, onAgain, onPlay)
        }
    }
}

@Composable
private fun Tab(state: PublicTvState, width: Dp, gap: Dp, onAgain: () -> Unit, onPlay: (PublicTvPlay) -> Unit) {
    val searching = state.query.isNotBlank()
    val live = if (searching) emptyList() else state.live.value
    val programs = state.programs
    if (live == null && programs == null) return Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
    if (live != null && live.isEmpty() && (programs == null || programs.value?.isEmpty() == true || programs.failed)) return NuvioMessage(
        stringResource(if (searching && programs?.failed == false) R.string.public_tv_nothing_found else R.string.public_tv_nothing),
        stringResource(if (searching) R.string.public_tv_nothing_found_sub else R.string.public_tv_nothing_sub),
        Modifier.fillMaxSize(), action = stringResource(R.string.action_retry), onAction = onAgain
    )
    val grid = rememberLazyGridState()
    LaunchedEffect(state.tab, state.query) { grid.scrollToItem(0) }
    LazyVerticalGrid(
        GridCells.FixedSize(width), Modifier.fillMaxSize(), grid,
        contentPadding = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.md, bottom = NuvioTheme.spacing.xxxl),
        horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        if (live == null || live.isNotEmpty()) wide("live") { NuvioSectionHeading(stringResource(R.string.public_tv_live)) }
        if (live == null) wide("live_wait") { Waiting() }
        else items(live, key = { "live ${it.name}" }) { channel ->
            TextTile(channel.name, tabName(state.tab), null, width) { onPlay(PublicTvPlay(channel.address, channel.name, "tv", "")) }
        }
        if (programs == null) return@LazyVerticalGrid
        wide("programs") { NuvioSectionHeading(stringResource(if (searching) R.string.public_tv_found else R.string.public_tv_programs)) }
        val shown = programs.value
        when {
            programs.failed -> wide("programs_failed") { SmallLine(stringResource(R.string.today_failed)) }
            shown == null -> wide("programs_wait") { Waiting() }
            else -> {
                items(shown, key = { "program ${it.id}" }) { program ->
                    TextTile(program.title, program.topic.takeIf { it != program.title }.orEmpty(), aboutProgram(program), width) {
                        onPlay(PublicTvPlay(program.address, program.title, RecordingResume.CONTENT_TYPE, RecordingResume.contentIdFor("mediathek/${program.id}")))
                    }
                }
                wide("credit") { Credit(stringResource(R.string.public_tv_credit)) }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.wide(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun Waiting() = Box(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.md), Alignment.CenterStart) { LoadingIndicator(size = NuvioTheme.spacing.xl) }

/** A channel or a program: the lists have no pictures, so its name is the tile. */
@Composable
private fun TextTile(name: String, about: String, more: String?, width: Dp, onClick: () -> Unit) = NuvioTile(onClick, Modifier.width(width)) {
    Column(Modifier.fillMaxWidth().height(width * TILE_HIGH).padding(NuvioTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)) {
        Line(name, Modifier.weight(1f), MaterialTheme.typography.titleMedium, lines = 2)
        if (about.isNotBlank()) SmallLine(about)
        if (more != null) SmallLine(more)
    }
}

/** "ARD · 1:28:40 · 2 hr. ago" */
private fun aboutProgram(program: PublicProgram): String = listOfNotNull(
    program.channel, clockLength(program.seconds),
    DateUtils.getRelativeTimeSpanString(program.at.toEpochMilli(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
).joinToString(" · ")

@Composable
private fun tabName(tab: String): String = when (tab) {
    NEWS_TAB -> stringResource(R.string.public_tv_news)
    FREE_TAB -> stringResource(R.string.public_tv_free)
    else -> Locale("", tab).getDisplayCountry(LocalContext.current.resources.configuration.locales[0])
}

private const val TILE_HIGH = 0.5f
