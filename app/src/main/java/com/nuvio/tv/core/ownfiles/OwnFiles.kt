package com.nuvio.tv.core.ownfiles

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.nuvio.tv.R
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.livetv.data.TitleMatchFixes
import com.nuvio.tv.livetv.record.SmbFolder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** My Files in Library: your own films and shows from a network folder or a drive. */
val OWN_FILES = ExperimentalSwitch("own_files", R.string.own_files, R.string.own_files_sub)

/** What My Files is doing: [reading] the folders, or [looking] titles up. [problems] say which folders couldn't be read, and why. */
data class OwnFilesStatus(val reading: Boolean = false, val looking: Boolean = false, val problems: List<String> = emptyList()) {
    val busy: Boolean get() = reading || looking
}

/**
 * Finds the films and shows in the [OwnFolders] and looks up what each one is. It only works while My Files is opened,
 * a folder is added or Refresh is pressed: nothing runs in the background.
 */
@Singleton
class OwnFiles @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val fixes: TitleMatchFixes,
    private val tmdb: TmdbService
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file = AtomicFile(File(context.filesDir, "own_files.json"))
    private val json = Json { ignoreUnknownKeys = true }
    private var work: Job? = null

    private val found = MutableStateFlow<OwnIndex?>(null)
    private val doing = MutableStateFlow(OwnFilesStatus())

    /** What was found, or null until it is read from this TV's storage. */
    val index: StateFlow<OwnIndex?> by lazy {
        scope.launch { found.value = runCatching { json.decodeFromString<OwnIndex>(file.readFully().decodeToString()) }.getOrDefault(OwnIndex()) }
        found.asStateFlow()
    }
    val status: StateFlow<OwnFilesStatus> = doing.asStateFlow()

    /** [index] while My Files is on. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val shown: Flow<OwnIndex?> = OWN_FILES.on(context).flatMapLatest { on -> if (on) index else flowOf(null) }

    /** What was found, when My Files is on. */
    suspend fun current(): OwnIndex? = if (OWN_FILES.on(context).value) index.first { it != null } else null

    /** Reads the folders again. Without [now] only when that was more than an hour ago. */
    @Synchronized
    fun refresh(now: Boolean) {
        if (work?.isActive == true) if (now) work?.cancel() else return
        val before = work
        work = scope.launch {
            before?.join()
            val old = index.first { it != null } ?: return@launch
            try {
                if (now || System.currentTimeMillis() - old.readAt !in 0..STALE_MS) readFolders()
                lookUp(again = now)
            } finally {
                doing.update { it.copy(reading = false, looking = false) }
            }
        }
    }

    private suspend fun readFolders() {
        doing.value = OwnFilesStatus(reading = true)
        val folders = OwnFolders.all(context).value
        val read = coroutineScope {
            folders.map { folder -> async { folder to runCatching { read(folder) } } }.awaitAll()
        }
        read.forEach { (_, result) -> (result.exceptionOrNull() as? CancellationException)?.let { throw it } }
        doing.update { it.copy(problems = read.mapNotNull { (folder, result) -> result.exceptionOrNull()?.let { e -> problem(folder, e) } }) }
        save { old ->
            // A computer that is asleep keeps its films on the page.
            val files = read.flatMap { (folder, result) -> result.getOrElse { old.files.filter { it.folder == folder.id } } }
            old.copy(files = files, readAt = System.currentTimeMillis())
        }
    }

    private fun read(folder: OwnFolder): List<OwnFile> {
        val place = OwnFolders.open(context, folder) ?: throw DriveMissing()
        return readFolder(folder.id, place::list)
    }

    private class DriveMissing : Exception()

    private fun problem(folder: OwnFolder, e: Throwable): String {
        Log.w(TAG, "A folder couldn't be read: ${e.javaClass.simpleName}")
        val texts = context.withAppLocale()
        val why = if (folder.network != null && e !is DriveMissing) SmbFolder.describe(texts, e, folder.network, reading = true) else texts.getString(R.string.own_files_no_drive)
        return "${folder.label(context)}: $why"
    }

    /** Looks up the titles not known yet, and with [again] the ones that weren't found before. */
    private suspend fun lookUp(again: Boolean) {
        val now = found.value ?: return
        val names = now.files.map { it.name }.distinctBy { it.key }
            .filter { name -> now.matches[name.key].let { it == null || (again && it.title == null) } }
        if (names.isEmpty()) return
        doing.update { it.copy(reading = false, looking = true) }
        names.chunked(AT_ONCE).forEach { some ->
            val matches = coroutineScope {
                some.map { name ->
                    async {
                        try { name.key to OwnMatch(find(name)) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                            Log.w(TAG, "A title couldn't be looked up: ${e.javaClass.simpleName}")
                            null
                        }
                    }
                }.awaitAll()
            }
            save { it.copy(matches = it.matches + matches.filterNotNull().filter { (key, _) -> it.matches[key]?.picked != true }) }
            // No connection: the rest is for next time.
            if (matches.all { it == null }) return
        }
    }

    private suspend fun find(name: OwnName): OwnTitle? {
        val found = name.year?.let { bestMatch(name, fixes.search(name.title, name.series, it)) }
            ?: bestMatch(name, fixes.search(name.title, name.series, null))
        return found?.let { titleOf(it) }
    }

    private suspend fun titleOf(c: TitleMatchFixes.Candidate) =
        OwnTitle(c.tmdbId, c.series, c.name, c.year, tmdb.tmdbToImdb(c.tmdbId, if (c.series) "tv" else "movie"), c.poster, c.backdrop)

    /** Fix Match: [item] is what you picked, or with null whatever is found for it by itself. */
    suspend fun fix(item: OwnItem, picked: TitleMatchFixes.Candidate?) {
        val match = picked?.let { OwnMatch(titleOf(it), picked = true) }
        save { index -> index.copy(matches = if (match == null) index.matches - item.keys else index.matches + item.keys.associateWith { match }) }
        if (match == null) refresh(now = false)
    }

    /** A folder was removed: so are its files. */
    fun forget(folder: OwnFolder) {
        scope.launch { index.first { it != null }; save { index -> index.copy(files = index.files.filterNot { it.folder == folder.id }) } }
    }

    @Synchronized
    private fun save(change: (OwnIndex) -> OwnIndex) {
        val new = change(found.value ?: return)
        // What's known of files that are gone isn't kept, unless you picked it.
        val keys = new.files.mapTo(HashSet()) { it.name.key }
        val index = new.copy(matches = new.matches.filter { (key, match) -> key in keys || match.picked })
        found.value = index
        val out = runCatching { file.startWrite() }.getOrNull() ?: return
        try {
            out.write(json.encodeToString(OwnIndex.serializer(), index).toByteArray())
            file.finishWrite(out)
        } catch (e: java.io.IOException) {
            file.failWrite(out)
            Log.w(TAG, String.format(Locale.ROOT, "%d files couldn't be saved", index.files.size))
        }
    }

    private companion object {
        const val TAG = "OwnFiles"
        const val STALE_MS = 60 * 60 * 1000L
        const val AT_ONCE = 4
    }
}
