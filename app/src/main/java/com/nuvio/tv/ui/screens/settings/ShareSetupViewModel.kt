package com.nuvio.tv.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.setupshare.SetupCode
import com.nuvio.tv.core.setupshare.SetupPart
import com.nuvio.tv.core.setupshare.SetupShareStore
import com.nuvio.tv.core.setupshare.SharedSetup
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** What the last step of sharing or loading a setup came to. */
internal enum class ShareSetupMessage { NOT_A_CODE, FAILED, LOADED, UNDONE }

/** A code that was read, and what the person should know before using it. */
internal data class ReceivedSetup(val setup: SharedSetup, val missingAddons: List<String>, val rowsBlocked: Boolean)

@HiltViewModel
internal class ShareSetupViewModel @Inject constructor(private val store: SetupShareStore) : ViewModel() {
    private val _mine = MutableStateFlow<SharedSetup?>(null)
    /** This profile's setup, ready to choose from. */
    val mine = _mine.asStateFlow()
    private val _received = MutableStateFlow<ReceivedSetup?>(null)
    val received = _received.asStateFlow()
    private val _message = MutableStateFlow<ShareSetupMessage?>(null)
    val message = _message.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _canUndo = MutableStateFlow(false)
    val canUndo = _canUndo.asStateFlow()

    init { refresh() }

    fun refresh() { viewModelScope.launch(Dispatchers.IO) { _canUndo.value = store.canUndo() } }

    fun collect() = step { _mine.value = store.collect() }

    fun code(parts: Set<SetupPart>, leftOutRows: Set<Int>): String? {
        val setup = _mine.value ?: return null
        return SetupCode.encode(setup.copy(rows = setup.rows.filterIndexed { i, _ -> i !in leftOutRows }).only(parts))
    }

    fun read(text: String) = step {
        val setup = withContext(Dispatchers.Default) { SetupCode.decode(text) }?.takeIf { it.parts.isNotEmpty() }
        if (setup == null) _message.value = ShareSetupMessage.NOT_A_CODE
        else _received.value = ReceivedSetup(setup, store.missingAddons(setup), store.followsMainRows())
    }

    fun load(parts: Set<SetupPart>) {
        val setup = _received.value?.setup ?: return
        _received.value = null
        step {
            store.apply(setup.only(parts))
            _message.value = ShareSetupMessage.LOADED
        }
    }

    fun undo() = step {
        store.undo()
        _message.value = ShareSetupMessage.UNDONE
    }

    /** Before a new step: what the last one came to no longer counts. */
    fun clearMessage() { _message.value = null }

    fun close() { _mine.value = null; _received.value = null }

    private fun step(action: suspend () -> Unit) {
        if (!_busy.compareAndSet(expect = false, update = true)) return
        _message.value = null
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _message.value = ShareSetupMessage.FAILED
            } finally {
                _canUndo.value = withContext(Dispatchers.IO) { store.canUndo() }
                _busy.value = false
            }
        }
    }
}
