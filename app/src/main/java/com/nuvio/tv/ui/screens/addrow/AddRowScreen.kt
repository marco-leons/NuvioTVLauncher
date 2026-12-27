@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.addrow

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.R
import com.nuvio.tv.core.anime.ANIME_ROWS
import com.nuvio.tv.core.letterboxd.LETTERBOXD
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.livetv.home.HomeRowSection
import com.nuvio.tv.livetv.home.HomeRowsSetupViewModel
import com.nuvio.tv.mobile.discoverEdge
import com.nuvio.tv.mobile.discoverEdgeTall
import com.nuvio.tv.mobile.mobilePageScroll
import com.nuvio.tv.mobile.mobileScrollX
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.NuvioPageTop
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.screens.addon.CatalogOrderViewModel
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.discover.DiscoverGroupItem
import com.nuvio.tv.ui.screens.discover.DiscoverPickerViewModel
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus

/** The pages of Add Row, in the order of its list. */
internal enum class AddRowPage(@StringRes val title: Int, val switch: ExperimentalSwitch? = null) {
    DISCOVER(R.string.nav_discover),
    PUBLIC_LISTS(R.string.add_row_public_lists),
    COLLECTIONS(R.string.collections_card_title),
    ANIME(R.string.anime_heading, ANIME_ROWS),
    LETTERBOXD_LISTS(R.string.letterboxd_name, LETTERBOXD),
    OWN(R.string.add_row_make_your_own),
    ADDONS(R.string.add_row_addons),
    LIVE_SPORTS(R.string.add_row_live_sports),
    ON_DEMAND(R.string.home_rows_section_vod),
    NUTUBE_MUSIC(R.string.home_rows_section_nutube_music)
}

/** Everything that can be a row on Home, in one place: what it is on the left, and its cards beside it. */
@Composable
fun AddRowScreen(
    onBack: () -> Unit,
    viewModel: AddRowViewModel = hiltViewModel(),
    slices: DiscoverPickerViewModel = hiltViewModel(),
    order: CatalogOrderViewModel = hiltViewModel(),
    ownRows: HomeRowsSetupViewModel = hiltViewModel(),
    packs: CollectionPacksViewModel = hiltViewModel()
) {
    var page by rememberSaveable { mutableStateOf(AddRowPage.DISCOVER) }
    val first = remember { FocusRequester() }
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    val full by viewModel.full.collectAsState()
    val upright = rememberIsMobileView()
    val context = LocalContext.current
    val shownPages = remember { AddRowPage.entries.filter { it.switch?.on(context)?.value != false } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pageBackground()
            .padding(horizontal = discoverEdge(), vertical = discoverEdgeTall()),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        NuvioPageTop(stringResource(R.string.add_row_title), subtitle = stringResource(if (full) R.string.add_row_full else R.string.add_row_subtitle))
        // For when the highlighted card is about to go away: the highlight would fall on Discover and open that page.
        val toPageName: () -> Unit = { first.tryRequestFocus() }
        val pages: @Composable () -> Unit = {
            shownPages.forEach { one ->
                DiscoverGroupItem(
                    label = stringResource(one.title),
                    selected = one == page,
                    onFocused = { page = one },
                    modifier = if (one == page) Modifier.focusRequester(first) else Modifier,
                    across = !upright
                )
            }
        }
        if (upright) Row(Modifier.mobileScrollX(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) { pages() }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
            if (!upright) Column(
                Modifier.width(PAGES_WIDTH).fillMaxHeight().mobilePageScroll(),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)
            ) { pages() }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                when (page) {
                    AddRowPage.DISCOVER -> AddDiscoverRows(viewModel, slices)
                    AddRowPage.PUBLIC_LISTS -> AddPublicLists(viewModel, toPageName)
                    AddRowPage.COLLECTIONS -> AddCollections(viewModel, order, packs, toPageName)
                    AddRowPage.ANIME -> AddAnimeRows(viewModel)
                    AddRowPage.LETTERBOXD_LISTS -> AddLetterboxd(viewModel, toPageName)
                    AddRowPage.OWN -> AddOwnFilters(viewModel)
                    AddRowPage.ADDONS -> AddAddonRows(order)
                    AddRowPage.LIVE_SPORTS -> AddOwnRows(HomeRowSection.LIVE_SPORTS, ownRows)
                    AddRowPage.ON_DEMAND -> AddOwnRows(HomeRowSection.ON_DEMAND, ownRows)
                    AddRowPage.NUTUBE_MUSIC -> AddOwnRows(HomeRowSection.NUTUBE_MUSIC, ownRows)
                }
            }
        }
    }
}

private val PAGES_WIDTH = 200.dp
