@file:OptIn(ExperimentalFoundationApi::class)

package com.nuvio.tv.launcher

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.nuvio.tv.ui.components.LocalNarrowMenu
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.StillWindow
import com.nuvio.tv.ui.components.listEdgeFade
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.screens.ambient.AmbientDialogEffect
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.AllSettingsRow
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import com.nuvio.tv.ui.screens.settings.SideMenuPageSettings
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.SettingsTheme
import com.nuvio.tv.ui.util.ignoreHeldSelect
import com.nuvio.tv.ui.util.isRtlLayout
import com.nuvio.tv.ui.util.spokenHeading

/**
 * How far the settings of a side-menu page have come in, from 0 (away) to 1. The page moves to the right with them
 * ([besidePanel]) and the side menu fades as they take its place, so it is read while drawing only.
 */
internal object SidebarPanelPush {
    var share by mutableFloatStateOf(0f)
        private set

    suspend fun slideTo(target: Float, durationMillis: Int, easing: Easing) =
        animate(share, target, animationSpec = tween(durationMillis, easing = easing)) { value, _ -> share = value }

    fun reset() { share = 0f }
}

/** A quarter of the screen. */
@Composable
internal fun sidebarPanelWidth(): Dp = LocalConfiguration.current.screenWidthDp.dp / 4

/** The page next to a side-menu page's settings: pushed over by them, less the [room] it already left for the side menu. */
@Composable
internal fun Modifier.besidePanel(room: Dp): Modifier {
    val push = with(LocalDensity.current) { (sidebarPanelWidth() - room).toPx() } * if (isRtlLayout()) -1 else 1
    return graphicsLayer { translationX = SidebarPanelPush.share * push }
}

/**
 * The settings of one [page] beside it ([SideMenuPageSettings]), opened by holding OK on it in the side menu: a narrow
 * panel at the screen's edge that pushes the page over, so a change shows at once. Appearance, All Settings, Move and
 * Hide are at the bottom. Back closes it. [pageOwner] and [onOpen]: see [SideMenuPageSettings].
 */
@Composable
internal fun SidebarSettingsPanel(
    page: String,
    name: String,
    canMove: Boolean,
    pageOwner: ViewModelStoreOwner?,
    onMove: () -> Unit,
    onHide: () -> Unit,
    onOpen: (String) -> Unit,
    onAppearance: () -> Unit,
    onAll: () -> Unit,
    onClose: () -> Unit
) = SidebarPanel(name, canMove, onMove, onHide, onAppearance, onAll, onClose) { first, leave ->
    SettingsLockGate(onCancel = { leave(onClose) }) {
        LaunchedEffect(Unit) { repeat(FOCUS_TRIES) { if (first.requestFocusAfterFrames()) return@LaunchedEffect } }
        CompositionLocalProvider(LocalViewModelStoreOwner provides rememberPanelStoreOwner()) {
            SideMenuPageSettings(page, first, pageOwner, onOpen = { route -> leave { onOpen(route) } }, onAll = { leave(onAll) })
        }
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

/** The panel itself, round any [rows]. Whatever closes it goes through leave, which slides the page back first. */
@Composable
internal fun SidebarPanel(
    name: String,
    canMove: Boolean,
    onMove: () -> Unit,
    onHide: () -> Unit,
    onAppearance: () -> Unit,
    onAll: () -> Unit,
    onClose: () -> Unit,
    rows: @Composable (first: FocusRequester, leave: (then: () -> Unit) -> Unit) -> Unit
) = SettingsTheme {
    var leaving by remember { mutableStateOf<(() -> Unit)?>(null) }
    val leave = { then: () -> Unit -> if (leaving == null) leaving = then }
    val motion = NuvioMotion.tokens
    LaunchedEffect(leaving) {
        val then = leaving
        if (then == null) {
            repeat(2) { withFrameNanos { } } // The page may have just been opened: its first frame is a long one
            SidebarPanelPush.slideTo(1f, motion.durations.medium, motion.easings.emphasized)
        } else {
            SidebarPanelPush.slideTo(0f, motion.durations.medium, motion.easings.standard)
            then()
        }
    }
    DisposableEffect(Unit) { onDispose { SidebarPanelPush.reset() } }
    Dialog(onDismissRequest = { leave(onClose) }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        StillWindow(barHidden = true)
        (LocalView.current.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) // The page beside it is what the settings change
        AmbientDialogEffect { leave(onClose) }
        val first = remember { FocusRequester() }
        val width = sidebarPanelWidth()
        val away = with(LocalDensity.current) { width.toPx() } * if (isRtlLayout()) 1 else -1
        val corner = NuvioTheme.skin.parts.dialogCorner
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { leave(onClose) } } // Beside the panel
                .ignoreHeldSelect()
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    if (native.keyCode != AndroidKeyEvent.KEYCODE_HOME) return@onPreviewKeyEvent false
                    if (native.action == AndroidKeyEvent.ACTION_UP) leave(onClose)
                    true
                }
        ) {
            Column(
                Modifier.align(Alignment.CenterStart).width(width).fillMaxHeight()
                    .graphicsLayer { translationX = (1f - SidebarPanelPush.share) * away }
                    .skinPanel(RoundedCornerShape(topEnd = corner, bottomEnd = corner), fill = NuvioTheme.colors.Background)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(top = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.sm)
            ) {
                Text(
                    sidebarLabelText(name),
                    Modifier.padding(horizontal = NuvioTheme.spacing.lg).spokenHeading(),
                    inlineContent = sidebarLabelInline(NuvioTheme.colors.TextPrimary),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val scroll = rememberScrollState()
                val room = with(LocalDensity.current) { NuvioTheme.spacing.sm.toPx() }
                val scrolling = remember(room) { ScrollWithRoom(room) }
                val gap = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                CompositionLocalProvider(LocalNarrowMenu provides true, LocalBringIntoViewSpec provides scrolling) {
                    Column(
                        // The room at the sides is for the highlighted row, which grows a little.
                        Modifier.weight(1f).listEdgeFade(scroll).verticalScroll(scroll)
                            .padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
                        verticalArrangement = gap
                    ) { rows(first, leave) }
                    Column(Modifier.padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm), verticalArrangement = gap) {
                        NuvioMenuRow(stringResource(R.string.appearance_title), { leave(onAppearance) })
                        AllSettingsRow { leave(onAll) }
                        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                            NuvioMenuRow(stringResource(R.string.app_action_move), { leave(onMove) }, Modifier.weight(1f), enabled = canMove)
                            NuvioMenuRow(stringResource(R.string.panel_hide), { leave(onHide) }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** Scrolls the highlighted row [room] past the edge, so its growth isn't cut off there. */
private class ScrollWithRoom(private val room: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        offset < room -> offset - room
        offset + size + room > containerSize -> offset + size + room - containerSize
        else -> 0f
    }
}

private const val FOCUS_TRIES = 20
