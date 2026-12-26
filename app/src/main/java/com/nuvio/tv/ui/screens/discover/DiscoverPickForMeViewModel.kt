package com.nuvio.tv.ui.screens.discover

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.discover.DiscoverListPick
import com.nuvio.tv.core.discover.DiscoverListPicker
import com.nuvio.tv.core.discover.DiscoverListSearch
import com.nuvio.tv.core.discover.DiscoverMood
import com.nuvio.tv.core.discover.DiscoverPickDetail
import com.nuvio.tv.core.discover.DiscoverPicksFinder
import com.nuvio.tv.core.discover.DiscoverSpareTime
import com.nuvio.tv.domain.model.DiscoverPick
import com.nuvio.tv.domain.model.LibraryEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TAG = "DiscoverPickForMe"
private const val PICK_HERO_SETTLE_MS = 250L

enum class DiscoverPickStep { TIME, MOOD, PICKS }

enum class DiscoverPickProblem { NOTHING_FITS, EMPTY_LISTS, NO_ANSWER }

data class DiscoverPickForMeState(
    val step: DiscoverPickStep = DiscoverPickStep.TIME,
    val time: DiscoverSpareTime? = null,
    val mood: DiscoverMood? = null,
    /** Null is also an answer to the mood question: anything will do. */
    val moodChosen: Boolean = false,
    val loading: Boolean = false,
    val problem: DiscoverPickProblem? = null,
    val picks: List<DiscoverListPick> = emptyList(),
    val more: Boolean = false,
    /** Goes up with each new three, so focus starts at the first of them. */
    val turn: Int = 0,
    val focused: String? = null,
    val details: Map<String, DiscoverPickDetail> = emptyMap(),
    val logos: Map<String, String?> = emptyMap()
) {
    val focusedPick: DiscoverPick? get() = (picks.firstOrNull { it.pick.key == focused } ?: picks.firstOrNull())?.pick
}

@HiltViewModel
class DiscoverPickForMeViewModel @Inject constructor(
    private val picker: DiscoverListPicker,
    private val finder: DiscoverPicksFinder
) : ViewModel() {
    private val _state = MutableStateFlow(DiscoverPickForMeState())
    val state: StateFlow<DiscoverPickForMeState> = _state.asStateFlow()
    private var search: DiscoverListSearch<LibraryEntry>? = null
    private var searchJob: Job? = null
    private var heroJob: Job? = null
    private var family = false
    private var kids = false

    fun setFamily(family: Boolean, kids: Boolean) {
        this.family = family
        this.kids = kids
    }

    fun pressTime(time: DiscoverSpareTime) = _state.update { it.copy(step = DiscoverPickStep.MOOD, time = time, problem = null) }

    fun pressMood(mood: DiscoverMood?) {
        val time = _state.value.time ?: return
        _state.update { it.copy(mood = mood, moodChosen = true, loading = true, problem = null) }
        find {
            search = picker.search(time, mood, family || kids)
            search
        }
    }

    fun threeMore() {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        find { search }
    }

    private fun find(from: suspend () -> DiscoverListSearch<LibraryEntry>?) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            try {
                val now = from()
                val next = now?.next().orEmpty()
                _state.update { old ->
                    when {
                        next.isNotEmpty() -> old.copy(step = DiscoverPickStep.PICKS, picks = next, more = now?.hasMore == true, turn = old.turn + 1, focused = null, loading = false)
                        // Nothing further fits: the last three stay.
                        old.step == DiscoverPickStep.PICKS -> old.copy(more = false, loading = false)
                        now == null -> old.copy(problem = DiscoverPickProblem.EMPTY_LISTS, loading = false)
                        else -> old.copy(problem = if (now.failed) DiscoverPickProblem.NO_ANSWER else DiscoverPickProblem.NOTHING_FITS, loading = false)
                    }
                }
                _state.value.focusedPick?.let { showHero(it) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "No picks: ${error.javaClass.simpleName}")
                _state.update { it.copy(loading = false, problem = DiscoverPickProblem.NO_ANSWER.takeIf { _ -> it.step == DiscoverPickStep.MOOD }) }
            }
        }
    }

    /** One step back. False on the first question, where Back leaves the page. */
    fun back(): Boolean {
        val step = _state.value.step
        if (step == DiscoverPickStep.TIME) return false
        searchJob?.cancel()
        heroJob?.cancel()
        _state.update {
            it.copy(
                step = if (step == DiscoverPickStep.PICKS) DiscoverPickStep.MOOD else DiscoverPickStep.TIME,
                loading = false, problem = null, picks = emptyList(), focused = null
            )
        }
        return true
    }

    fun focusPick(pick: DiscoverPick) {
        if (_state.value.focusedPick?.key == pick.key) return
        heroJob?.cancel()
        _state.update { it.copy(focused = pick.key) }
        heroJob = viewModelScope.launch {
            delay(PICK_HERO_SETTLE_MS)
            showHero(pick)
        }
    }

    private suspend fun showHero(pick: DiscoverPick) {
        val key = pick.key
        val now = _state.value
        if (key !in now.details) finder.detail(pick, family || kids)?.let { found -> _state.update { it.copy(details = it.details + (key to found)) } }
        if (key !in now.logos) {
            val logo = finder.logo(pick)
            _state.update { it.copy(logos = it.logos + (key to logo)) }
        }
    }
}
