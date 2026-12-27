package com.nuvio.tv.launcher

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.sidebarLabelInline
import com.nuvio.tv.sidebarLabelText
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.StillWindow
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.screens.ambient.AmbientDialogEffect
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import com.nuvio.tv.ui.screens.settings.SideMenuPageSettings
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.SettingsTheme
import com.nuvio.tv.ui.util.ignoreHeldSelect
import com.nuvio.tv.ui.util.spokenHeading

/**
 * The side menu grown into the settings of one [page] ([SideMenuPageSettings]), opened by holding OK on it: at the
 * screen's edge, with the page itself in view beside it, so a change shows at once. Move and Hide are at the top.
 * Back closes it. [onOpen]: see [SideMenuPageSettings].
 */
@Composable
internal fun SidebarSettingsPanel(
    page: String,
    name: String,
    canMove: Boolean,
    onMove: () -> Unit,
    onHide: () -> Unit,
    onOpen: (String?) -> Unit,
    onClose: () -> Unit
) = SidebarPanel(name, canMove, onMove, onHide, onClose) { first ->
    SettingsLockGate(onCancel = onClose) {
        LaunchedEffect(Unit) { repeat(FOCUS_TRIES) { if (first.requestFocusAfterFrames()) return@LaunchedEffect } }
        CompositionLocalProvider(LocalViewModelStoreOwner provides rememberPanelStoreOwner()) { SideMenuPageSettings(page, first, onOpen) }
    }
}

/** What the panel's settings load goes away with it, instead of staying as long as the app. */
@Composable
private fun rememberPanelStoreOwner(): ViewModelStoreOwner {
    val host = checkNotNull(LocalViewModelStoreOwner.current)
    val owner = remember(host) { PanelStoreOwner(host) }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    return owner
}

private class PanelStoreOwner(host: ViewModelStoreOwner) :
    ViewModelStoreOwner, HasDefaultViewModelProviderFactory by (host as HasDefaultViewModelProviderFactory) {
    override val viewModelStore = ViewModelStore()
}

/** The panel itself, round any [content]. */
@Composable
internal fun SidebarPanel(
    name: String,
    canMove: Boolean,
    onMove: () -> Unit,
    onHide: () -> Unit,
    onClose: () -> Unit,
    content: @Composable (first: FocusRequester) -> Unit
) = SettingsTheme {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        StillWindow(barHidden = true)
        (LocalView.current.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) // The page behind is what the settings change
        AmbientDialogEffect(onClose)
        val first = remember { FocusRequester() }
        val shown = remember { MutableTransitionState(false).apply { targetState = true } }
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onClose() } } // Beside the panel
                .ignoreHeldSelect()
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    if (native.keyCode != AndroidKeyEvent.KEYCODE_HOME) return@onPreviewKeyEvent false
                    if (native.action == AndroidKeyEvent.ACTION_UP) onClose()
                    true
                }
        ) {
            AnimatedVisibility(
                shown,
                Modifier.align(Alignment.CenterStart),
                enter = slideInHorizontally(tween(NuvioMotion.tokens.durations.medium)) { -it }
            ) {
                val corner = NuvioTheme.skin.parts.dialogCorner
                Column(
                    Modifier.width(PANEL_WIDTH).fillMaxHeight()
                        .skinPanel(RoundedCornerShape(topEnd = corner, bottomEnd = corner), fill = NuvioTheme.colors.Background)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(start = NuvioTheme.spacing.xl, end = NuvioTheme.spacing.lg, top = NuvioTheme.spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            sidebarLabelText(name),
                            Modifier.weight(1f).spokenHeading(),
                            inlineContent = sidebarLabelInline(NuvioTheme.colors.TextPrimary),
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = NuvioTheme.colors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        NuvioRoundButton(Icons.Default.OpenWith, stringResource(R.string.app_action_move), onMove, enabled = canMove, named = true)
                        NuvioRoundButton(Icons.Default.VisibilityOff, stringResource(R.string.sidebar_page_hide), onHide, named = true)
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) { content(first) }
                }
            }
        }
    }
}

private val PANEL_WIDTH = 480.dp // Half the screen
private const val FOCUS_TRIES = 20
