@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.addrow

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.home.HomeRowSection
import com.nuvio.tv.livetv.home.HomeRowsSetupViewModel
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioPageTop
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.NuvioTabRow
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.components.TabLine
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.screens.addon.CatalogOrderViewModel
import com.nuvio.tv.ui.screens.addon.EditHomeViewModel
import com.nuvio.tv.ui.screens.discover.DiscoverPickerViewModel
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.util.tryRequestFocus

/** The pages of Add a Row, in the order of its tabs. */
internal enum class AddRowTab(@StringRes val title: Int) {
    FOR_YOU(R.string.edit_home_for_you),
    DISCOVER(R.string.nav_discover),
    PUBLIC_LISTS(R.string.add_row_public_lists),
    COLLECTIONS(R.string.collections_card_title),
    ADDONS(R.string.add_row_addons),
    LIVE_SPORTS(R.string.add_row_live_sports),
    ON_DEMAND(R.string.home_rows_section_vod),
    NUTUBE_MUSIC(R.string.home_rows_section_nutube_music),
    OWN(R.string.add_row_make_your_own)
}

/** What the pages of Add a Row work with. */
internal class AddRowModels(
    val adding: AddRowViewModel, val slices: DiscoverPickerViewModel, val setup: HomeRowsSetupViewModel, val packs: CollectionPacksViewModel
)

@Composable
private fun addRowModels() = AddRowModels(hiltViewModel(), hiltViewModel(), hiltViewModel(), hiltViewModel())

/**
 * Everything that can be a row on Home, in a panel under Home itself (a TV, and a tablet held sideways). The highlighted
 * one is shown up there in its place.
 */
@Composable
internal fun AddRowPanel(order: CatalogOrderViewModel, edit: EditHomeViewModel, onClose: () -> Unit, models: AddRowModels = addRowModels()) {
    val corner = NuvioTheme.radii.xl
    BackHandler(onBack = onClose)
    CompositionLocalProvider(LocalRowPreview provides edit) {
        Column(
            Modifier.fillMaxWidth().height(PANEL_HEIGHT)
                .skinPanel(RoundedCornerShape(topStart = corner, topEnd = corner), fill = NuvioTheme.colors.BackgroundElevated, border = null, kind = SkinPanelKind.IN_PAGE)
                // The highlight stays in the panel until a row is picked or Back closes it.
                .focusProperties { onExit = { if (requestedFocusDirection in ARROWS) cancelFocusChange() } }
                .focusGroup()
                .padding(horizontal = NuvioTheme.spacing.xl).padding(top = NuvioTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) { AddRowContent(order, edit, models) }
    }
}

private val PANEL_HEIGHT = 268.dp
private val ARROWS = setOf(FocusDirection.Up, FocusDirection.Down, FocusDirection.Left, FocusDirection.Right)

/** The same as a page of its own, where there is no room for Home above it: a phone, and a tablet held upright. */
@Composable
internal fun AddRowPage(order: CatalogOrderViewModel, edit: EditHomeViewModel, onBack: () -> Unit, models: AddRowModels = addRowModels()) = Column(
    Modifier.fillMaxSize().padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md),
    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
) {
    BackHandler(onBack = onBack)
    NuvioPageTop(stringResource(R.string.add_row_title))
    AddRowContent(order, edit, models)
}

@Composable
private fun AddRowContent(order: CatalogOrderViewModel, edit: EditHomeViewModel, models: AddRowModels) {
    var tab by rememberSaveable { mutableStateOf(AddRowTab.FOR_YOU) }
    val first = remember { FocusRequester() }
    val full by models.adding.full.collectAsState()
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    fun open(one: AddRowTab) {
        if (one != tab) edit.offer(null)
        tab = one
    }
    // For when the highlighted card is about to go away: the highlight would fall on something else.
    val toTab: () -> Unit = { first.tryRequestFocus() }
    TabLine {
        NuvioTabRow(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = NuvioTheme.spacing.xs), compact = true) {
            AddRowTab.entries.forEach { one ->
                NuvioTab(
                    stringResource(one.title), one == tab, onClick = { open(one) }, compact = true,
                    modifier = Modifier.onFocusChanged { if (it.isFocused) open(one) }.then(if (one == tab) Modifier.focusRequester(first) else Modifier)
                )
            }
        }
    }
    if (full) Text(stringResource(R.string.add_row_full), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
    Box(Modifier.fillMaxSize()) {
        val adding = models.adding
        when (tab) {
            AddRowTab.FOR_YOU -> AddForYou(adding, models.slices, order, edit)
            AddRowTab.DISCOVER -> AddDiscoverRows(adding, models.slices)
            AddRowTab.PUBLIC_LISTS -> AddPublicLists(adding, toTab)
            AddRowTab.COLLECTIONS -> AddCollections(adding, order, edit, models.packs, toTab)
            AddRowTab.ADDONS -> AddAddonRows(order, edit)
            AddRowTab.LIVE_SPORTS -> AddOwnRows(HomeRowSection.LIVE_SPORTS, models.setup)
            AddRowTab.ON_DEMAND -> AddOwnRows(HomeRowSection.ON_DEMAND, models.setup)
            AddRowTab.NUTUBE_MUSIC -> AddOwnRows(HomeRowSection.NUTUBE_MUSIC, models.setup)
            AddRowTab.OWN -> AddOwnFilters(adding)
        }
    }
}
