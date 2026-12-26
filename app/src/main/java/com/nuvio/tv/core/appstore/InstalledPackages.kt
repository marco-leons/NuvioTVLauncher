package com.nuvio.tv.core.appstore

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat

internal const val PLAY_STORE = "com.android.vending"

/** An app that is on this TV. */
data class InstalledPackage(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val signers: Set<String>,
    /** Google Play put it here, so Google Play updates it. */
    val fromPlay: Boolean
)

/** The apps on this TV and the APK files in its storage, with who signed them. */
internal object InstalledPackages {
    @Suppress("DEPRECATION")
    private val SIGNATURES = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    fun find(context: Context, packageName: String): InstalledPackage? =
        runCatching { context.packageManager.getPackageInfo(packageName, SIGNATURES) }.getOrNull()?.let { of(it, installer(context, packageName) == PLAY_STORE) }

    /** The app in the APK file [path]; null when it isn't one. */
    fun inFile(context: Context, path: String): InstalledPackage? =
        context.packageManager.getPackageArchiveInfo(path, SIGNATURES)?.let { of(it, fromPlay = false) }

    private fun installer(context: Context, packageName: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 30) context.packageManager.getInstallSourceInfo(packageName).installingPackageName
        else @Suppress("DEPRECATION") context.packageManager.getInstallerPackageName(packageName)
    }.getOrNull()

    private fun of(info: PackageInfo, fromPlay: Boolean) = InstalledPackage(
        info.packageName, info.versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(info),
        signatures(info).map { it.toByteArray().sha256() }.toSet(), fromPlay
    )

    private fun signatures(info: PackageInfo): List<Signature> =
        if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.let { (if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory) }.orEmpty().toList()
        else @Suppress("DEPRECATION") info.signatures.orEmpty().toList()
}

/** Which file is an update, and which is the one to install. */
internal object StoreUpdates {
    private val NUMBERS = Regex("\\d+(?:\\.\\d+)*")

    /** The file to put on a TV without the app: the maker's own from GitHub, else the best of the lists. */
    fun toInstall(github: StoreFile?, listed: List<StoreFile>): StoreFile? =
        github ?: listed.minWithOrNull(compareBy<StoreFile> { it.source }.thenByDescending { it.versionCode })

    /**
     * The file that updates [installed]: signed by the same maker, and newer. From GitHub when it has one, else from the
     * lists. [tag] is the release on GitHub it was installed from, when that was done here.
     */
    fun toUpdate(installed: InstalledPackage, github: StoreFile?, listed: List<StoreFile>, tag: String?): StoreFile? {
        if (installed.fromPlay) return null
        fun StoreFile.sameMaker() = signers.any { it in installed.signers }
        if (github != null && github.sameMaker()) return github.takeIf { if (tag != null) it.versionName != tag && !older(it.versionName, tag) else newer(it.versionName, installed.versionName) }
        return listed.filter { it.sameMaker() && (it.versionCode ?: 0) > installed.versionCode }.maxByOrNull { it.versionCode ?: 0 }
    }

    /** Whether version [a] comes after [b], by their numbers: "v1.10-tv" is newer than "1.9.2". Not when either has none. */
    fun newer(a: String, b: String): Boolean = compare(a, b)?.let { it > 0 } ?: false

    private fun older(a: String, b: String): Boolean = compare(a, b)?.let { it < 0 } ?: false

    private fun compare(a: String, b: String): Int? {
        val x = numbers(a) ?: return null
        val y = numbers(b) ?: return null
        for (i in 0 until maxOf(x.size, y.size)) compareValues(x.getOrElse(i) { 0 }, y.getOrElse(i) { 0 }).let { if (it != 0) return it }
        return 0
    }

    private fun numbers(version: String): List<Long>? = NUMBERS.findAll(version).map { it.value }.maxByOrNull { it.count { c -> c == '.' } }?.split('.')?.map { it.toLongOrNull() ?: return null }
}
