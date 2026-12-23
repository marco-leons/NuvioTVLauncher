package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.ui.screens.setup.LauncherSetupWizardPrefs
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.AccessibilityWatchdog
import com.nuvio.tv.core.launcher.LocalAdbSetupFactory
import com.nuvio.tv.ui.components.rememberLauncherSetupState
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Settings → Remote & Launcher → Home Button: whether the Home button opens Nuvio (selecting it runs the phone setup that makes it) and,
 * folded away, the Home-button troubleshooting tools (with the launcher tools from the phone page, LauncherDeviceTools).
 * What shows on Home is set in the Home group ([HomeAppsSettingsContent], [HomeClockWeatherSection]).
 */
@Composable
internal fun DefaultLauncherSettingsContent(initialFocusRequester: FocusRequester? = null) {
    val setup = rememberLauncherSetupState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Null on flavors without the on-device setup.
    val selfSetup = remember { LocalAdbSetupFactory.create(context) }
    val secureGranted = remember { AccessibilityWatchdog.canWriteSecureSettings(context) }
    var keepOverride by remember { mutableStateOf(AccessibilityWatchdog.isOptedIn(context)) }
    var smoothVolume by remember { mutableStateOf(com.nuvio.tv.core.launcher.LauncherVolumeKeys.isEnabled(context)) }
    var troubleshooting by remember { mutableStateOf(false) }

    val homeWorks = com.nuvio.tv.core.launcher.LauncherSetup.isDefaultHome(context) || setup.isAccessibilityActive
    // Shield and Google TV ignore the Home role: asking for it only bounces the user out to the TV's own launcher.
    val roleIgnored = remember { com.nuvio.tv.core.launcher.DebuggingStatus.homeRoleIgnored(context) }

    // The same frame as Nuvio's other settings pages: header, then one card holding the sections.
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.launcher_settings_section_home),
            subtitle = stringResource(R.string.launcher_settings_page_subtitle)
        )
        SettingsGroupCard(modifier = Modifier.fillMaxWidth().weight(1f)) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)
        ) {

        // One row: what Home does now, and selecting it (re)runs the setup that makes Home open Nuvio.
        PageRow(
            label = stringResource(R.string.launcher_settings_home_button),
            icon = Icons.Default.Home,
            value = stringResource(if (homeWorks) R.string.launcher_settings_home_works else R.string.launcher_settings_home_not_set),
            description = stringResource(
                when {
                    homeWorks -> R.string.launcher_settings_home_desc_works
                    else -> R.string.launcher_settings_home_desc_setup
                }
            ),
            chevron = true,
            // The whole first-run setup again, from its first screen.
            onClick = { LauncherSetupWizardPrefs.openFromStart(context) },
            modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
        )
        ProfileIdleSettingsRow(icon = Icons.Default.SwitchAccount)

        SettingsSectionLabel(stringResource(R.string.launcher_settings_section_troubleshooting))
        PageRow(
            label = stringResource(R.string.launcher_settings_troubleshooting),
            icon = Icons.Default.Build,
            description = stringResource(R.string.launcher_settings_troubleshooting_desc),
            value = stringResource(if (troubleshooting) R.string.launcher_settings_hide else R.string.launcher_settings_show),
            onClick = { troubleshooting = !troubleshooting }
        )
        if (troubleshooting) {
            if (!roleIgnored) PageRow(
                label = stringResource(R.string.launcher_settings_home_choice),
                icon = Icons.Default.Home,
                description = stringResource(R.string.launcher_settings_home_choice_desc),
                value = stringResource(if (setup.isDefaultHome) R.string.launcher_settings_nuvio else R.string.launcher_settings_other),
                chevron = true,
                onClick = setup.requestDefaultHome
            )
            PageRow(
                label = stringResource(R.string.settings_open_home_settings),
                icon = Icons.Default.Settings,
                description = stringResource(R.string.launcher_settings_open_home_settings_desc),
                chevron = true,
                enabled = !setup.settingsUnavailable,
                onClick = setup.openHomeSettings
            )
            PageRow(
                label = stringResource(R.string.launcher_settings_override),
                icon = Icons.Default.Accessibility,
                description = stringResource(R.string.launcher_settings_override_desc),
                value = stringResource(
                    when {
                        setup.isAccessibilityActive -> R.string.launcher_settings_on
                        setup.isAccessibilityEnabled -> R.string.launcher_settings_starting
                        else -> R.string.launcher_settings_off
                    }
                ),
                chevron = true,
                onClick = setup.openAccessibilitySettings
            )
            if (setup.isAccessibilityEnabled) {
                PageToggle(
                    label = stringResource(R.string.launcher_settings_smooth_volume),
                    icon = Icons.Default.VolumeUp,
                    description = stringResource(R.string.launcher_settings_smooth_volume_desc),
                    checked = smoothVolume,
                    onToggle = {
                        smoothVolume = !smoothVolume
                        com.nuvio.tv.core.launcher.LauncherVolumeKeys.setEnabled(context, smoothVolume)
                    }
                )
            }
            if (secureGranted) {
                PageToggle(
                    label = stringResource(R.string.launcher_settings_keep_override),
                    icon = Icons.Default.Lock,
                    description = stringResource(R.string.launcher_settings_keep_override_desc),
                    checked = keepOverride,
                    onToggle = {
                        keepOverride = !keepOverride
                        AccessibilityWatchdog.setOptIn(context, keepOverride)
                    }
                )
            }
            // The launcher tools that were on the phone page's More options.
            if (selfSetup != null) LauncherDeviceTools(selfSetup)
            if (selfSetup == null) {
                Text(
                    stringResource(R.string.self_setup_unavailable_build),
                    color = androidx.compose.ui.graphics.Color(0xFFF0B35A),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
        }
        }
    }
}

// Rows in Nuvio's own settings style, keeping this page's simple call sites.

@Composable
internal fun PageRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    value: String? = null,
    description: String? = null,
    @Suppress("UNUSED_PARAMETER") chevron: Boolean = true,
    enabled: Boolean = true
) = SettingsActionRow(
    title = label,
    subtitle = description,
    value = value,
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    leadingIcon = icon
)

@Composable
private fun PageToggle(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    @Suppress("UNUSED_PARAMETER") icon: ImageVector? = null,
    description: String? = null
) = SettingsToggleRow(title = label, subtitle = description, checked = checked, onToggle = onToggle)

/** A setting with a few choices: OK or Right steps forward, Left steps back. */
@Composable
internal fun <T> PageChoice(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    icon: ImageVector? = null,
    description: String? = null,
    modifier: Modifier = Modifier
) {
    val index = options.indexOf(selected).coerceAtLeast(0)
    fun step(by: Int) {
        if (options.isNotEmpty()) onSelect(options[(index + by + options.size) % options.size])
    }
    SettingsActionRow(
        title = label,
        subtitle = description,
        value = "‹  ${optionLabel(selected)}  ›",
        onClick = { step(1) },
        leadingIcon = icon,
        // The ‹ › around the value are the arrows; the row's own › would be a third.
        trailingIcon = NoArrow,
        modifier = modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionLeft -> { step(-1); true }
                Key.DirectionRight -> { step(1); true }
                else -> false
            }
        }
    )
}

/** Draws nothing: takes the place of the settings row's trailing arrow. */
private val NoArrow = ImageVector.Builder("NoArrow", 1.dp, 1.dp, 1f, 1f).build()
