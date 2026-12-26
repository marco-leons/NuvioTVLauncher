package com.nuvio.tv.ui.screens.apps

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.MainActivity
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppGate
import com.nuvio.tv.core.apps.AppPin
import com.nuvio.tv.core.launcher.LauncherHomeRequest
import com.nuvio.tv.core.launcher.setLauncherContent
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.data.local.ThemeDataStore
import com.nuvio.tv.data.repository.MemberAccessRepository
import com.nuvio.tv.launcher.launcherApps
import com.nuvio.tv.ui.components.AppPinDialog
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.theme.LauncherOverlayTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The PIN before a locked app: a screen in its own task, so it can come up over anything, also before Nuvio's own screens
 * exist or a profile is picked. It hides what is behind it. Over an app opened outside Nuvio, Back goes Home.
 */
@AndroidEntryPoint
class AppPinActivity : ComponentActivity() {
    @Inject lateinit var themeDataStore: ThemeDataStore
    @Inject lateinit var memberAccessRepository: MemberAccessRepository

    /** [open]: what the PIN is for; null when the app is already behind this screen. */
    private class Request(val packageName: String, val open: (() -> Unit)?)

    private var request by mutableStateOf<Request?>(null)

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.withAppLocale())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        request = waiting ?: return finish()
        setLauncherContent(this) {
            LauncherOverlayTheme(themeDataStore, memberAccessRepository) {
                Box(Modifier.fillMaxSize().pageBackground())
                val app = request?.packageName ?: return@LauncherOverlayTheme
                key(app) {
                    val name by produceState<String?>(null) { value = launcherApps(this@AppPinActivity).menuApp(app)?.label ?: app }
                    val hasPin by produceState<Boolean?>(null) { value = AppPin.awaitSet(this@AppPinActivity) }
                    // There turned out to be no PIN: nothing to ask.
                    LaunchedEffect(hasPin) { if (hasPin == false) unlocked() }
                    val title = name
                    if (hasPin == true && title != null) {
                        AppPinDialog(title, stringResource(R.string.app_pin_open_sub), onUnlocked = ::unlocked, onDismiss = ::refused)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        waiting?.let { request = it }
    }

    private fun unlocked() {
        val asked = request ?: return
        AppGate.grant(asked.packageName)
        asked.open?.invoke()
        finish()
    }

    private fun refused() {
        if (request?.open == null) startActivity(
            Intent(Intent.ACTION_MAIN, null, this, MainActivity::class.java).addCategory(Intent.CATEGORY_HOME)
                .putExtra(LauncherHomeRequest.EXTRA_GO_HOME, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }

    /** Something else came to the front: the question goes with it, and is asked again next time. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (waiting === request) waiting = null
    }

    companion object {
        @Volatile private var waiting: Request? = null

        /** Asks for the PIN for [packageName], then runs [open]. True when Android took the request. */
        fun ask(context: Context, packageName: String, open: (() -> Unit)?): Boolean {
            waiting = Request(packageName, open)
            return runCatching {
                context.applicationContext.startActivity(
                    Intent(context, AppPinActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                )
            }.onFailure { Log.e("AppPinActivity", "Failed to ask for the PIN", it) }.isSuccess
        }
    }
}
