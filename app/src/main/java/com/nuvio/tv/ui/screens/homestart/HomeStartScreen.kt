@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nuvio.tv.ui.screens.homestart

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.discover.DiscoverSlices
import com.nuvio.tv.core.homerows.HomeStartAsk
import com.nuvio.tv.core.homerows.STARTER_GENRES
import com.nuvio.tv.core.homerows.StarterHome
import com.nuvio.tv.core.homerows.StarterLike
import com.nuvio.tv.core.homerows.StarterRow
import com.nuvio.tv.mobile.rememberIsCompact
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioGroupHeading
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioPageTop
import com.nuvio.tv.ui.components.NuvioRowButton
import com.nuvio.tv.ui.components.UntestedMark
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.screens.addon.CatalogOrderItem
import com.nuvio.tv.ui.screens.addon.CatalogOrderViewModel
import com.nuvio.tv.ui.screens.addon.EditHomeViewModel
import com.nuvio.tv.ui.screens.addon.RowPictures
import com.nuvio.tv.ui.screens.addon.icon
import com.nuvio.tv.ui.screens.addon.rowIcon
import com.nuvio.tv.ui.screens.addrow.services
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

private val PREVIEW_POSTERS = 76.dp
private val CARD_POSTERS = 60.dp
private const val LISTED = 8
private const val CARD_PICTURES = 6

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface HomeStartEntryPoint {
    fun homeStartAsk(): HomeStartAsk
}

/** Asks a new profile how its Home should look, and returns true while it does; the caller shows nothing else then. */
@Composable
fun HomeStartGate(profileId: Int): Boolean {
    val context = LocalContext.current
    val ask = remember { EntryPointAccessors.fromApplication(context.applicationContext, HomeStartEntryPoint::class.java).homeStartAsk() }
    val asking by ask.asking.collectAsState()
    if ("$profileId" !in asking.orEmpty()) return false
    val key = "home-start-$profileId" // Another profile starts from the beginning
    UntestedMark { HomeStartScreen(hiltViewModel(key = key), hiltViewModel(key = key), hiltViewModel(key = key)) }
    return true
}

/** "How Should Home Look?": ready-made Homes, each shown as it is highlighted, or one put together from what someone likes. */
@Composable
internal fun HomeStartScreen(model: HomeStartViewModel, order: CatalogOrderViewModel, edit: EditHomeViewModel) {
    val open by model.open.collectAsState()
    val home by order.uiState.collectAsState()
    val state by model.state.collectAsState()
    if (!open || home.isLoading || state.busy) return Box(Modifier.fillMaxSize().pageBackground(), Alignment.Center) { LoadingIndicator() }
    val touch = rememberIsPhoneDevice()
    val now = remember(home.items) { home.items.map { it.key to it.disableKey } }
    val rows = state.rows(model.region)
    val standard = state.page == HomeStartPage.PICK && state.home == StarterHome.STANDARD
    fun go(page: HomeStartPage) = model.change { it.copy(page = page) }
    fun pick(home: StarterHome?) {
        model.change { it.copy(home = home) }
        when (home) {
            null -> go(HomeStartPage.LIKES)
            StarterHome.STANDARD -> model.use(now, editFirst = false)
            else -> go(HomeStartPage.READY)
        }
    }
    fun back() = go(
        when (state.page) {
            HomeStartPage.TASTE -> HomeStartPage.LIKES
            HomeStartPage.READY -> if (state.home == null) HomeStartPage.TASTE else HomeStartPage.PICK
            else -> HomeStartPage.PICK
        }
    )
    // On a TV there is nothing behind the first page to go back to; a phone leaves the app, as from Home.
    BackHandler(enabled = !touch || state.page != HomeStartPage.PICK, onBack = ::back)

    val preview: @Composable () -> Unit = {
        if (standard) NowPreview(home.items.filterNot { it.isDisabled }, edit) else StarterPreview(rows, model)
    }
    when (state.page) {
        HomeStartPage.PICK -> StartPage(
            R.string.home_start_title, stringResource(if (touch) R.string.home_start_sub_touch else R.string.home_start_sub), preview,
            buttons = {
                if (touch) NuvioActionButton(stringResource(if (state.home == null) R.string.setup_next else R.string.home_start_use), { pick(state.home) }, icon = Icons.Default.Check, primary = true)
                CopyButton(model)
            }
        ) { first ->
            Option(null, state.home == null, first.takeIf { state.home == null }, model, touch, ::pick)
            StarterHome.entries.forEach { one -> Option(one, state.home == one, first.takeIf { state.home == one }, model, touch, ::pick) }
        }
        HomeStartPage.LIKES -> StartPage(
            R.string.home_start_likes_title, stringResource(R.string.home_start_likes_sub), preview,
            buttons = {
                NuvioActionButton(stringResource(R.string.setup_next), { go(HomeStartPage.TASTE) }, primary = touch)
                NuvioActionButton(stringResource(R.string.home_start_others), ::back)
            }
        ) { first -> Likes(state.likes, first) { like -> model.change { it.copy(likes = it.likes.toggled(like)) } } }
        HomeStartPage.TASTE -> StartPage(
            R.string.home_start_taste_title, stringResource(R.string.home_start_taste_sub), preview,
            buttons = {
                NuvioActionButton(stringResource(R.string.setup_next), { go(HomeStartPage.READY) }, primary = touch)
                NuvioActionButton(stringResource(R.string.action_back), ::back)
            }
        ) { first -> Taste(state, model, first) }
        HomeStartPage.READY -> {
            val start = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (!touch) start.requestFocusAfterFrames() }
            StartPage(
                R.string.home_start_ready_title, pluralStringResource(R.plurals.home_start_ready_sub, rows.size, rows.size), preview,
                buttons = {
                    NuvioActionButton(stringResource(R.string.home_start_go), { model.use(now, editFirst = false) }, Modifier.focusRequester(start), icon = Icons.Default.Check, primary = touch)
                    NuvioActionButton(stringResource(R.string.home_start_edit), { model.use(now, editFirst = true) })
                    NuvioActionButton(stringResource(R.string.action_back), ::back)
                }
            ) { if (rememberIsCompact()) preview() else RowList(rows, model) }
        }
    }
}

private fun <T> Set<T>.toggled(one: T): Set<T> = if (one in this) this - one else this + one

/** A page of it: what to pick on the left with [buttons] under it, and Home as it would be on the right; no [preview] where there is no room. */
@Composable
private fun StartPage(
    @StringRes title: Int, subtitle: String, preview: @Composable () -> Unit, buttons: @Composable () -> Unit, content: @Composable ColumnScope.(FocusRequester) -> Unit
) {
    val compact = rememberIsCompact()
    val side = if (compact) NuvioTheme.spacing.lg else NuvioTheme.spacing.xxxl
    val first = remember(title) { FocusRequester() }
    val touch = rememberIsPhoneDevice() // Nothing is highlighted for a finger
    LaunchedEffect(title) { if (!touch) first.requestFocusAfterFrames() }
    Column(
        Modifier.fillMaxSize().pageBackground().padding(horizontal = side, vertical = NuvioTheme.spacing.xl),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        NuvioPageTop(stringResource(title), subtitle = subtitle)
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(NuvioTheme.spacing.xs).focusGroup(),
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                ) { content(first) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) { buttons() }
            }
            if (!compact) {
                val shape = RoundedCornerShape(NuvioTheme.radii.xl)
                Box(Modifier.weight(1.4f).fillMaxHeight().clip(shape).border(1.dp, NuvioTheme.colors.Border, shape).padding(NuvioTheme.spacing.lg)) { preview() }
            }
        }
    }
}

private val StarterHome?.icon: ImageVector
    get() = when (this) {
        null -> Icons.Default.Tune
        StarterHome.FILM_LOVER -> Icons.Default.Movie
        StarterHome.MATCH_DAY -> Icons.Default.SportsSoccer
        StarterHome.MUSIC_APPS -> Icons.Default.LibraryMusic
        StarterHome.FAMILY -> Icons.Default.FamilyRestroom
        StarterHome.STANDARD -> Icons.Default.Home
    }

/** One Home to pick; null is Choose What You Like. A highlight shows it, and OK takes it. A finger shows it first, and takes it with the button below. */
@Composable
private fun Option(home: StarterHome?, selected: Boolean, first: FocusRequester?, model: HomeStartViewModel, touch: Boolean, onPick: (StarterHome?) -> Unit) {
    val show = { model.change { it.copy(home = home) } }
    NuvioRowButton(
        onClick = { if (touch) show() else onPick(home) }, selected = touch && selected,
        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused && !touch) show() }.semantics { this.selected = selected }
            .then(first?.let { Modifier.focusRequester(it) } ?: Modifier)
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                Icon(home.icon, contentDescription = null, modifier = Modifier.size(NuvioTheme.spacing.xl))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(home?.title ?: R.string.home_start_choose), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(home?.line ?: R.string.home_start_choose_line), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (touch && selected) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(NuvioTheme.spacing.xl))
            }
            if (rememberIsCompact() && home != null) CardPosters(home, model)
        }
    }
}

/** On a phone, where there is no preview beside it, a Home shows the posters of its first rows on its own card. */
@Composable
private fun CardPosters(home: StarterHome, model: HomeStartViewModel) {
    val rows = home.rows.filter { it is StarterRow.Slice || it is StarterRow.Filter }.take(2)
    val pictures by model.pictures.collectAsState()
    LaunchedEffect(home) { rows.forEach(model::want) }
    if (rows.isNotEmpty()) RowPictures(rows.flatMap { pictures[it].orEmpty().take(CARD_PICTURES / 2) }, emptyList(), Icons.Default.Movie, plain = false, height = CARD_POSTERS)
}

@Composable
private fun CopyButton(model: HomeStartViewModel) {
    val others by model.others.collectAsState()
    var choosing by remember { mutableStateOf(false) }
    if (others.isEmpty()) return
    NuvioActionButton(stringResource(R.string.home_start_copy), { choosing = true })
    if (choosing) NuvioMenuDialog(title = stringResource(R.string.home_start_copy), onDismiss = { choosing = false }) {
        others.forEach { profile -> NuvioMenuRow(profile.name, onClick = { choosing = false; model.copy(profile) }) }
    }
}

private val StarterLike.icon: ImageVector
    get() = when (this) {
        StarterLike.APPS -> Icons.Default.Apps
        StarterLike.FILMS_SERIES -> Icons.Default.Movie
        StarterLike.SPORTS -> Icons.Default.SportsSoccer
        StarterLike.LIVE_TV -> Icons.Default.LiveTv
        StarterLike.MUSIC -> Icons.Default.LibraryMusic
        StarterLike.NUTUBE -> Icons.Default.PlayArrow
        StarterLike.ACCLAIMED -> Icons.Default.EmojiEvents
        StarterLike.GEMS -> Icons.Default.Star
        StarterLike.KIDS -> Icons.Default.FamilyRestroom
    }

@Composable
private fun Likes(likes: Set<StarterLike>, first: FocusRequester, onToggle: (StarterLike) -> Unit) = StarterLike.entries.chunked(2).forEach { line ->
    Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        line.forEach { like ->
            val on = like in likes
            NuvioRowButton(
                onClick = { onToggle(like) }, selected = on,
                modifier = Modifier.weight(1f).semantics { selected = on }.then(if (like.ordinal == 0) Modifier.focusRequester(first) else Modifier)
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = NuvioTheme.spacing.xxxl),
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (on) Icons.Default.Check else like.icon, contentDescription = null, modifier = Modifier.size(NuvioTheme.spacing.xl))
                    Text(stringResource(like.title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (line.size == 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun Taste(state: HomeStartState, model: HomeStartViewModel, first: FocusRequester) {
    NuvioGroupHeading(stringResource(R.string.discover_group_genre))
    Choices(STARTER_GENRES.map { id -> id to stringResource(requireNotNull(DiscoverSlices.byId(id)).titleRes) }, state.genres, first) { id ->
        model.change { it.copy(genres = it.genres.toggled(id)) }
    }
    NuvioGroupHeading(stringResource(R.string.home_start_services))
    val services = remember { services(model.region.orEmpty()) }
    Choices(services.map { it to it.second }, state.services.toSet(), null) { one ->
        model.change { it.copy(services = if (one in it.services) it.services - one else it.services + one) }
    }
}

@Composable
private fun <T> Choices(choices: List<Pair<T, String>>, on: Set<T>, first: FocusRequester?, onToggle: (T) -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
) {
    choices.forEachIndexed { index, (one, name) ->
        NuvioActionButton(
            name, { onToggle(one) }, if (index == 0 && first != null) Modifier.focusRequester(first) else Modifier,
            icon = if (one in on) Icons.Default.Check else null, selected = one in on, compact = true
        )
    }
}

/** The rows that were picked, by name and in order. */
@Composable
private fun RowList(rows: List<StarterRow>, model: HomeStartViewModel) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
    // The highlight can't go down a list there is nothing to press in, so what doesn't fit is counted.
    val shown = if (rows.size > LISTED) rows.take(LISTED - 1) else rows
    shown.forEachIndexed { index, row ->
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
            Text("${index + 1}", Modifier.width(NuvioTheme.spacing.lg), style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextTertiary)
            Text(model.name(row), style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (shown.size < rows.size) Text(
        stringResource(R.string.home_start_more_rows, rows.size - shown.size), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary
    )
}

@Composable
private fun StarterPreview(rows: List<StarterRow>, model: HomeStartViewModel) {
    val pictures by model.pictures.collectAsState()
    val apps by model.appNames.collectAsState()
    PreviewRows {
        rows.forEach { row ->
            LaunchedEffect(row) { model.want(row) }
            val fixed = row as? StarterRow.Fixed
            val live = row as? StarterRow.Live
            val icon = rowIcon(live?.kind, fixed?.key.orEmpty())
            PreviewRow(model.name(row), icon, pictures[row].orEmpty(), if (icon == Icons.Default.Apps) apps else emptyList(), plain = fixed != null || live != null)
        }
    }
}

/** Home as it is without choosing anything. */
@Composable
private fun NowPreview(items: List<CatalogOrderItem>, edit: EditHomeViewModel) {
    val pictures by edit.pictures.collectAsState()
    val apps by edit.apps.collectAsState()
    PreviewRows {
        items.take(LISTED).forEach { item ->
            LaunchedEffect(item.key) { edit.wantPictures(item) }
            PreviewRow(item.catalogName, item.icon, pictures[item.key].orEmpty(), if (item.icon == Icons.Default.Apps) apps.map { it.label } else emptyList(), plain = item.addonId.isEmpty())
        }
    }
}

/** As much of Home as fits; it runs on under the edge, or down the page on a phone. */
@Composable
private fun PreviewRows(rows: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().then(if (rememberIsCompact()) Modifier else Modifier.verticalScroll(rememberScrollState(), enabled = rememberIsPhoneDevice())), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), content = rows)

@Composable
private fun PreviewRow(name: String, icon: ImageVector, pictures: List<String>, tiles: List<String>, plain: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
    Text(name, style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    RowPictures(pictures, tiles, icon, plain, PREVIEW_POSTERS)
}
