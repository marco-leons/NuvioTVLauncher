package com.nuvio.tv.ui.screens.apps

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nuvio.tv.core.launcher.setLauncherContent
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.data.local.ThemeDataStore
import com.nuvio.tv.data.repository.MemberAccessRepository
import com.nuvio.tv.ui.theme.LauncherOverlayTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * An open folder of apps, over whatever is on screen: Home, the Apps page, or another app when it was opened from Quick
 * Settings there. Opened through InstalledAppsRepository.launch, which asks a locked one's PIN first.
 */
@AndroidEntryPoint
class AppFolderActivity : ComponentActivity() {
    @Inject lateinit var themeDataStore: ThemeDataStore
    @Inject lateinit var memberAccessRepository: MemberAccessRepository

    private var folder by mutableStateOf<String?>(null)

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.withAppLocale())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Brought back by Android, not opened: a locked folder must not show without its PIN.
        if (savedInstanceState != null) return finish()
        folder = intent.getStringExtra(EXTRA_FOLDER)
        setLauncherContent(this) {
            LauncherOverlayTheme(themeDataStore, memberAccessRepository) {
                folder?.let { id -> key(id) { AppFolderPanel(id, onDismiss = ::finish) } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        folder = intent.getStringExtra(EXTRA_FOLDER)
    }

    /** An app was opened from it, or Home was pressed: it doesn't wait there open. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    companion object {
        private const val EXTRA_FOLDER = "folder"

        fun open(context: Context, folderId: String): Boolean = runCatching {
            context.applicationContext.startActivity(
                Intent(context, AppFolderActivity::class.java).putExtra(EXTRA_FOLDER, folderId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            )
        }.onFailure { Log.e("AppFolderActivity", "Failed to open the folder", it) }.isSuccess
    }
}
