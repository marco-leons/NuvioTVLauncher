package com.nuvio.tv.core.appstore

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.nuvio.tv.core.apps.AppGate
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** An update that is ready: [file] over [installed]. */
data class StoreUpdate(val app: StoreApp, val installed: InstalledPackage, val file: StoreFile)

/** What is happening with one app. */
sealed interface StoreWork {
    /** [percent] is null while its size isn't known. */
    data class Downloading(val percent: Int?) : StoreWork
    data object Waiting : StoreWork
    data object Installing : StoreWork
    data class Failed(val why: StoreProblem) : StoreWork
}

enum class StoreProblem { DOWNLOAD, DAMAGED, OTHER_MAKER, WRONG_APP, NOT_ALLOWED, INSTALL }

/**
 * The App Store: every app it knows, the ones on this TV, and their updates. It does nothing until its page is opened.
 * Installing goes on when the page is left.
 */
@Singleton
class AppStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val lists: RepoLists,
    private val github: GitHubApps,
    private val installer: StoreInstaller
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val prefs get() = context.getSharedPreferences("app_store", Context.MODE_PRIVATE)
    private val loading = Mutex()
    private val installing = Mutex()

    private val _apps = MutableStateFlow<List<StoreApp>>(emptyList())
    val apps: StateFlow<List<StoreApp>> = _apps.asStateFlow()

    /** The apps on this TV, by package name. */
    private val _installed = MutableStateFlow<Map<String, InstalledPackage>>(emptyMap())
    val installed: StateFlow<Map<String, InstalledPackage>> = _installed.asStateFlow()

    /** Null until they were looked for. */
    private val _updates = MutableStateFlow<List<StoreUpdate>?>(null)
    val updates: StateFlow<List<StoreUpdate>?> = _updates.asStateFlow()

    private val _work = MutableStateFlow<Map<String, StoreWork>>(emptyMap())
    /** What is happening with an app, by [StoreApp.id]. */
    val work: StateFlow<Map<String, StoreWork>> = _work.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** The names of the lists that couldn't be reached. */
    private val _unreachable = MutableStateFlow<List<String>>(emptyList())
    val unreachable: StateFlow<List<String>> = _unreachable.asStateFlow()

    /** The page is open: shows what is known, then looks for what is new. [now]: the user asked for it. */
    fun open(now: Boolean = false) {
        scope.launch {
            if (!loading.tryLock()) return@launch
            try {
                _refreshing.value = true
                if (_apps.value.isEmpty()) load()
                lookAtInstalled()
                _unreachable.value = lists.refresh(now) { load(); lookAtInstalled() }.map { if (it == RepoSite.FDROID) "F-Droid" else "IzzyOnDroid" }
                findUpdates()
            } finally {
                _refreshing.value = false
                loading.unlock()
            }
        }
    }

    private suspend fun load() {
        val builtIn = withContext(Dispatchers.IO) {
            context.assets.open("app_store/apps.tsv").bufferedReader().useLines { lines -> lines.mapNotNull(StoreCatalog::builtIn).toList() }
        }
        _apps.value = StoreCatalog.merge(builtIn, lists.kept()).filter { context.packageName !in it.packages }
    }

    /** An app was installed, updated or removed. */
    suspend fun lookAtInstalled() = withContext(Dispatchers.IO) {
        val here = context.packageManager.getInstalledPackages(0).map { it.packageName }.toSet()
        val known = _apps.value.flatMap { packagesOf(it) }.filter { it in here }
        _installed.value = known.mapNotNull { InstalledPackages.find(context, it) }.associateBy { it.packageName }
        _updates.update { all -> all?.filter { update -> _installed.value[update.installed.packageName]?.versionCode == update.installed.versionCode } }
    }

    /** [app]'s package names, and the one it turned out to have when it was installed from GitHub. */
    private fun packagesOf(app: StoreApp): List<String> = prefs.getString(REAL_NAME + app.id, null)?.let { app.packages + it } ?: app.packages

    fun installed(app: StoreApp, among: Map<String, InstalledPackage> = installed.value): InstalledPackage? =
        if (among.isEmpty()) null else packagesOf(app).firstNotNullOfOrNull { among[it] }

    private suspend fun findUpdates() {
        val found = mutableListOf<StoreUpdate>()
        for (app in _apps.value) {
            val here = installed(app) ?: continue
            if (!app.open || here.fromPlay) continue
            update(app, here)?.let { found += it }
        }
        _updates.value = found
    }

    private suspend fun update(app: StoreApp, here: InstalledPackage): StoreUpdate? {
        val latest = app.repo?.let { repo -> github.latest(repo)?.let { github.withSigners(repo, it) } }
        return StoreUpdates.toUpdate(here, latest, app.files, prefs.getString(TAG + here.packageName, null))?.let { StoreUpdate(app, here, it) }
    }

    /** What the button on [app]'s page does: the file to install, or the update to the one that is here. Null when there is none. */
    suspend fun fileFor(app: StoreApp): StoreFile? {
        val here = installed(app) ?: return StoreUpdates.toInstall(app.repo?.let { github.latest(it) }, app.files)
        return if (app.open) update(app, here)?.file else null
    }

    suspend fun description(app: StoreApp): String? = lists.description(app)

    /** Whether Android lets Nuvio install apps; [askToInstall] opens the page where the user allows it. */
    fun mayInstall(): Boolean = installer.allowed()
    fun askToInstall(): Boolean = installer.askPermission()

    fun install(app: StoreApp, file: StoreFile) = installAll(listOf(app to file))

    /** One after another: Android asks for each app, and a TV has room for one question at a time. */
    fun installAll(wanted: List<Pair<StoreApp, StoreFile>>) {
        val fresh = wanted.filter { (app, _) -> _work.value[app.id].let { it == null || it is StoreWork.Failed } }
        _work.update { it + fresh.map { (app, _) -> app.id to StoreWork.Waiting } }
        scope.launch {
            installing.withLock {
                for ((app, file) in fresh) {
                    val problem = installNow(app, file)
                    _work.update { if (problem == null) it - app.id else it + (app.id to StoreWork.Failed(problem)) }
                    lookAtInstalled()
                }
            }
        }
    }

    /** What went wrong; null when it is installed, or the user said no. */
    private suspend fun installNow(app: StoreApp, file: StoreFile): StoreProblem? {
        val here = installed(app)
        val result = installer.install(
            file = file,
            check = { new ->
                when {
                    // The lists say which app a file is. A release on GitHub may be the same app under its own name.
                    file.source != StoreSource.GITHUB && new.packageName !in app.packages -> StoreProblem.WRONG_APP
                    here != null && new.packageName != here.packageName -> StoreProblem.WRONG_APP
                    // Any app that is here with this name, also one the store doesn't know as this app.
                    InstalledPackages.find(context, new.packageName)?.let { old -> old.signers.none { it in new.signers } } == true -> StoreProblem.OTHER_MAKER
                    else -> null
                }
            },
            onProgress = { step -> _work.update { it + (app.id to step) } }
        )
        result.installed?.let { new ->
            prefs.edit().apply {
                if (new !in app.packages) putString(REAL_NAME + app.id, new)
                if (file.source == StoreSource.GITHUB) putString(TAG + new, file.versionName) else remove(TAG + new)
            }.apply()
        }
        return result.problem
    }

    fun clearProblem(app: StoreApp) = _work.update { if (it[app.id] is StoreWork.Failed) it - app.id else it }

    /** Opens [packageName]'s page in Google Play. False when this TV has no Google Play. */
    fun openInPlay(packageName: String): Boolean = openPlay(Uri.parse("market://details?id=$packageName"))
    fun searchInPlay(query: String): Boolean = openPlay(Uri.parse("market://search").buildUpon().appendQueryParameter("q", query).appendQueryParameter("c", "apps").build())

    private fun openPlay(address: Uri): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, address).setPackage(PLAY_STORE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (AppGate.holds(context, PLAY_STORE) { openPlay(address) }) return true
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    private companion object {
        /** Before an app's id: the package name its release on GitHub turned out to have. */
        const val REAL_NAME = "package_"
        /** Before a package name: the release on GitHub it was installed from. */
        const val TAG = "tag_"
    }
}

/** How [StoreInstaller] ended: the package that is installed now, or what went wrong; neither when the user said no. */
class StoreInstallResult(val installed: String? = null, val problem: StoreProblem? = null)
