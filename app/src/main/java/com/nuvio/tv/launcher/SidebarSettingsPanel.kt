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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavHostController
import androidx.tv.material3.Text
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.NUTUBE_LABEL
import com.nuvio.tv.R
import com.nuvio.tv.sidebarLabelInline
import com.nuvio.tv.sidebarLabelText
import com.nuvio.tv.ui.components.AutoResizeText
import com.nuvio.tv.ui.components.LIST_TOP_FADE
import com.nuvio.tv.ui.components.LocalNarrowHint
import com.nuvio.tv.ui.components.LocalNarrowMenu
import com.nuvio.tv.ui.components.NarrowHint
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.SettingSpotlightEffect
import com.nuvio.tv.ui.components.StillWindow
import com.nuvio.tv.ui.components.listEdgeFade
import com.nuvio.tv.ui.screens.ambient.AmbientDialogEffect
import com.nuvio.tv.ui.screens.settings.LocalRowIcons
import com.nuvio.tv.ui.screens.settings.PageResetScope
import com.nuvio.tv.ui.screens.settings.PopOutPicture
import com.nuvio.tv.ui.screens.settings.PopOutSettings
import com.nuvio.tv.ui.screens.settings.PopOutState
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import com.nuvio.tv.ui.screens.settings.rememberPopOutSettings
import com.nuvio.tv.ui.screens.settings.rememberRowIcons
import com.nuvio.tv.ui.screens.settings.settingsRoundSize
import com.nuvio.tv.ui.screens.settings.settingsTitleStyle
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.SettingsTheme
import com.nuvio.tv.ui.util.ignoreHeldSelect
import com.nuvio.tv.ui.util.isRtlLayout
import com.nuvio.tv.ui.util.spokenHeading

/**
 * How far the settings of a side-menu page have come in, from 0 (away) to 1. The page moves to the right with them
 * ([besidePanel]) and the side menu's names fade as they take their place, so it is read while drawing only.
 */
internal object SidebarPanelPush {
    var share by mutableFloatStateOf(0f)
        private set

    suspend fun slideTo(target: Float, durationMillis: Int, easing: Easing) =
        animate(share, target, animationSpec = tween(durationMillis, easing = easing)) { value, _ -> share = value }

    fun reset() { share = 0f }
}

/** A third of the screen. */
@Composable
internal fun sidebarPanelWidth(): Dp = LocalConfiguration.current.screenWidthDp.dp / 3

/** The page next to a side-menu page's settings: pushed over by them, less the [room] it already left for the side menu. */
@Composable
internal fun Modifier.besidePanel(room: Dp): Modifier {
    val push = with(LocalDensity.current) { (sidebarPanelWidth() - room).toPx() } * if (isRtlLayout()) -1 else 1
    return graphicsLayer { translationX = SidebarPanelPush.share * push }
}

/**
 * All of Settings, coming out of the side menu: its icons stay where they are, the ones pinned for apps go away
 * ([popOutEntries]), and beside them are the settings of the icon that is highlighted. Right or OK goes into those, Back
 * goes back to the icons and then away. It pushes the page over, so a change shows at once. What isn't about a page is
 * behind the arrow at the bottom, and has the whole screen.
 *
 * [menu]: what the side menu shows, [modern]: which of the two it is. [asked]: the [PopOutEntry] to open at. [pageOwner]:
 * the page itself once it's there, see [PopOutSettings]. [onPage]: its settings are gone into, so it comes up beside
 * them. [onOpen]: a row leads to a screen of its own, given the entry it was picked in.
 */
@Composable
internal fun SidebarSettingsPanel(
    menu: List<DrawerItem>,
    modern: Boolean,
    asked: String,
    canMove: (String) -> Boolean,
    pageOwner: (String) -> ViewModelStoreOwner?,
    onPage: (String) -> Unit,
    onMove: (String) -> Unit,
    onHide: (String) -> Unit,
    onAdd: (String) -> Unit,
    onOpen: (entry: String, go: (NavHostController) -> Unit) -> Unit,
    onClose: () -> Unit
) = PopOutFrame(onClose) { leave ->
    val settings = rememberPopOutSettings() ?: return@PopOutFrame
    CompositionLocalProvider(LocalViewModelStoreOwner provides rememberPanelStoreOwner()) {
        PopOut(
            entries = remember(menu, settings.visible) { popOutEntries(menu, settings.visible) }, modern = modern, asked = popOutEntryAt(asked), onPage = onPage
        ) { entry, entered, first, go ->
            SettingsLockGate(onCancel = { leave(onClose) }) {
                PopOutPane(
                    entry, settings, entered, first, canMove, pageOwner, onMove = { leave { onMove(it) } }, onHide = { leave { onHide(it) } }, onAdd = onAdd,
                    onEntry = { go(popOutEntryAt(it)) }, onOpen = { open -> leave { onOpen(entry.id, open) } }, onLeave = { then -> leave { onClose(); then() } }
                )
            }
        }
    }
}

/** The settings of one [entry] under its name, and beside that what can be done with a page: Move and Hide in the menu, or Add to it, and Reset. */
@Composable
internal fun PopOutPane(
    entry: PopOutEntry,
    settings: PopOutState,
    entered: Boolean,
    first: FocusRequester,
    canMove: (String) -> Boolean,
    pageOwner: (String) -> ViewModelStoreOwner?,
    onMove: (String) -> Unit,
    onHide: (String) -> Unit,
    onAdd: (String) -> Unit,
    onEntry: (String) -> Unit,
    onOpen: (go: (NavHostController) -> Unit) -> Unit,
    onLeave: (then: () -> Unit) -> Unit
) = Column(Modifier.fillMaxSize()) {
    val page = entry.page
    val settingsOf: @Composable () -> Unit = { PopOutSettings(entry, settings, entered, first, page?.let(pageOwner), onEntry, onOpen, onLeave) }
    // A page of Settings has its own name on top.
    if (entry.isSettings) return@Column Box(Modifier.fillMaxSize().padding(horizontal = NuvioTheme.spacing.xl)) {
        PageResetScope(entry.id) { reset, times ->
            key(times) { settingsOf() }
            if (reset != null) Box(Modifier.align(Alignment.TopEnd).padding(top = NuvioTheme.spacing.xs)) { ResetButton(reset) }
        }
    }
    PageResetScope(entry.id) { reset, times ->
        Row(
            Modifier.fillMaxWidth().padding(top = NuvioTheme.spacing.xs, end = NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            Box(Modifier.weight(1f)) { PanelTitle(entry.look().name) }
            PopOutPicture(entry)
            if (page != null && !entry.added) {
                TitleButton(Icons.Default.SwapVert, stringResource(R.string.app_action_move), stringResource(R.string.panel_move_about), canMove(page)) { onMove(page) }
                TitleButton(Icons.Default.VisibilityOff, stringResource(R.string.panel_hide), stringResource(R.string.panel_hide_about)) { onHide(page) }
            } else if (page != null) NuvioActionButton(stringResource(R.string.popout_add_page), { onAdd(page) }, icon = Icons.Default.Add, primary = true)
            if (reset != null) ResetButton(reset)
        }
        Box(Modifier.weight(1f).then(if (entry.low) Modifier.fillMaxWidth(WIDE_ROWS) else Modifier)) { key(times) { settingsOf() } }
    }
}

/** How much of the whole screen the rows of a page take there: any wider and a row's value is far from its name. */
private const val WIDE_ROWS = 0.62f

@Composable
private fun ResetButton(onReset: () -> Unit) =
    TitleButton(Icons.Default.RestartAlt, stringResource(R.string.popout_reset), stringResource(R.string.popout_reset_about), onClick = onReset)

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

/** The window the settings are in, at the screen's edge. What closes it goes through leave, which slides the page back first. */
@Composable
internal fun PopOutFrame(onClose: () -> Unit, content: @Composable (leave: (then: () -> Unit) -> Unit) -> Unit) = SettingsTheme {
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
            CompositionLocalProvider(LocalNarrowMenu provides true, LocalRowIcons provides rememberRowIcons()) {
                SettingSpotlightEffect()
                content(leave)
            }
        }
    }
}

/** A page's name over its settings: a long one is a little smaller, so it's never cut off. */
@Composable
internal fun PanelTitle(name: String) {
    val room = Modifier.padding(start = NuvioTheme.spacing.md + NuvioTheme.spacing.sm, end = NuvioTheme.spacing.sm).spokenHeading()
    if (NUTUBE_LABEL !in name) return AutoResizeText(name, NuvioTheme.colors.TextPrimary, room, settingsTitleStyle())
    Text(sidebarLabelText(name), room, inlineContent = sidebarLabelInline(NuvioTheme.colors.TextPrimary), style = settingsTitleStyle(), color = NuvioTheme.colors.TextPrimary, maxLines = 1)
}

/** A round button beside a page's name. What it does, [about], stands at the panel's bottom while it is highlighted. */
@Composable
private fun TitleButton(icon: ImageVector, name: String, about: String, enabled: Boolean = true, onClick: () -> Unit) {
    val hints = LocalNarrowHint.current
    NuvioRoundButton(
        icon, name, onClick, Modifier.onFocusChanged { if (it.isFocused) hints?.value = NarrowHint(about, more = false) },
        enabled = enabled, size = settingsRoundSize()
    )
}

/** The settings, which scroll in the room there is; [content] gets how high that is. */
@Composable
internal fun ScrollingRows(content: @Composable ColumnScope.(room: Dp) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val scroll = rememberScrollState()
    val high = maxHeight
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberScrollWithRoom()) {
        Column(
            // The room at the sides is for the highlighted row, which grows a little.
            Modifier.fillMaxSize().listEdgeFade(scroll).verticalScroll(scroll).padding(NuvioTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) { content(high) }
    }
}

@Composable
internal fun rememberScrollWithRoom(): BringIntoViewSpec {
    val room = with(LocalDensity.current) { LIST_TOP_FADE.toPx() }
    return remember(room) { ScrollWithRoom(room) }
}

/** Scrolls the highlighted row [room] past the edge, so it stands clear of the fade there: less if there isn't that much on both sides of it. */
private class ScrollWithRoom(private val room: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val clear = room.coerceAtMost((containerSize - size) / 2).coerceAtLeast(0f)
        return when {
            offset < clear -> offset - clear
            offset + size + clear > containerSize -> if (size > containerSize) 0f else offset + size + clear - containerSize
            else -> 0f
        }
    }
}
