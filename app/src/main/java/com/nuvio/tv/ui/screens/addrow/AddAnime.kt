package com.nuvio.tv.ui.screens.addrow

import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.anime.AniList
import com.nuvio.tv.core.anime.AnimeRow
import com.nuvio.tv.core.homerows.HomeListKind
import com.nuvio.tv.core.homerows.HomeListRow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The covers on Add Row's anime cards. */
@HiltViewModel
class AddAnimeViewModel @Inject constructor(private val aniList: AniList) : ViewModel() {
    private val _covers = MutableStateFlow<Map<AnimeRow, List<String>>>(emptyMap())
    val covers: StateFlow<Map<AnimeRow, List<String>>> = _covers.asStateFlow()

    init {
        // Without them the cards are as good, so nothing is said when AniList doesn't answer.
        viewModelScope.launch {
            try { _covers.value = aniList.covers() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }
}

/** Ready-made rows of anime, from AniList. */
@Composable
internal fun AddAnimeRows(viewModel: AddRowViewModel, anime: AddAnimeViewModel = hiltViewModel()) {
    val covers by anime.covers.collectAsState()
    val added by viewModel.added.collectAsState()
    AddRowGrid {
        items(AnimeRow.entries, key = { it.name }) { one ->
            val title = stringResource(one.title)
            val row = HomeListRow(name = title, kind = HomeListKind.ANIME, owner = one.name)
            AddRowCard(title, "AniList", covers[one].orEmpty(), row.sourceKey in added, onClick = { viewModel.toggle(row) })
        }
    }
}
