package com.nuvio.tv.core.appstore

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.nuvio.tv.updater.ApkDownloader
import com.nuvio.tv.updater.ApkInstaller
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Downloads an app, checks it, and hands it to Android, which asks the user. */
@Singleton
class StoreInstaller @Inject constructor(@ApplicationContext private val context: Context, private val downloader: ApkDownloader) {

    fun allowed(): Boolean = ApkInstaller.canRequestPackageInstalls(context)

    fun askPermission(): Boolean = runCatching { context.startActivity(checkNotNull(ApkInstaller.buildUnknownSourcesSettingsIntent(context))) }.isSuccess

    /** [check] looks at the downloaded app before it is installed, and says what is wrong with it. */
    internal suspend fun install(file: StoreFile, check: (InstalledPackage) -> StoreProblem?, onProgress: (StoreWork) -> Unit): StoreInstallResult = withContext(Dispatchers.IO) {
        if (!allowed()) return@withContext StoreInstallResult(problem = StoreProblem.NOT_ALLOWED)
        val folder = File(context.cacheDir, "app_store").apply { deleteRecursively(); mkdirs() }
        val apk = File(folder, "app.apk")
        try {
            onProgress(StoreWork.Downloading(null))
            downloader.download(file.url, apk, file.sha256) { done, total ->
                onProgress(StoreWork.Downloading((total ?: file.size.takeIf { it > 0 })?.let { (done * 100 / it).toInt().coerceIn(0, 100) }))
            }.onFailure { return@withContext StoreInstallResult(problem = StoreProblem.DOWNLOAD) }
            onProgress(StoreWork.Installing)
            val app = InstalledPackages.inFile(context, apk.path) ?: return@withContext StoreInstallResult(problem = StoreProblem.DAMAGED)
            check(app)?.let { return@withContext StoreInstallResult(problem = it) }
            when (commit(apk, app.packageName)) {
                PackageInstaller.STATUS_SUCCESS -> StoreInstallResult(installed = app.packageName)
                null, PackageInstaller.STATUS_FAILURE_ABORTED -> StoreInstallResult()
                PackageInstaller.STATUS_FAILURE_CONFLICT -> StoreInstallResult(problem = StoreProblem.OTHER_MAKER)
                else -> StoreInstallResult(problem = StoreProblem.INSTALL)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("AppStore", "Could not install ${file.url}", e)
            StoreInstallResult(problem = StoreProblem.INSTALL)
        } finally {
            folder.deleteRecursively()
        }
    }

    /** Android's answer (PackageInstaller.STATUS_…); null when the question was left open too long. */
    private suspend fun commit(apk: File, packageName: String): Int? {
        val answer = CompletableDeferred<Int>()
        val session = ApkInstaller.installOther(context, apk, packageName) { id ->
            waiting[id] = answer
            StoreInstallReceiver.intent(context, id)
        }
        return try {
            withTimeoutOrNull(ANSWER_WITHIN_MS) { answer.await() }
                ?: null.also { runCatching { context.packageManager.packageInstaller.abandonSession(session) } }
        } finally {
            waiting.remove(session)
        }
    }

    internal companion object {
        private const val ANSWER_WITHIN_MS = 5 * 60_000L

        /** The installs that wait for Android's answer, by session. */
        val waiting = ConcurrentHashMap<Int, CompletableDeferred<Int>>()
    }
}

/** Android's answers to the installs of [StoreInstaller]; its question to the user is one of them. */
class StoreInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            android.util.Log.i("AppStore", "Install ended with $status: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
            StoreInstaller.waiting[session]?.complete(status)
            return
        }
        val question = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
        // Nobody waits for it any more: Nuvio was closed in between.
        val asked = StoreInstaller.waiting[session] != null && question != null &&
            runCatching { context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!asked) {
            runCatching { context.packageManager.packageInstaller.abandonSession(session) }
            StoreInstaller.waiting[session]?.complete(PackageInstaller.STATUS_FAILURE)
        }
    }

    internal companion object {
        fun intent(context: Context, session: Int): android.content.IntentSender = android.app.PendingIntent.getBroadcast(
            context, session, Intent(context, StoreInstallReceiver::class.java),
            // Android adds its answer to the intent, so it has to stay open to that.
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) android.app.PendingIntent.FLAG_MUTABLE else 0
        ).intentSender
    }
}
