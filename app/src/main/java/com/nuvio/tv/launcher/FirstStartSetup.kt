package com.nuvio.tv.launcher

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.homerows.HomeStartAsk
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.ProfileSettingsSyncService
import com.nuvio.tv.data.local.ExperienceModeDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.ExperienceMode
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A profile's first start: nothing to choose, it gets the [RecommendedSetup]. With an account, the settings saved there
 * are fetched first and win, as writing ours before that would send them over the saved ones.
 */
class FirstStartSetup @Inject constructor(
    private val auth: AuthManager,
    private val sync: ProfileSettingsSyncService,
    private val experience: ExperienceModeDataStore,
    private val layout: LayoutPreferenceDataStore,
    private val recommended: RecommendedSetup,
    private val homeStart: HomeStartAsk,
    private val profiles: ProfileManager,
) {
    /** True when the recommended setup was applied; false when the profile turned out to have one. */
    suspend fun run(): Boolean {
        withTimeoutOrNull(ACCOUNT_WAIT_MS) {
            if (auth.authState.first { it !is AuthState.Loading } is AuthState.FullAccount) {
                while (sync.pullCurrentProfileFromRemote().isFailure) delay(RETRY_MS)
            }
        }
        if (experience.mode.first() != null || layout.hasChosenLayout.first()) return false
        homeStart.set(profiles.activeProfileId.value, ask = true) // Before the app sees that the profile is ready
        recommended.apply()
        return true
    }

    private companion object {
        const val ACCOUNT_WAIT_MS = 10_000L
        const val RETRY_MS = 1_500L
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface FirstStartEntryPoint {
    fun firstStartSetup(): FirstStartSetup
}

/**
 * Sets a new profile up ([FirstStartSetup]) and says when the app can be shown. [mode] and [layoutChosen] are the
 * profile's saved values, null while they load (for [mode]: [modeLoaded] false).
 */
@Composable
internal fun rememberFirstStartReady(profileId: Int, modeLoaded: Boolean, mode: ExperienceMode?, layoutChosen: Boolean?): Boolean {
    val new = modeLoaded && mode == null && layoutChosen == false
    val context = LocalContext.current
    var started by remember(profileId) { mutableStateOf(false) }
    var applied by remember(profileId) { mutableStateOf<Boolean?>(null) } // Null: still working on it
    var failed by remember(profileId) { mutableStateOf(false) }
    LaunchedEffect(profileId, new) { if (new) started = true }
    if (started) LaunchedEffect(profileId) {
        try {
            applied = EntryPointAccessors.fromApplication(context.applicationContext, FirstStartEntryPoint::class.java).firstStartSetup().run()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("FirstStartSetup", "The recommended setup could not be saved", e)
            failed = true // The app then asks for a Home layout, as it does for an unfinished setup
        }
    }
    return when {
        failed -> true
        !started -> !new
        applied == true -> mode != null && layoutChosen == true // The saved values arrive a moment later
        else -> applied == false && !new
    }
}
