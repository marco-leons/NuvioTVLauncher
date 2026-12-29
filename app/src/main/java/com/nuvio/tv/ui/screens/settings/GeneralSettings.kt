package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.NavigationSounds
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.ui.screens.home.LauncherClockVisibility
import com.nuvio.tv.ui.screens.home.rememberHiddenClockSpots
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.launch

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
private interface ProfileManagerEntryPoint {
    fun profileManager(): com.nuvio.tv.core.profile.ProfileManager
}

/** Settings → System → General: Essential or Advanced, the app's language, sounds, start-up and notifications. */
@Composable
internal fun GeneralSettingsContent(
    essentialMode: Boolean,
    experienceModeViewModel: ExperienceModeSettingsViewModel,
    initialFocusRequester: FocusRequester?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navigationSounds by remember { NavigationSounds.enabled(context) }.collectAsState()
    val notificationsInGear = LauncherClockVisibility.Spot.NOTIFICATIONS_BUTTON in rememberHiddenClockSpots()
    var confirmingMode by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_advanced_general),
            subtitle = stringResource(R.string.settings_general_subtitle)
        )
        SettingsGroupCard(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)
            ) {
                SettingsActionRow(
                    title = stringResource(if (essentialMode) R.string.experience_mode_switch_to_advanced else R.string.experience_mode_switch_to_essential),
                    subtitle = stringResource(
                        if (essentialMode) R.string.experience_mode_switch_to_advanced_subtitle
                        else R.string.experience_mode_switch_to_essential_subtitle
                    ),
                    value = stringResource(if (essentialMode) R.string.experience_mode_essential else R.string.experience_mode_advanced),
                    onClick = { confirmingMode = true },
                    modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
                )
                AppLanguageRow()
                if (!com.nuvio.tv.mobile.rememberIsMobileView()) {
                    SettingsToggleRow(
                        title = stringResource(R.string.launcher_settings_navigation_sounds),
                        subtitle = stringResource(R.string.launcher_settings_navigation_sounds_desc),
                        checked = navigationSounds,
                        onToggle = { NavigationSounds.setEnabled(context, !navigationSounds) }
                    )
                    // Off by default: Notifications keep their own button. On, the button goes and the gear panel lists them.
                    SettingsToggleRow(
                        title = stringResource(R.string.launcher_settings_notifications_in_gear),
                        subtitle = stringResource(R.string.launcher_settings_notifications_in_gear_desc),
                        checked = notificationsInGear,
                        onToggle = {
                            LauncherClockVisibility.setShown(context, LauncherClockVisibility.Spot.NOTIFICATIONS_BUTTON, notificationsInGear)
                        }
                    )
                }
                if (!essentialMode) {
                    val profileManager = remember {
                        dagger.hilt.android.EntryPointAccessors.fromApplication(
                            context.applicationContext,
                            ProfileManagerEntryPoint::class.java
                        ).profileManager()
                    }
                    val startupSplashEnabled by profileManager.startupSplashEnabled.collectAsState()
                    SettingsToggleRow(
                        title = stringResource(R.string.appearance_startup_splash),
                        subtitle = stringResource(R.string.appearance_startup_splash_subtitle),
                        checked = startupSplashEnabled,
                        onToggle = {
                            scope.launch {
                                profileManager.setStartupSplashEnabled(!startupSplashEnabled)
                            }
                        }
                    )
                    val rememberLastProfileEnabled by profileManager.rememberLastProfileEnabled.collectAsState()
                    SettingsToggleRow(
                        title = stringResource(R.string.advanced_remember_last_profile),
                        subtitle = stringResource(R.string.advanced_remember_last_profile_subtitle),
                        checked = rememberLastProfileEnabled,
                        onToggle = {
                            scope.launch {
                                profileManager.setRememberLastProfileEnabled(!rememberLastProfileEnabled)
                            }
                        }
                    )
                }
            }
        }
    }

    if (confirmingMode) {
        val target = if (essentialMode) ExperienceMode.ADVANCED else ExperienceMode.ESSENTIAL
        ExperienceModeConfirmationDialog(
            targetMode = target,
            onConfirm = { experienceModeViewModel.setMode(target) },
            onDismiss = { confirmingMode = false }
        )
    }
}
