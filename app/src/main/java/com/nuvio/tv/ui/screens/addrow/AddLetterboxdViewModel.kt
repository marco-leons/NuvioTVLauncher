package com.nuvio.tv.ui.screens.addrow

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.homerows.HOME_ROW_FILMS_MAX
import com.nuvio.tv.core.homerows.HOME_ROW_NAME_LIMIT
import com.nuvio.tv.core.homerows.HomeListCatalogProvider
import com.nuvio.tv.core.homerows.HomeListKind
import com.nuvio.tv.core.homerows.HomeListRow
import com.nuvio.tv.core.homerows.PublicListCard
import com.nuvio.tv.core.letterboxd.LetterboxdFilms
import com.nuvio.tv.core.letterboxd.LetterboxdList
import com.nuvio.tv.core.letterboxd.LetterboxdUploadServer
import com.nuvio.tv.core.letterboxd.letterboxdName
import com.nuvio.tv.core.letterboxd.readLetterboxdExport
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.util.readAppLogoBytes
import com.nuvio.tv.core.util.withAppLocale
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TYPING_MS = 800L

/** The code to scan, or why there is none. */
data class LetterboxdUpload(val code: Bitmap? = null, val address: String? = null, val problem: String? = null)

/** A list from a file. Its films are looked up when it is picked: [done] of them so far, and then [row] is what goes on Home. */
data class LetterboxdFileList(
    val list: LetterboxdList, val title: String, val row: HomeListRow? = null, val done: Int? = null, val failed: Boolean = false
) {
    val count: Int get() = list.films.size.coerceAtMost(HOME_ROW_FILMS_MAX)
}

/** Add Row › Letterboxd: a profile's diary, and the lists in the file somebody exported. */
@HiltViewModel
class AddLetterboxdViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalog: HomeListCatalogProvider,
    private val films: LetterboxdFilms
) : ViewModel() {
    private val _profile = MutableStateFlow(AddRowCards(loading = false))
    val profile: StateFlow<AddRowCards> = _profile.asStateFlow()
    private val _lists = MutableStateFlow<List<LetterboxdFileList>>(emptyList())
    val lists: StateFlow<List<LetterboxdFileList>> = _lists.asStateFlow()
    private val _upload = MutableStateFlow<LetterboxdUpload?>(null)

    /** Null: the page isn't open. */
    val upload: StateFlow<LetterboxdUpload?> = _upload.asStateFlow()

    private var finding: Job? = null
    private var matching: Job? = null
    private var server: LetterboxdUploadServer? = null
    private val logo by lazy { context.readAppLogoBytes() }

    fun find(query: String, now: Boolean = false) {
        finding?.cancel()
        val name = letterboxdName(query)
        _profile.value = AddRowCards(query, loading = name != null)
        if (name == null) return
        finding = viewModelScope.launch {
            if (!now) delay(TYPING_MS)
            _profile.value = try {
                val row = HomeListRow(
                    name = context.withAppLocale().getString(R.string.letterboxd_watched_by, name), kind = HomeListKind.LETTERBOXD, owner = name
                )
                val items = catalog.load(row).items
                val cards = if (items.isEmpty()) emptyList() else listOf(PublicListCard(row, "Letterboxd", items.mapNotNull { it.poster }))
                AddRowCards(query, cards, loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No such profile is an answer; anything else is worth trying again.
                val gone = (e as? com.nuvio.tv.core.today.TodayHttp.Refused)?.code == 404
                AddRowCards(query, loading = false, failed = !gone)
            }
        }
    }

    /** Looks the films of [list] up and hands [onRow] the row they make; at once when that was done before. One list at a time. */
    fun pick(list: LetterboxdFileList, onRow: (HomeListRow) -> Unit) {
        list.row?.let { return onRow(it) }
        if (matching?.isActive == true) return
        matching = viewModelScope.launch {
            change(list) { it.copy(done = 0, failed = false) }
            try {
                val ids = films.find(list.list.films) { done -> change(list) { it.copy(done = done) } }
                val row = HomeListRow(name = list.title.take(HOME_ROW_NAME_LIMIT), kind = HomeListKind.FILMS, films = ids).takeIf { ids.isNotEmpty() }
                change(list) { it.copy(row = row, done = null, failed = row == null) }
                row?.let(onRow)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                change(list) { it.copy(done = null, failed = true) }
            }
        }
    }

    private fun change(list: LetterboxdFileList, to: (LetterboxdFileList) -> LetterboxdFileList) =
        _lists.update { all -> all.map { if (it.list === list.list) to(it) else it } }

    fun openUpload() {
        closeUpload()
        val words = context.withAppLocale()
        val ip = DeviceIpAddress.get(context)
        val started = ip?.let { LetterboxdUploadServer.start(context, ::sent) { logo } }
        server = started
        _upload.value = when {
            ip == null -> LetterboxdUpload(problem = words.getString(R.string.error_network_required))
            started == null -> LetterboxdUpload(problem = words.getString(R.string.error_server_ports_unavailable))
            else -> "http://$ip:${started.listeningPort}".let { LetterboxdUpload(QrCodeGenerator.generate(it, 512), it) }
        }
    }

    fun closeUpload() {
        server?.stop()
        server = null
        _upload.value = null
    }

    /** On the server's own thread. The page closes as soon as a file was good, as the lists stand under it. */
    private fun sent(name: String, bytes: ByteArray): Int {
        val words = context.withAppLocale()
        val found = readLetterboxdExport(name, bytes).map { LetterboxdFileList(it, it.name ?: words.getString(it.kind.title)) }
        if (found.isEmpty()) return 0
        viewModelScope.launch {
            matching?.cancel()
            _lists.value = found
            delay(ANSWER_MS) // The phone still has to hear that it went well
            closeUpload()
        }
        return found.size
    }

    override fun onCleared() = closeUpload()

    private companion object {
        const val ANSWER_MS = 700L

        val LetterboxdList.Kind.title: Int
            get() = when (this) {
                LetterboxdList.Kind.WATCHLIST -> R.string.letterboxd_watchlist
                LetterboxdList.Kind.WATCHED -> R.string.letterboxd_watched
                LetterboxdList.Kind.RATINGS -> R.string.letterboxd_rated
                LetterboxdList.Kind.DIARY -> R.string.letterboxd_diary
                LetterboxdList.Kind.LIKES -> R.string.letterboxd_liked
                LetterboxdList.Kind.LIST -> R.string.letterboxd_lists
            }
    }
}
