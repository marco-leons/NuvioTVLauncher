package com.nuvio.tv.ui.screens.gaming

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.gaming.retro.RetroActivity
import com.nuvio.tv.core.gaming.retro.RetroGame
import com.nuvio.tv.core.gaming.retro.RetroLibrary
import com.nuvio.tv.core.gaming.retro.RetroSaves
import com.nuvio.tv.livetv.record.DriveFolders
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/** [folder] is null until one is picked. [missing]: it is on a drive that isn't plugged in, or may not be read. [recent] are the games with a place to go on from, the last one first. */
data class RetroShelf(val folder: String? = null, val looking: Boolean = false, val missing: Boolean = false, val games: List<RetroGame> = emptyList(), val recent: List<RetroGame> = emptyList())

@HiltViewModel
class RetroViewModel @Inject constructor(@ApplicationContext private val context: Context) : ViewModel() {
    private val prefs = context.getSharedPreferences("gaming_retro", Context.MODE_PRIVATE)
    private val shown = MutableStateFlow(RetroShelf(folder = prefs.getString(FOLDER, null)))
    val shelf: StateFlow<RetroShelf> = shown
    private var work: Job? = null

    fun choose(folder: String) {
        prefs.edit().putString(FOLDER, folder).apply()
        shown.value = RetroShelf(folder)
        look()
    }

    /** Reads the folder again: games can have been put in it. What was found before stays on the page meanwhile. */
    fun look() {
        val folder = shown.value.folder?.let(DriveFolders::parse) ?: return
        work?.cancel()
        shown.update { it.copy(looking = true) }
        work = viewModelScope.launch {
            val games = runInterruptible(Dispatchers.IO) {
                DriveFolders.dirOf(context, folder)?.takeIf { DriveFolders.hasAccess(context) && it.isDirectory }?.let(RetroLibrary::scan)
            }
            val recent = runInterruptible(Dispatchers.IO) { recent(games.orEmpty()) }
            shown.update { it.copy(looking = false, missing = games == null, games = games.orEmpty(), recent = recent) }
        }
    }

    private fun recent(games: List<RetroGame>): List<RetroGame> {
        val left = RetroActivity.saveFolder(context).listFiles().orEmpty().filter { it.name.endsWith(RetroSaves.LEFT) }.associate { it.name.removeSuffix(RetroSaves.LEFT) to it.lastModified() }
        return games.filter { it.id in left }.sortedByDescending { left[it.id] }.take(MOST_RECENT)
    }

    /** Forgets everything the game has saved. */
    fun forget(game: RetroGame) {
        viewModelScope.launch {
            runInterruptible(Dispatchers.IO) { RetroSaves(RetroActivity.saveFolder(context), game).delete() }
            look()
        }
    }

    private companion object {
        const val FOLDER = "folder"
        const val MOST_RECENT = 20
    }
}
