package com.nuvio.tv.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Process
import android.widget.Toast
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.LocaleCache
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AppIconOption
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.ThemeChoice
import com.nuvio.tv.launcher.LocalCameFrom
import com.nuvio.tv.ui.theme.MyTheme
import com.nuvio.tv.ui.theme.ThemeColors
import com.nuvio.tv.ui.theme.getFontFamily
import java.util.Locale
import kotlinx.coroutines.delay

/*
 * Appearance's own dialogs, and its settings as short rows for the panel beside a page (SidebarSettingsPanel.kt).
 * Settings › Appearance (ThemeSettingsScreen.kt) has them all too.
 */

internal enum class AppearanceDialog { MY_THEMES, FONT, LANGUAGE, APP_ICON }

/** Appearance as rows for the narrow panel: what you change shows on the page beside it at once. */
@Composable
internal fun AppearanceRows(first: FocusRequester, onEntry: (String) -> Unit, viewModel: ThemeSettingsViewModel = hiltViewModel()) {
    val s by viewModel.uiState.collectAsStateWithLifecycle()
    val appIcon by viewModel.appIconState.collectAsStateWithLifecycle()
    val send = viewModel::onEvent
    var dialog by remember { mutableStateOf<AppearanceDialog?>(null) }
    var customColors by remember { mutableStateOf(false) }
    val skins = AppSkin.entries + s.myThemes
    val back = LocalCameFrom.current != null // To the row of the part that was open

    NarrowSettingsGroup(null) {
        NarrowSettingsChoice(
            stringResource(R.string.panel_look_theme), skins, skins.firstOrNull { it.key == s.launcherSkin.key } ?: AppSkin.CLASSIC, { skinName(it) },
            modifier = if (back) Modifier else Modifier.focusRequester(first)
        ) { send(ThemeSettingsEvent.SelectLauncherSkin(it)) }
        NarrowSettingsChoice(
            stringResource(R.string.panel_look_color), s.availableThemes - AppTheme.CUSTOM, s.selectedTheme, { it.localizedName() },
            sample = { ColorDot(ThemeColors.getColorPalette(it, s.customThemeColors).secondary) }
        ) { send(ThemeSettingsEvent.SelectTheme(it)) }
        if (AppTheme.CUSTOM in s.availableThemes) SettingsActionRow(
            title = stringResource(R.string.panel_look_custom_color), subtitle = null, onClick = { customColors = true }
        )
        SettingsToggleRow(
            title = stringResource(R.string.panel_look_black), subtitle = stringResource(R.string.appearance_amoled_mode_subtitle),
            checked = s.amoledMode, onToggle = { send(ThemeSettingsEvent.ToggleAmoledMode(!s.amoledMode)) }
        )
        SettingsUnder(stringResource(R.string.panel_look_black), shown = s.amoledMode) {
            SettingsToggleRow(
                title = stringResource(R.string.panel_look_black_cards), subtitle = stringResource(R.string.appearance_amoled_surfaces_mode_subtitle),
                checked = s.amoledSurfacesMode, onToggle = { send(ThemeSettingsEvent.ToggleAmoledSurfacesMode(!s.amoledSurfacesMode)) }
            )
        }
        NarrowSettingsRow(stringResource(R.string.appearance_font), { dialog = AppearanceDialog.FONT }, value = s.selectedFont.displayName)
        SettingsActionRow(title = stringResource(R.string.my_themes), subtitle = null, onClick = { dialog = AppearanceDialog.MY_THEMES })
    }
    AppearancePartsGroup(first.takeIf { back }, onEntry)
    AmbientModeSettingsCard()
    NarrowSettingsGroup(stringResource(R.string.panel_look_app)) {
        NarrowSettingsRow(stringResource(R.string.appearance_language), { dialog = AppearanceDialog.LANGUAGE }, value = appLanguageName())
        NarrowSettingsRow(stringResource(R.string.panel_look_icon), {
            viewModel.onEvent(ThemeSettingsEvent.DismissAppIconFailure)
            dialog = AppearanceDialog.APP_ICON
        }, value = appIcon.selected.localizedName())
    }

    if (customColors) CustomColorsDialog(viewModel) { customColors = false }
    AppearanceDialogs(dialog, viewModel) { dialog = null }
}

@Composable
private fun skinName(skin: ThemeChoice) = if (skin is MyTheme) skin.theme.name else (skin as AppSkin).localizedName()

/** The theme of the side menu's settings: with the Sidebar's own settings, which they are part of. */
@Composable
internal fun SettingsThemeRow(viewModel: ThemeSettingsViewModel = hiltViewModel()) {
    val s by viewModel.uiState.collectAsStateWithLifecycle()
    val skins = AppSkin.entries + s.myThemes
    NarrowSettingsChoice(
        stringResource(R.string.panel_look_settings_theme), skins, skins.firstOrNull { it.key == s.settingsSkin.key } ?: AppSkin.CLASSIC, { skinName(it) }
    ) { viewModel.onEvent(ThemeSettingsEvent.SelectSettingsSkin(it)) }
}

/** Picks the colours of the Custom theme. */
@Composable
internal fun CustomColorsDialog(viewModel: ThemeSettingsViewModel, onClose: () -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    if (AppTheme.CUSTOM !in uiState.availableThemes) return
    CustomThemeDialog(
        initialColors = uiState.customThemeColors,
        allowGradient = uiState.customThemeGradientEnabled,
        onSave = { colors ->
            viewModel.onEvent(ThemeSettingsEvent.SaveCustomTheme(colors))
            onClose()
        },
        onDismiss = onClose
    )
}

/** The language the app is in, by its own name. */
@Composable
internal fun appLanguageName(): String {
    val context = LocalContext.current
    val tag = context.getSharedPreferences("app_locale", Context.MODE_PRIVATE).getString("locale_tag", null)?.takeIf { it.isNotEmpty() }
    return tag?.let(::localeName) ?: stringResource(R.string.appearance_language_system)
}

private fun localeName(tag: String): String {
    val locale = Locale.forLanguageTag(tag)
    return locale.getDisplayName(locale).replaceFirstChar { it.uppercase() }
}

/** The dialog that is [open], if any. Always there: a new language or app icon is put in place once its dialog has gone. */
@Composable
internal fun AppearanceDialogs(open: AppearanceDialog?, viewModel: ThemeSettingsViewModel, onClose: () -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val appIconState by viewModel.appIconState.collectAsStateWithLifecycle()
    var appIconConfirmation by remember { mutableStateOf<AppIconOption?>(null) }
    var pendingLanguageRestart by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val strLanguageSystem = stringResource(R.string.appearance_language_system)
    val supportedLocales = remember(strLanguageSystem) {
        val tags = listOf(
            "en", "ru", "ar", "bg", "bs", "da", "de", "el", "es", "es-419", "hu", "fr", "in", "it",
            "no", "pl", "pt-PT", "pt-BR", "tr", "uk", "cs", "sk", "sl", "sq", "sr-Latn", "sv", "ta", "ro", "ja",
            "nl", "vi", "hi", "lt", "he", "zh-CN", "zh-TW", "bn", "hr"
        )
        listOf(null to strLanguageSystem) + tags.map { tag -> tag to localeName(tag) }.sortedBy { it.second }
    }
    var selectedTag by remember {
        mutableStateOf(
            context.getSharedPreferences("app_locale", android.content.Context.MODE_PRIVATE)
                .getString("locale_tag", null)?.takeIf { it.isNotEmpty() }
        )
    }
    val strRestartHint = stringResource(R.string.appearance_language_restart_hint)

    LaunchedEffect(pendingLanguageRestart, open) {
        if (pendingLanguageRestart && open != AppearanceDialog.LANGUAGE) {
            // Let the dialog window detach before recreating the Activity to avoid focus/window ANRs.
            delay(150)
            context.findActivity()?.recreate()
                ?: Toast.makeText(context, strRestartHint, Toast.LENGTH_LONG).show()
            pendingLanguageRestart = false
        }
    }

    if (open == AppearanceDialog.MY_THEMES) MyThemesDialog(onDismiss = onClose)
    if (open == AppearanceDialog.FONT) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.appearance_font_dialog_title),
            options = uiState.availableFonts.map { font ->
                SettingsPickerOption(font, font.displayName, titleFontFamily = getFontFamily(font))
            },
            selectedValue = uiState.selectedFont,
            onOptionSelected = { font ->
                viewModel.onEvent(ThemeSettingsEvent.SelectFont(font))
                onClose()
            },
            onDismiss = { onClose() },
            maxHeight = 280.dp
        )
    }

    if (open == AppearanceDialog.LANGUAGE) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.appearance_language_dialog_title),
            options = supportedLocales.map { (tag, name) ->
                SettingsPickerOption(tag, name)
            },
            selectedValue = selectedTag,
            onOptionSelected = { tag ->
                val previousTag = selectedTag
                val newTag = tag ?: ""
                context.getSharedPreferences("app_locale", android.content.Context.MODE_PRIVATE)
                    .edit().putString("locale_tag", newTag).apply()
                LocaleCache.localeTag = newTag
                selectedTag = tag
                onClose()
                if (previousTag != tag) {
                    pendingLanguageRestart = true
                }
            },
            onDismiss = { onClose() },
            maxHeight = 280.dp
        )
    }

    if (open == AppearanceDialog.APP_ICON && appIconConfirmation == null) {
        AppIconPickerDialog(
            state = appIconState,
            onSelected = { option ->
                viewModel.onEvent(ThemeSettingsEvent.DismissAppIconFailure)
                if (option != appIconState.selected) {
                    appIconConfirmation = option
                }
            },
            onDismiss = {
                viewModel.onEvent(ThemeSettingsEvent.DismissAppIconFailure)
                onClose()
            },
            onToggleLauncherColour = { viewModel.setLauncherFollowsColour(it) }
        )
    }

    appIconConfirmation?.let { option ->
        AppIconChangeConfirmationDialog(
            option = option,
            onConfirm = {
                appIconConfirmation = null
                if (viewModel.selectAppIcon(option)) {
                    context.findActivity()?.finishAffinity()
                    Process.killProcess(Process.myPid())
                }
            },
            onDismiss = { appIconConfirmation = null }
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
