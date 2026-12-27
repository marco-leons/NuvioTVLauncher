package com.nuvio.tv.core.apps

import android.content.Context
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.core.profile.ProfileManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The apps and folders locked with the PIN ([AppPin]). A lock counts in every profile, so switching profile doesn't get
 * round it, and a locked folder locks the apps in it wherever else they can be opened. Without a PIN nothing asks, but
 * the locks are remembered.
 */
object AppLocks {
    private const val PREFS = "launcher_app_locks"
    private const val KEY = "locked"

    private val _locked = MutableStateFlow<Set<String>?>(null)
    /** Every locked app, those in locked folders too; null until read. */
    @Volatile private var packages: Set<String>? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** What was locked itself: package names and folder ids. */
    fun get(context: Context): Set<String> =
        _locked.value ?: AppHidden.decode(prefs(context).getString(KEY, null)).also { _locked.value = it }

    fun flow(context: Context): StateFlow<Set<String>?> { get(context); return _locked.asStateFlow() }

    /** Locks or unlocks the app or folder [id]. Ask for the PIN first when unlocking. */
    fun setLocked(context: Context, id: String, locked: Boolean) {
        val now = AppHidden.set(get(context), id, locked)
        prefs(context).edit().putString(KEY, AppHidden.encode(now)).apply()
        _locked.value = now
        packages = null
    }

    /** Whether [id] needs the PIN by itself or through a locked folder of any profile. */
    fun isLocked(context: Context, id: String): Boolean = id in all(context)

    /** Everything that needs the PIN: package names and folder ids, those in locked folders too. */
    fun all(context: Context): Set<String> {
        val own = get(context)
        if (own.isEmpty()) return emptySet()
        return packages ?: withFolders(own, allFolders(context)).also { packages = it }
    }

    /** Folders changed. */
    internal fun foldersChanged() { packages = null }

    /** Settings Sync wrote this from another TV: read it again. */
    fun reload(context: Context) { _locked.value = null; packages = null; get(context) }

    internal fun withFolders(locked: Set<String>, folders: List<AppFolder>): Set<String> =
        locked + folders.filter { it.id in locked }.flatMap { it.apps }

    private fun allFolders(context: Context): List<AppFolder> = (1..ProfileManager.MAX_PROFILES).flatMap { id ->
        AppFolders.decode(
            context.applicationContext.getSharedPreferences(ActiveProfile.prefsName(AppFolders.PREFS, id), Context.MODE_PRIVATE)
                .getString(AppFolders.KEY, null)
        )
    }
}
