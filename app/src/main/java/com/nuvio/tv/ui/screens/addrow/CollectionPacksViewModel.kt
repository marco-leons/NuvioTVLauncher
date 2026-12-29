package com.nuvio.tv.ui.screens.addrow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.homerows.CollectionPack
import com.nuvio.tv.core.homerows.CollectionPacks
import com.nuvio.tv.domain.model.Collection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/** A pack as far as it is read: [collections] is null while it loads or when it [failed]. */
data class PackState(val collections: List<Collection>? = null, val failed: Boolean = false)

/** The shared packs of collections in Add a Row. */
@HiltViewModel
class CollectionPacksViewModel @Inject constructor(private val packs: CollectionPacks) : ViewModel() {
    private val _states = MutableStateFlow<Map<CollectionPack, PackState>>(emptyMap())
    val states: StateFlow<Map<CollectionPack, PackState>> = _states.asStateFlow()

    /** The ids of the collections there are already. */
    val added: StateFlow<Set<String>> = packs.added.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    private val changing = Mutex()

    /** Reads the packs not read yet; one that failed is tried again. */
    fun open() = CollectionPack.entries.filter { _states.value[it].let { state -> state == null || state.failed } }.forEach { pack ->
        _states.update { it + (pack to PackState()) }
        viewModelScope.launch {
            val state = try {
                PackState(packs.load(pack))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PackState(failed = true)
            }
            _states.update { it + (pack to state) }
        }
    }

    fun toggle(collection: Collection) = change { packs.toggle(collection) }

    fun addAll(pack: CollectionPack) = change { packs.add(_states.value[pack]?.collections.orEmpty()) }

    /** One change at a time, so pressing twice adds a collection and takes it off again, not two. */
    private fun change(work: suspend () -> Unit) {
        viewModelScope.launch { changing.withLock { work() } }
    }
}
