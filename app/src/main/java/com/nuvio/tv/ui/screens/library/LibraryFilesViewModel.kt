package com.nuvio.tv.ui.screens.library

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.ownfiles.OWN_FILES
import com.nuvio.tv.core.ownfiles.OwnFile
import com.nuvio.tv.core.ownfiles.OwnFileStreams
import com.nuvio.tv.core.ownfiles.OwnFiles
import com.nuvio.tv.core.ownfiles.OwnFilesStatus
import com.nuvio.tv.core.ownfiles.OwnItem
import com.nuvio.tv.core.ratinglimit.RatedTitle
import com.nuvio.tv.core.ratinglimit.withinAgeLimit
import com.nuvio.tv.livetv.data.TitleMatchFixes
import com.nuvio.tv.livetv.ondemand.VodDownloadPlay
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The pop-up open over My Files. */
sealed interface LibraryFilesDialog {
    data object Folders : LibraryFilesDialog
    data class Menu(val item: OwnItem) : LibraryFilesDialog
    data class Files(val item: OwnItem) : LibraryFilesDialog
    data class Fix(val item: OwnItem) : LibraryFilesDialog
}

/** Library's My Files tab. */
@HiltViewModel
class LibraryFilesViewModel @Inject constructor(
    private val files: OwnFiles,
    private val fixes: TitleMatchFixes,
    @param:ApplicationContext private val context: Context
) : ViewModel() {
    val on: StateFlow<Boolean> = OWN_FILES.on(context)
    val status: StateFlow<OwnFilesStatus> = files.status

    /** What the profile in use may see; null until it is known. A file nobody could name isn't shown to a limited profile. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val items: StateFlow<List<OwnItem>?> = files.shown.mapLatest { index ->
        index?.items()?.withinAgeLimit(context) { item -> item.toPreview().let { RatedTitle(it.id, it.apiType, it.imdbId, null) } }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val mutableDialog = MutableStateFlow<LibraryFilesDialog?>(null)
    val dialog: StateFlow<LibraryFilesDialog?> = mutableDialog.asStateFlow()
    private val mutableMessage = MutableStateFlow<Int?>(null)
    /** Why the last file didn't play, for a few seconds. */
    val message: StateFlow<Int?> = mutableMessage.asStateFlow()

    fun refresh(now: Boolean) = files.refresh(now)
    fun show(dialog: LibraryFilesDialog?) { mutableDialog.value = dialog }
    fun showFolders() = show(LibraryFilesDialog.Folders)
    fun showMenu(item: OwnItem) = show(LibraryFilesDialog.Menu(item))

    /** Plays [item], or asks which of its files to play. */
    fun open(item: OwnItem, onPlay: (VodDownloadPlay) -> Unit) {
        val only = item.files.singleOrNull() ?: return show(LibraryFilesDialog.Files(item))
        play(item, only, onPlay)
    }

    fun play(item: OwnItem, file: OwnFile, onPlay: (VodDownloadPlay) -> Unit) {
        show(null)
        viewModelScope.launch {
            val play = OwnFileStreams.play(context, file, item.title)
            if (play != null) onPlay(play) else say(R.string.own_files_unreachable)
        }
    }

    private suspend fun say(@StringRes text: Int) {
        mutableMessage.value = text
        delay(5_000)
        mutableMessage.value = null
    }

    suspend fun search(text: String, series: Boolean?, year: Int?) = fixes.search(text, series, year)

    fun fix(item: OwnItem, picked: TitleMatchFixes.Candidate?) {
        show(null)
        viewModelScope.launch {
            try { files.fix(item, picked) } catch (e: CancellationException) { throw e } catch (_: Exception) { say(R.string.error_generic) }
        }
    }
}
