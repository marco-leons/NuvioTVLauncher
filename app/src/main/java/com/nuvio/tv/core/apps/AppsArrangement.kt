package com.nuvio.tv.core.apps

import kotlinx.coroutines.flow.first

/** How a profile's apps are laid out: every tile's place, and the folders. */
data class AppsArrangement(val order: List<String>, val folders: List<AppFolder>) {

    /** This one after [added], from another TV: its tiles come first and its folders are new ones here. Apps this TV
     * doesn't have ([installed]) are left out, and apps already in a folder stay there. */
    internal fun plus(added: AppsArrangement, installed: Set<String>, newId: () -> String = AppFolders::newId): AppsArrangement {
        val taken = folders.flatMap { it.apps }.toMutableSet()
        val ids = mutableMapOf<String, String>()
        val more = added.folders.mapNotNull { folder ->
            val apps = folder.apps.filter { it in installed && !AppFolders.isFolder(it) && taken.add(it) }
            if (apps.isEmpty()) null else AppFolder(newId().also { ids[folder.id] = it }, AppFolders.cleanName(folder.name), apps)
        }
        val listed = added.order.mapNotNull { id -> if (AppFolders.isFolder(id)) ids[id] else id.takeIf { it in installed } }
        return AppsArrangement((listed + ids.values + order).distinct(), folders + more)
    }

    /** This one, brought back over [now]. A folder that is locked now ([locked]) stays as it is: undoing must not open it. */
    internal fun over(now: AppsArrangement, locked: (folderId: String) -> Boolean): AppsArrangement {
        val kept = now.folders.filter { locked(it.id) }
        val keptApps = kept.flatMap { it.apps }.toSet()
        val back = folders.filter { folder -> kept.none { it.id == folder.id } }
            .map { it.copy(apps = it.apps - keptApps) }.filter { it.apps.isNotEmpty() }
        return AppsArrangement((order + kept.map { it.id }).distinct(), kept + back)
    }

    internal companion object {
        /** What of [all] may be shown to others: nothing hidden anywhere, and nothing locked. */
        fun toShare(all: List<InstalledApp>, locked: (String) -> Boolean): AppsArrangement {
            val shown = all.filterNot { it.hidden || it.hiddenOnPage || it.hiddenInGear || locked(it.packageName) }.map { it.packageName }.toSet()
            val folders = all.mapNotNull { it.folder }.filter { it.id in shown }
                .map { it.copy(apps = it.apps.filter(shown::contains)) }.filter { it.apps.isNotEmpty() }
            val open = folders.map { it.id }.toSet()
            // An app of a folder that isn't shared isn't either.
            return AppsArrangement(
                all.filter { it.packageName in shown && (it.inFolder == null || it.inFolder in open) && (it.folder == null || it.packageName in open) }
                    .map { it.packageName },
                folders
            )
        }
    }
}

/** The apps' order and folders to give to someone else, without hidden or locked ones. */
suspend fun InstalledAppsRepository.arrangementToShare(): AppsArrangement = AppsArrangement.toShare(apps.first(), this::opensLocked)

/** Lays the apps out as in [added]; see [AppsArrangement.plus]. Take a [snapshot] first to be able to undo it. */
suspend fun InstalledAppsRepository.addArrangement(added: AppsArrangement) {
    val here = apps.first().filter { it.folder == null }.map { it.packageName }.toSet()
    save(snapshot().plus(added, here))
}

/** The order and folders as they are now, for [restore]. */
suspend fun InstalledAppsRepository.snapshot() = AppsArrangement(allIds(), folders.value)

/** Goes back to [before]. Folders locked since stay. */
suspend fun InstalledAppsRepository.restore(before: AppsArrangement) = save(before.over(snapshot(), this::locks))

private fun InstalledAppsRepository.save(arrangement: AppsArrangement) {
    saveOrder(arrangement.order)
    saveFolders(arrangement.folders)
}
