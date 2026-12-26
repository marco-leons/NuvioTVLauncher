package com.nuvio.tv.core.apps

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/*
 * Folders of apps, for the profile in use: what the Apps row, the Apps page, Quick Settings and Add Row do with them.
 * Taking an app out of a locked folder needs the PIN, so those answer PIN_NEEDED until it is passed along.
 */

/** What a row or page of apps shows: the folders, and the apps in none. */
fun List<InstalledApp>.tiles(): List<InstalledApp> = filter { it.inFolder == null }

/** Makes a folder called [name] in [app]'s place, with that app in it. Its id, or null when [app] is in a locked folder. */
suspend fun InstalledAppsRepository.createFolder(name: String, app: String, pin: String? = null): String? {
    if (AppFolders.isFolder(app) || mayLeave(app, pin) != FolderResult.DONE) return null
    val id = AppFolders.newId()
    val order = allIds().toMutableList()
    val from = AppFolders.of(folders.value, app)?.id
    order.add(order.indexOf(from ?: app).coerceAtLeast(0), id)
    saveOrder(order)
    saveFolders(AppFolders.takeOut(folders.value, app) + AppFolder(id, AppFolders.cleanName(name), listOf(app)))
    return id
}

/** Puts [app] in [folderId], out of the folder it was in. */
suspend fun InstalledAppsRepository.moveToFolder(app: String, folderId: String, pin: String? = null): FolderResult {
    val next = AppFolders.put(folders.value, app, folderId) ?: return FolderResult.NOT_FOUND
    if (next == folders.value) return FolderResult.DONE
    return mayLeave(app, pin).also { if (it == FolderResult.DONE) saveFolders(next) }
}

/** Takes [app] out of its folder; it comes right after it. A folder left empty goes. */
suspend fun InstalledAppsRepository.takeOutOfFolder(app: String, pin: String? = null): FolderResult {
    val folder = AppFolders.of(folders.value, app) ?: return FolderResult.NOT_FOUND
    return mayLeave(app, pin).also { if (it == FolderResult.DONE) setFolderApps(folder.id, folder.apps - app) }
}

/** The order of the apps in [folderId]. */
suspend fun InstalledAppsRepository.setFolderOrder(folderId: String, ids: List<String>) =
    saveFolders(AppFolders.reorder(folders.value, folderId, ids))

/** The Home row's tiles in the order [ids]. Apps hidden from it, or in a folder, keep their places. */
suspend fun InstalledAppsRepository.setHomeOrder(ids: List<String>) = saveOrder(AppFolders.mergeOrder(allIds(), ids))

/**
 * Makes [apps] what is in [folderId]; none removes the folder. Apps that leave it come right after it. Ask for the PIN
 * first when the folder is locked: this doesn't.
 */
internal suspend fun InstalledAppsRepository.setFolderApps(folderId: String, apps: List<String>) {
    val folder = folders.value.firstOrNull { it.id == folderId } ?: return
    val gone = folder.apps - apps.toSet()
    val order = (allIds() - gone.toSet()).toMutableList()
    order.addAll(order.indexOf(folderId) + 1, gone)
    saveOrder(order)
    val others = apps.fold(folders.value) { all, app -> if (app in folder.apps) all else AppFolders.takeOut(all, app) }
    saveFolders(others.map { if (it.id == folderId) it.copy(apps = apps.distinct()) else it }.filter { it.apps.isNotEmpty() })
}

internal fun InstalledAppsRepository.appsIn(folderId: String): List<String> = folders.value.firstOrNull { it.id == folderId }?.apps.orEmpty()

/** The apps that can go in [folderId]: all but those in another folder that is locked. */
internal fun InstalledAppsRepository.choicesFor(folderId: String): Flow<List<InstalledApp>> = apps.map { all ->
    all.filter { it.folder == null && (it.inFolder == null || it.inFolder == folderId || !locks(it.inFolder)) }
}

private suspend fun InstalledAppsRepository.mayLeave(app: String, pin: String?): FolderResult {
    val folder = AppFolders.of(folders.value, app) ?: return FolderResult.DONE
    if (!isLocked(folder.id)) return FolderResult.DONE
    return when {
        pin == null -> FolderResult.PIN_NEEDED
        pinMatches(pin) -> FolderResult.DONE
        else -> FolderResult.WRONG_PIN
    }
}
