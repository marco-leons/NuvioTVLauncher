package com.nuvio.tv.core.appstore

import javax.inject.Inject

/** The Google Play version has no App Store: Google doesn't allow an app there to install others. */
class StoreInstaller @Inject constructor() {
    fun allowed(): Boolean = false
    fun askPermission(): Boolean = false

    @Suppress("UNUSED_PARAMETER")
    internal suspend fun install(file: StoreFile, check: (InstalledPackage) -> StoreProblem?, onProgress: (StoreWork) -> Unit) =
        StoreInstallResult(problem = StoreProblem.NOT_ALLOWED)
}
