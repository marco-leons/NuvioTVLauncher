@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.CustomThemeColors
import com.nuvio.tv.domain.model.SettingsUiStyle
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.ThemeColors
import com.nuvio.tv.ui.theme.accentBrush
import com.nuvio.tv.ui.components.NuvioRowCard
import com.nuvio.tv.ui.components.skinFocusFill

@Composable
fun ThemeSettingsScreen(
    viewModel: ThemeSettingsViewModel = hiltViewModel(),
    onBackPress: () -> Unit
) {
    BackHandler { onBackPress() }

    SettingsStandaloneScaffold(
        title = stringResource(R.string.appearance_title),
        subtitle = stringResource(R.string.appearance_subtitle)
    ) {
        ThemeSettingsContent(viewModel = viewModel)
    }
}

@Composable
fun ThemeSettingsContent(
    viewModel: ThemeSettingsViewModel = hiltViewModel(),
    initialFocusRequester: FocusRequester? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val appIconState by viewModel.appIconState.collectAsStateWithLifecycle()
    var showCustomThemeDialog by remember(uiState.customThemeGradientEnabled) { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<AppearanceDialog?>(null) }
    var restoreCustomThemeFocus by remember { mutableStateOf(false) }

    val styleFocusRequesters = remember { SettingsUiStyle.entries.associateWith { FocusRequester() } }
    val firstThemeFocusRequester = remember { FocusRequester() }
    val customThemeFocusRequester = remember { FocusRequester() }
    LaunchedEffect(showCustomThemeDialog, uiState.availableThemes) {
        if (AppTheme.CUSTOM !in uiState.availableThemes) {
            val wasEditing = showCustomThemeDialog
            showCustomThemeDialog = false
            restoreCustomThemeFocus = false
            if (wasEditing) firstThemeFocusRequester.requestFocusAfterFrames()
        } else if (!showCustomThemeDialog && restoreCustomThemeFocus) {
            restoreCustomThemeFocus = false
            customThemeFocusRequester.requestFocusAfterFrames()
        }
    }
    val appliedSettingsUiStyle = NuvioTheme.settingsUiStyle
    LaunchedEffect(Unit) {
        if (viewModel.consumeStyleFocusRestore()) {
            styleFocusRequesters[appliedSettingsUiStyle]?.requestFocusAfterFrames()
        }
    }

    val themeScrollState = rememberScrollState()
    val themeRowState = rememberLazyListState()
    var initialTheme by remember { mutableStateOf<AppTheme?>(null) }
    LaunchedEffect(uiState.themesLoaded) {
        if (!uiState.themesLoaded || initialTheme != null) return@LaunchedEffect
        initialTheme = uiState.selectedTheme
        val selectedIndex = uiState.availableThemes.indexOf(initialTheme)
        if (selectedIndex < 0) return@LaunchedEffect
        themeRowState.scrollToItem(selectedIndex)
        initialFocusRequester?.requestFocusAfterFrames()
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(themeScrollState),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SettingsDetailHeader(
                title = stringResource(R.string.appearance_title),
                subtitle = stringResource(R.string.appearance_subtitle)
            )

            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.appearance_color_theme),
                subtitle = stringResource(R.string.appearance_color_theme_subtitle)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    LazyRow(
                        state = themeRowState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .settingsOptionRow(firstThemeFocusRequester)
                            .settingsRowArrowRoom(themeRowState),
                        contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.xs, vertical = NuvioTheme.spacing.xs),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(
                            items = uiState.availableThemes,
                            key = { _, theme -> theme.name }
                        ) { themeIndex, theme ->
                            ThemeSwatchChip(
                                theme = theme,
                                customColors = uiState.customThemeColors,
                                isSelected = theme == uiState.selectedTheme,
                                onClick = {
                                    if (theme == AppTheme.CUSTOM) {
                                        restoreCustomThemeFocus = true
                                        showCustomThemeDialog = true
                                    } else {
                                        viewModel.onEvent(ThemeSettingsEvent.SelectTheme(theme))
                                    }
                                },
                                modifier = if (
                                    uiState.themesLoaded &&
                                    theme == initialTheme &&
                                    initialFocusRequester != null
                                ) {
                                    Modifier.focusRequester(initialFocusRequester)
                                } else {
                                    Modifier
                                }.then(
                                    if (themeIndex == 0) {
                                        Modifier.focusRequester(firstThemeFocusRequester)
                                    } else {
                                        Modifier
                                    }
                                ).then(
                                    if (theme == AppTheme.CUSTOM) Modifier.focusRequester(customThemeFocusRequester)
                                    else Modifier
                                )
                            )
                        }
                    }
                    SettingsHorizontalScrollIndicators(state = themeRowState)
                }
                SettingsToggleRow(
                    title = stringResource(R.string.appearance_amoled_mode),
                    subtitle = stringResource(R.string.appearance_amoled_mode_subtitle),
                    checked = uiState.amoledMode,
                    onToggle = {
                        viewModel.onEvent(ThemeSettingsEvent.ToggleAmoledMode(!uiState.amoledMode))
                    }
                )
                SettingsUnder(stringResource(R.string.appearance_amoled_mode), shown = uiState.amoledMode) {
                    SettingsToggleRow(
                        title = stringResource(R.string.appearance_amoled_surfaces_mode),
                        subtitle = stringResource(R.string.appearance_amoled_surfaces_mode_subtitle),
                        checked = uiState.amoledSurfacesMode,
                        onToggle = {
                            viewModel.onEvent(
                                ThemeSettingsEvent.ToggleAmoledSurfacesMode(!uiState.amoledSurfacesMode)
                            )
                        }
                    )
                }
            }

            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.appearance_launcher_theme),
                subtitle = stringResource(R.string.appearance_launcher_theme_subtitle)
            ) {
                SkinPickerRow(
                    title = stringResource(R.string.appearance_launcher_theme),
                    selected = uiState.launcherSkin,
                    mine = uiState.myThemes,
                    onSelect = { viewModel.onEvent(ThemeSettingsEvent.SelectLauncherSkin(it)) }
                )
                SettingsActionRow(
                    title = stringResource(R.string.my_themes),
                    subtitle = stringResource(R.string.my_themes_about),
                    value = uiState.myThemes.size.takeIf { it > 0 }?.toString(),
                    onClick = { dialog = AppearanceDialog.MY_THEMES }
                )
            }

            val phone = com.nuvio.tv.mobile.rememberIsMobileView() // A phone has one settings style, so only the theme
            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(if (phone) R.string.appearance_settings_theme else R.string.appearance_settings_style),
                subtitle = stringResource(if (phone) R.string.appearance_settings_theme_subtitle else R.string.appearance_settings_style_subtitle)
            ) {
                if (!phone) {
                    val firstAvailableStyle = uiState.availableSettingsUiStyles.firstOrNull()
                        ?: SettingsUiStyle.entries.first()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .padding(horizontal = NuvioTheme.spacing.xs, vertical = NuvioTheme.spacing.xs)
                            .settingsSearchTarget(stringResource(R.string.appearance_settings_style), enabled = true)
                            .settingsOptionRow(styleFocusRequesters.getValue(firstAvailableStyle)),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        uiState.availableSettingsUiStyles.forEach { style ->
                            SettingsOptionCard(
                                title = style.localizedName(),
                                description = style.localizedDescription(),
                                isSelected = style == uiState.settingsUiStyle,
                                onClick = { viewModel.onEvent(ThemeSettingsEvent.SelectSettingsUiStyle(style)) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .focusRequester(styleFocusRequesters.getValue(style))
                            )
                        }
                    }
                    SettingsSectionLabel(
                        text = stringResource(R.string.appearance_settings_theme),
                        description = stringResource(R.string.appearance_settings_theme_subtitle)
                    )
                }
                SkinPickerRow(
                    title = stringResource(R.string.appearance_settings_theme),
                    selected = uiState.settingsSkin,
                    mine = uiState.myThemes,
                    onSelect = { viewModel.onEvent(ThemeSettingsEvent.SelectSettingsSkin(it)) }
                )
            }

            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.appearance_launcher_artwork),
                subtitle = stringResource(R.string.appearance_launcher_artwork_subtitle)
            ) {
                SettingsActionRow(
                    title = stringResource(R.string.appearance_app_icon_and_banner),
                    subtitle = stringResource(R.string.appearance_app_icon_and_banner_subtitle),
                    value = appIconState.selected.localizedName(),
                    enabled = appIconState.pending == null,
                    onClick = {
                        viewModel.onEvent(ThemeSettingsEvent.DismissAppIconFailure)
                        dialog = AppearanceDialog.APP_ICON
                    }
                )
            }

            AmbientModeSettingsCard()

            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.appearance_font_and_language),
                subtitle = stringResource(R.string.appearance_font_and_language_subtitle)
            ) {
                SettingsActionRow(
                    title = stringResource(R.string.appearance_font),
                    subtitle = stringResource(R.string.appearance_font_subtitle),
                    value = uiState.selectedFont.displayName,
                    onClick = { dialog = AppearanceDialog.FONT }
                )
                SettingsActionRow(
                    title = stringResource(R.string.appearance_language),
                    subtitle = stringResource(R.string.appearance_language_subtitle),
                    value = appLanguageName(),
                    onClick = { dialog = AppearanceDialog.LANGUAGE }
                )
            }
        }
        SettingsVerticalScrollIndicators(state = themeScrollState)
    }

    if (showCustomThemeDialog) CustomColorsDialog(viewModel) { showCustomThemeDialog = false }
    AppearanceDialogs(dialog, viewModel) { dialog = null }
}

@Composable
private fun ThemeSwatchChip(
    theme: AppTheme,
    customColors: CustomThemeColors,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val palette = remember(theme, customColors) { ThemeColors.getColorPalette(theme, customColors) }
    val label = theme.localizedName()

    NuvioRowCard(
        onClick = onClick,
        modifier = modifier
            .width(96.dp)
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                }
            },
        shape = RoundedCornerShape(SettingsSecondaryCardRadius),
        fill = NuvioTheme.colors.Inset,
        focusFill = skinFocusFill(NuvioTheme.colors.Inset) // theme-check: ok: Classic gains the ring only
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {
                    contentDescription = label
                    role = Role.RadioButton
                    this.selected = isSelected
                }
                .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.accentBrush()),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = stringResource(R.string.cd_selected),
                        tint = palette.onSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm))

            Text(
                text = theme.localizedName(),
                style = MaterialTheme.typography.labelMedium,
                color = if (isFocused || isSelected) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun SettingsUiStyle.localizedName(): String = when (this) {
    SettingsUiStyle.CLASSIC -> stringResource(R.string.settings_style_classic)
    SettingsUiStyle.ZEN -> stringResource(R.string.settings_style_zen)
    SettingsUiStyle.HORIZON -> stringResource(R.string.settings_style_horizon)
}

@Composable
private fun SettingsUiStyle.localizedDescription(): String = when (this) {
    SettingsUiStyle.CLASSIC -> stringResource(R.string.settings_style_classic_desc)
    SettingsUiStyle.ZEN -> stringResource(R.string.settings_style_zen_desc)
    SettingsUiStyle.HORIZON -> stringResource(R.string.settings_style_horizon_desc)
}

@Composable
internal fun AppTheme.localizedName(): String = when (this) {
    AppTheme.CUSTOM -> stringResource(R.string.theme_color_custom)
    AppTheme.GOLD -> stringResource(R.string.theme_color_gold)
    AppTheme.JADE -> stringResource(R.string.theme_color_jade)
    AppTheme.ROSE_GOLD -> stringResource(R.string.theme_color_rose_gold)
    AppTheme.ARCTIC_BLUE -> stringResource(R.string.theme_color_arctic_blue)
    AppTheme.GRAPHITE -> stringResource(R.string.theme_color_graphite)
    AppTheme.CRIMSON -> stringResource(R.string.theme_color_crimson)
    AppTheme.OCEAN -> stringResource(R.string.theme_color_ocean)
    AppTheme.VIOLET -> stringResource(R.string.theme_color_violet)
    AppTheme.EMERALD -> stringResource(R.string.theme_color_emerald)
    AppTheme.AMBER -> stringResource(R.string.theme_color_amber)
    AppTheme.ROSE -> stringResource(R.string.theme_color_rose)
    AppTheme.WHITE -> stringResource(R.string.theme_color_white)
}
