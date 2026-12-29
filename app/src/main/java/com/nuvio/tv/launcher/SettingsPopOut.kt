package com.nuvio.tv.launcher

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.LegacySidebarButton
import com.nuvio.tv.R
import com.nuvio.tv.SIDE_BAR_INSET
import com.nuvio.tv.SidebarNavigationItem
import com.nuvio.tv.ui.components.LocalNarrowHint
import com.nuvio.tv.ui.components.SettingSpot
import com.nuvio.tv.ui.components.listEdgeFade
import com.nuvio.tv.ui.components.settingSpot
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.isRtlLayout
import kotlinx.coroutines.delay

/**
 * The side menu's icons with the settings of the highlighted one beside them (see [SidebarSettingsPanel], which says what
 * those are): [settings] gets the entry, whether they have been gone into, what to highlight first then, and a way to
 * another entry. [picture] stands beside its name.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PopOut(
    entries: List<PopOutEntry>,
    modern: Boolean,
    asked: String,
    onPage: (String) -> Unit,
    picture: @Composable (PopOutEntry) -> Unit = {},
    settings: @Composable (entry: PopOutEntry, entered: Boolean, first: FocusRequester, go: (String) -> Unit) -> Unit
) {
    val all = remember(entries) { entries.filter { it.app == null } + POP_OUT_GEAR }
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    fun requester(id: String) = requesters.getOrPut(id) { FocusRequester() }
    var highlighted by remember { mutableStateOf(asked) }
    var shownId by remember { mutableStateOf(asked) }
    val shown = all.firstOrNull { it.id == shownId } ?: all.first()
    var entered by remember { mutableStateOf(false) }
    var entering by remember { mutableIntStateOf(0) }
    val first = remember(shown.id) { FocusRequester() }
    val beside = remember { FocusRequester() }
    val rtl = isRtlLayout()

    fun enter(id: String) {
        highlighted = id
        shownId = id
        entered = true
        entering++
        all.firstOrNull { it.id == id }?.page?.let(onPage)
    }

    LaunchedEffect(asked) {
        highlighted = asked
        shownId = asked
        requester(shown.id).requestFocusAfterFrames()
    }
    // Passing over an icon doesn't build its settings, which would hold up the next step.
    LaunchedEffect(highlighted) {
        if (highlighted == shownId) return@LaunchedEffect
        delay(SETTLE_MS)
        shownId = highlighted
    }
    LaunchedEffect(entering) {
        if (entering == 0) return@LaunchedEffect
        repeat(FOCUS_TRIES) { if (first.requestFocusAfterFrames()) return@LaunchedEffect }
        runCatching { beside.requestFocus() }
    }

    var out by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { out = true }
    val rows = sidebarPanelWidth() - POP_OUT_ICONS
    val away = with(LocalDensity.current) { rows.toPx() } * if (rtl) 1 else -1
    val corner = NuvioTheme.skin.parts.dialogCorner
    Box(Modifier.width(sidebarPanelWidth()).fillMaxHeight()) {
        // The panel grows out from under the icons, which stay put.
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { translationX = (1f - SidebarPanelPush.share) * away; alpha = appear() }
                .skinPanel(RoundedCornerShape(topEnd = corner, bottomEnd = corner), fill = NuvioTheme.colors.Background)
        )
        Column(
            Modifier.width(POP_OUT_ICONS).fillMaxHeight()
                .graphicsLayer { alpha = appear() }
                .settingSpot(SettingSpot.SIDE_MENU)
                .padding(vertical = NuvioTheme.spacing.sm)
                .focusProperties { onEnter = { requester(shown.id).requestFocus() } }
                .focusGroup()
                .onFocusChanged { if (it.hasFocus) entered = false }
                .onPreviewKeyEvent { event ->
                    if (event.key != (if (rtl) Key.DirectionLeft else Key.DirectionRight)) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) enter(highlighted)
                    true
                }
        ) {
            val inSight = remember { BringIntoViewRequester() }
            val growing = NuvioMotion.tokens.durations.medium
            LaunchedEffect(Unit) { delay(growing.toLong()); inSight.bringIntoView() } // The ones above it came in and moved it down
            @Composable
            fun Icon(entry: PopOutEntry, modifier: Modifier = Modifier) = PopOutIcon(
                entry, modern, selected = entry.id == shown.id,
                modifier.then(if (entry.app == null) Modifier.focusRequester(requester(entry.id)) else Modifier)
                    .then(if (entry.id == shown.id) Modifier.bringIntoViewRequester(inSight) else Modifier)
                    .onFocusChanged { if (it.isFocused) highlighted = entry.id }
            ) { if (entry.app == null) enter(entry.id) }

            val scroll = rememberScrollState()
            CompositionLocalProvider(LocalBringIntoViewSpec provides rememberScrollWithRoom()) {
                Column(Modifier.weight(1f).listEdgeFade(scroll).verticalScroll(scroll).padding(vertical = 4.dp)) {
                    entries.forEach { entry ->
                        key(entry.id) {
                            AnimatedVisibility(
                                visible = if (entry.app != null) !out else out || !entry.added,
                                enter = expandVertically(tween(growing)) + fadeIn(tween(growing)),
                                exit = shrinkVertically(tween(growing)) + fadeOut(tween(growing))
                            ) { Column { if (entry.line) MenuLine(); Icon(entry); if (entry.lineBelow) MenuLine() } }
                        }
                    }
                }
            }
            Icon(POP_OUT_GEAR)
        }
        Box(Modifier.align(Alignment.CenterEnd).width(rows).fillMaxHeight().clipToBounds()) {
            Column(
                Modifier.fillMaxSize()
                    .graphicsLayer { translationX = (1f - SidebarPanelPush.share) * away; alpha = SidebarPanelPush.share }
                    .focusRequester(beside)
                    .focusGroup()
                    .onFocusChanged { if (it.hasFocus) entered = true }
                    .padding(top = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.sm)
            ) {
                key(shown.id) {
                    // Back goes from the settings to their icon, unless one of them has a Back of its own.
                    androidx.activity.compose.BackHandler(enabled = entered) { runCatching { requester(shown.id).requestFocus() } }
                    val hint = remember { mutableStateOf<String?>(null) }
                    Row(Modifier.fillMaxWidth().padding(end = NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { PanelTitle(shown.look().name) }
                        picture(shown)
                    }
                    Box(Modifier.weight(1f)) {
                        CompositionLocalProvider(LocalNarrowHint provides hint) { settings(shown, entered, first) { enter(it) } }
                    }
                    PanelFoot(hint.value.takeIf { entered })
                }
            }
        }
    }
}

/** What the highlighted setting does, under the settings and always as high, so they don't move. */
@Composable
private fun PanelFoot(text: String?) = Column(
    Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.md + NuvioTheme.spacing.sm), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
) {
    Box(Modifier.fillMaxWidth().height(NuvioTheme.spacing.hairline).background(NuvioTheme.colors.TextPrimary.copy(alpha = if (text == null) 0f else 0.14f)))
    Text(text.orEmpty(), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, minLines = 3, maxLines = 3, overflow = TextOverflow.Ellipsis)
    Text(
        if (text == null) "" else stringResource(R.string.setting_about_hold), style = MaterialTheme.typography.labelSmall,
        color = NuvioTheme.colors.TextTertiary, maxLines = 1
    )
}

/** They are there almost at once: the side menu under them has the same icons in the same place. */
private fun appear() = (SidebarPanelPush.share * 5f).coerceAtMost(1f)

/** As the side menu draws its own thin line. */
@Composable
private fun MenuLine() = Box(
    Modifier.fillMaxWidth().padding(horizontal = SIDE_BAR_INSET * 2, vertical = 5.dp).height(1.dp)
        .background(NuvioTheme.colors.TextPrimary.copy(alpha = 0.14f))
)

/** One icon, drawn by the side menu that is in use and at its full size. */
@Composable
private fun PopOutIcon(entry: PopOutEntry, modern: Boolean, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val look = entry.look()
    val place = modifier.padding(horizontal = SIDE_BAR_INSET, vertical = 2.dp).width(NuvioTheme.sizes.avatars.md)
    if (modern) SidebarNavigationItem(
        label = look.name, iconRes = look.iconRes, icon = look.icon, appIcon = entry.app?.appIcon, appIconGlyph = entry.app?.appIconGlyph == true,
        isApp = entry.app != null, selected = selected, focusEnabled = entry.app == null, labelAlpha = 1f, iconScale = 1f,
        onFocusChanged = {}, modifier = place, iconOnly = true, onClick = onClick
    ) else LegacySidebarButton(
        label = look.name, iconRes = look.iconRes, icon = look.icon, selected = selected, expanded = entry.app == null,
        modifier = place, launcherItem = entry.app, iconOnly = true, onClick = onClick
    )
}

/** How wide the icons are: as the closed side menu at the screen's edge. */
internal val POP_OUT_ICONS = NuvioTheme.sizes.avatars.md + SIDE_BAR_INSET * 2

private const val SETTLE_MS = 180L
private const val FOCUS_TRIES = 20
