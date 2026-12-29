package com.nuvio.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R

private enum class InfoPage { TMDB, MDBLIST }

/** Settings → Sources → Info & Ratings: where titles' details, artwork and ratings come from. */
@Composable
internal fun InfoRatingsSettingsContent(
    initialFocusRequester: FocusRequester?,
    essentialMode: Boolean,
    layoutViewModel: LayoutSettingsViewModel = hiltViewModel()
) {
    val layoutState by layoutViewModel.uiState.collectAsStateWithLifecycle()
    var page by remember { mutableStateOf<InfoPage?>(null) }
    var cameFrom by remember { mutableStateOf<InfoPage?>(null) }
    val pageFocus = remember { FocusRequester() }
    val returnFocus = remember { FocusRequester() }

    BackHandler(enabled = page != null) { page = null }
    LaunchedEffect(page) {
        when {
            page != null -> runCatching { pageFocus.requestFocus() }
            cameFrom != null -> runCatching { returnFocus.requestFocus() }
        }
    }

    when (page) {
        InfoPage.TMDB -> TmdbSettingsContent(initialFocusRequester = pageFocus)
        InfoPage.MDBLIST -> MDBListSettingsContent(initialFocusRequester = pageFocus)
        null -> Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            fun open(target: InfoPage) {
                cameFrom = target
                page = target
            }
            fun returnTo(target: InfoPage) = if (cameFrom == target) Modifier.focusRequester(returnFocus) else Modifier

            SettingsDetailHeader(
                title = stringResource(R.string.settings_info_ratings),
                subtitle = stringResource(R.string.settings_info_ratings_subtitle)
            )
            SettingsGroupCard(modifier = Modifier.fillMaxWidth()) {
                SettingsActionRow(
                    title = stringResource(R.string.settings_info_tmdb),
                    subtitle = stringResource(R.string.settings_tmdb_subtitle),
                    leadingRawIconRes = R.raw.mdblist_tmdb,
                    onClick = { open(InfoPage.TMDB) },
                    modifier = returnTo(InfoPage.TMDB)
                        .then(if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier)
                )
                SettingsActionRow(
                    title = stringResource(R.string.settings_info_mdblist),
                    subtitle = stringResource(R.string.settings_mdblist_subtitle),
                    leadingRawIconRes = R.raw.mdblist_logo,
                    onClick = { open(InfoPage.MDBLIST) },
                    modifier = returnTo(InfoPage.MDBLIST)
                )
                if (!essentialMode) {
                    SettingsToggleRow(
                        title = stringResource(R.string.layout_prefer_external_meta),
                        subtitle = stringResource(R.string.layout_prefer_external_meta_sub),
                        checked = layoutState.preferExternalMetaAddonDetail,
                        onToggle = {
                            layoutViewModel.onEvent(
                                LayoutSettingsEvent.SetPreferExternalMetaAddonDetail(!layoutState.preferExternalMetaAddonDetail)
                            )
                        }
                    )
                }
            }
        }
    }
}
