package com.nuvio.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.nuvio.tv.data.local.ThemeDataStore
import com.nuvio.tv.data.repository.MemberAccessRepository
import com.nuvio.tv.domain.model.AppFont
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.CustomThemeColors
import com.nuvio.tv.domain.model.resolveAppTheme
import com.nuvio.tv.domain.model.resolveCustomThemeColors
import kotlinx.coroutines.flow.combine

/** The chosen theme for a small screen of its own over another app (Quick Settings, an app's PIN, a folder). Empty until it is read. */
@Composable
internal fun LauncherOverlayTheme(themes: ThemeDataStore, members: MemberAccessRepository, content: @Composable () -> Unit) {
    val chosen by remember {
        combine(
            themes.themeSelection,
            members.access,
            themes.selectedFont,
            themes.amoledMode,
            themes.amoledSurfacesMode
        ) { selection, access, font, amoled, amoledSurfaces ->
            OverlayTheme(
                resolveAppTheme(selection.theme, access.entitlements),
                resolveCustomThemeColors(selection.customColors, access.tier),
                font, amoled, amoledSurfaces
            )
        }
    }.collectAsState(initial = null)
    val theme = chosen ?: return
    NuvioTheme(
        appTheme = theme.theme,
        customThemeColors = theme.customColors,
        appFont = theme.font,
        amoledMode = theme.amoled,
        amoledSurfacesMode = theme.amoledSurfaces,
        content = content
    )
}

private class OverlayTheme(
    val theme: AppTheme,
    val customColors: CustomThemeColors,
    val font: AppFont,
    val amoled: Boolean,
    val amoledSurfaces: Boolean
)
