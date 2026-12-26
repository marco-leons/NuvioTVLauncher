package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Titles already watched are darker on Home's rows. */
val DIM_WATCHED = ExperimentalSwitch("home_dim_watched", R.string.home_dim_watched, R.string.home_dim_watched_sub)

/** Titles already watched are left out of Home's rows. */
val HIDE_WATCHED = ExperimentalSwitch("home_hide_watched", R.string.home_hide_watched, R.string.home_hide_watched_sub)

/** Whether the cards here darken what is watched ([DIM_WATCHED]): only Home's do. */
internal val LocalDimWatched = compositionLocalOf { false }

@Composable
internal fun rememberDimWatched(): Boolean {
    val context = LocalContext.current
    return remember { DIM_WATCHED.on(context) }.collectAsState().value
}

/** The shade over a watched title's card on Home; it lifts while the card has the highlight. */
@Composable
internal fun BoxScope.WatchedShade(focused: Boolean) {
    if (LocalDimWatched.current && !focused) Box(Modifier.matchParentSize().background(NuvioTheme.colors.Background.copy(alpha = 0.6f)))
}

/** The row without the titles that are watched, by [homeItemStatusKey]. */
internal fun CatalogRow.withoutWatched(watched: Map<String, Boolean>): CatalogRow =
    items.filterNot { watched[homeItemStatusKey(it.id, it.apiType)] == true }.let { if (it.size == items.size) this else copy(items = it) }

/** Draws Home's rows again when [HIDE_WATCHED] is turned on or off, or something is watched while it is on. */
internal fun HomeViewModel.observeHideWatched() {
    viewModelScope.launch {
        combine(HIDE_WATCHED.on(appContext), uiState.map { it.movieWatchedStatus }.distinctUntilChanged()) { on, status ->
            if (on) status.filterValues { it }.keys else null
        }.distinctUntilChanged().drop(1).collect { scheduleUpdateCatalogRows() }
    }
}
