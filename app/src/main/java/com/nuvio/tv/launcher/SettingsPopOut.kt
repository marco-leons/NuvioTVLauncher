package com.nuvio.tv.launcher

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.LegacySidebarButton
import com.nuvio.tv.R
import com.nuvio.tv.SIDE_BAR_INSET
import com.nuvio.tv.SidebarNavigationItem
import com.nuvio.tv.ui.components.LocalNarrowHint
import com.nuvio.tv.ui.components.LocalNarrowMenu
import com.nuvio.tv.ui.components.NarrowHint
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
 * another entry. An arrow at the bottom ([POP_OUT_MORE]) brings the other icons, whose settings grow over the whole screen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PopOut(
    entries: List<PopOutEntry>,
    modern: Boolean,
    asked: String,
    onPage: (String) -> Unit,
    settings: @Composable (entry: PopOutEntry, entered: Boolean, first: FocusRequester, go: (String) -> Unit) -> Unit
) {
    val all = remember(entries) { entries.filter { it.app == null } + POP_OUT_MORE + POP_OUT_FIND + POP_OUT_SEARCH }
    fun entryOf(id: String) = all.firstOrNull { it.id == id } ?: all.first()
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    fun requester(id: String) = requesters.getOrPut(id) { FocusRequester() }
    val start = entryOf(asked)
    var shownId by remember { mutableStateOf(start.id) }
    val shown = entryOf(shownId)
    var low by remember { mutableStateOf(start.low) }
    fun iconOf(id: String) = if (id == POP_OUT_SEARCH.id && !low) POP_OUT_FIND.id else entryOf(id).let { it.parent ?: it.id }
    var highlighted by remember { mutableStateOf(iconOf(start.id)) }
    /** The page of settings that was open in the entry shown now: its row is highlighted again. */
    var cameFrom by remember { mutableStateOf<String?>(null) }
    var entered by remember { mutableStateOf(false) }
    var entering by remember { mutableIntStateOf(0) }
    var toIcon by remember { mutableIntStateOf(0) }
    val first = remember(shown.id) { FocusRequester() }
    val beside = remember { FocusRequester() }
    val rtl = isRtlLayout()

    /** The other half of the icons, with [id] highlighted. */
    fun turn(toLow: Boolean, id: String) {
        low = toLow
        highlighted = id
        shownId = id
        entered = false
        toIcon++
    }

    fun enter(id: String) {
        when (id) {
            POP_OUT_MORE.id -> return turn(true, all.first { it.low }.id)
            POP_OUT_LESS.id -> return turn(false, POP_OUT_MORE.id)
        }
        val entry = if (id == POP_OUT_FIND.id) POP_OUT_SEARCH else entryOf(id)
        cameFrom = shownId.takeIf { entryOf(it).parent == entry.id }
        if (entry.id != POP_OUT_SEARCH.id) low = entry.low // It is at the bottom of both halves
        highlighted = iconOf(entry.id)
        shownId = entry.id
        entered = true
        entering++
        if (!entry.low) (entry.page ?: entry.parent?.let { entryOf(it).page })?.let(onPage)
    }

    LaunchedEffect(asked) {
        val entry = entryOf(asked)
        low = entry.low
        highlighted = iconOf(entry.id)
        shownId = entry.id
        if (entry.parent != null) { entered = true; entering++ } else toIcon++
    }
    // A page that was just put in the menu, or taken off it, is on the other half now.
    LaunchedEffect(entries) {
        if (shown.id == POP_OUT_SEARCH.id || shown.low == low) return@LaunchedEffect
        turn(shown.low, iconOf(shown.id))
    }
    // Passing over an icon doesn't build its settings, which would hold up the next step.
    LaunchedEffect(highlighted) {
        if (highlighted == iconOf(shownId) || highlighted == POP_OUT_LESS.id) return@LaunchedEffect
        delay(SETTLE_MS)
        cameFrom = null
        shownId = highlighted
    }
    LaunchedEffect(toIcon) {
        if (toIcon == 0) return@LaunchedEffect
        repeat(FOCUS_TRIES) { if (requester(highlighted).requestFocusAfterFrames()) return@LaunchedEffect }
    }
    LaunchedEffect(entering) {
        if (entering == 0) return@LaunchedEffect
        repeat(FOCUS_TRIES) { if (first.requestFocusAfterFrames()) return@LaunchedEffect }
        runCatching { beside.requestFocus() }
    }

    var out by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { out = true }
    val motion = NuvioMotion.tokens
    val growing = motion.durations.medium
    /** How far the settings have grown from a third of the screen to all of it. */
    val whole by animateFloatAsState(if (shown.low) 1f else 0f, tween(growing, easing = motion.easings.emphasized), label = "popOutWhole")
    val narrow = sidebarPanelWidth()
    val wide = LocalConfiguration.current.screenWidthDp.dp
    val rows = (if (shown.low) wide else narrow) - POP_OUT_ICONS
    val away = with(LocalDensity.current) { (narrow - POP_OUT_ICONS).toPx() } * if (rtl) 1 else -1
    val corner = NuvioTheme.skin.parts.dialogCorner
    Box(Modifier.width(if (shown.low || whole > 0f) wide else narrow).fillMaxHeight()) {
        // The panel grows out from under the icons, which stay put.
        Box(
            Modifier
                .layout { measurable, constraints ->
                    val width = lerp(narrow, wide, whole).roundToPx()
                    val panel = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                    layout(width, panel.height) { panel.place(0, 0) }
                }
                .fillMaxHeight()
                .graphicsLayer { translationX = (1f - SidebarPanelPush.share) * away; alpha = appear() }
                .skinPanel(RoundedCornerShape(topEnd = corner * (1f - whole), bottomEnd = corner * (1f - whole)), fill = NuvioTheme.colors.Background)
        )
        Column(
            Modifier.width(POP_OUT_ICONS).fillMaxHeight()
                .graphicsLayer { alpha = appear() }
                .settingSpot(SettingSpot.SIDE_MENU)
                .padding(vertical = NuvioTheme.spacing.sm)
                .focusProperties { onEnter = { requester(iconOf(shown.id)).requestFocus() } }
                .focusGroup()
                .onFocusChanged { if (it.hasFocus) entered = false }
                .onPreviewKeyEvent { event ->
                    if (event.key != (if (rtl) Key.DirectionLeft else Key.DirectionRight)) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) enter(highlighted)
                    true
                }
        ) {
            @Composable
            fun Icon(entry: PopOutEntry, modifier: Modifier = Modifier) = PopOutIcon(
                entry, modern, selected = entry.id == iconOf(shown.id),
                modifier.then(if (entry.app == null) Modifier.focusRequester(requester(entry.id)) else Modifier)
                    .onFocusChanged { if (it.isFocused) highlighted = entry.id }
            ) { if (entry.app == null) enter(entry.id) }

            // The other half slides in from where its arrow points.
            AnimatedContent(
                low,
                transitionSpec = {
                    val down = if (targetState) 1 else -1
                    (slideInVertically(tween(growing, easing = motion.easings.emphasized)) { it * down } + fadeIn(tween(growing))) togetherWith
                        (slideOutVertically(tween(growing, easing = motion.easings.emphasized)) { -it * down } + fadeOut(tween(growing)))
                },
                modifier = Modifier.weight(1f).clipToBounds(),
                label = "popOutIcons"
            ) { half ->
                // Back goes from the other icons to the arrow they came from.
                androidx.activity.compose.BackHandler(enabled = half && low && !entered) { enter(POP_OUT_LESS.id) }
                Column {
                    val inSight = remember { BringIntoViewRequester() }
                    LaunchedEffect(Unit) { delay(growing.toLong()); inSight.bringIntoView() } // The ones above it came in and moved it down
                    if (half) Icon(POP_OUT_LESS)
                    if (half) MenuLine()
                    val scroll = rememberScrollState()
                    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberScrollWithRoom()) {
                        Column(Modifier.weight(1f).listEdgeFade(scroll).verticalScroll(scroll).padding(vertical = NuvioTheme.spacing.xs)) {
                            val icons = entries.filter { it.parent == null && it.low == half }
                            icons.forEach { entry ->
                                key(entry.id) {
                                    AnimatedVisibility(
                                        visible = half || if (entry.app != null) !out else out || !entry.added,
                                        enter = expandVertically(tween(growing)) + fadeIn(tween(growing)),
                                        exit = shrinkVertically(tween(growing)) + fadeOut(tween(growing))
                                    ) {
                                        Column {
                                            if (entry.line && entry != icons.first()) MenuLine()
                                            Icon(entry, if (entry.id == iconOf(shown.id)) Modifier.bringIntoViewRequester(inSight) else Modifier)
                                            if (entry.lineBelow) MenuLine()
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Icon(if (half) POP_OUT_SEARCH else POP_OUT_FIND)
                    if (!half) Icon(POP_OUT_MORE)
                }
            }
        }
        Box(Modifier.padding(start = POP_OUT_ICONS).width(rows).fillMaxHeight().clipToBounds()) {
            Column(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        translationX = (1f - SidebarPanelPush.share) * away
                        alpha = SidebarPanelPush.share * if (shown.low) whole else 1f - whole
                    }
                    .focusRequester(beside)
                    .focusGroup()
                    .onFocusChanged { if (it.hasFocus) entered = true }
                    .padding(top = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.sm)
            ) {
                key(shown.id) {
                    // Back goes from the settings to what they came from, unless one of them has a Back of its own.
                    androidx.activity.compose.BackHandler(enabled = entered) {
                        if (iconOf(shown.id) == POP_OUT_FIND.id) turn(false, POP_OUT_FIND.id)
                        else shown.parent?.let(::enter) ?: runCatching { requester(shown.id).requestFocus() }
                    }
                    val hint = remember { mutableStateOf<NarrowHint?>(null) }
                    Box(Modifier.weight(1f)) {
                        CompositionLocalProvider(LocalNarrowHint provides hint, LocalCameFrom provides cameFrom, LocalNarrowMenu provides !shown.isSettings, LocalPopOutEntries provides entries) {
                            settings(shown, entered, first) { enter(it) }
                        }
                    }
                    if (!shown.isSettings) PanelFoot(hint.value.takeIf { entered })
                }
            }
        }
    }
}

/** The [PopOutPart] that was just open, whose row takes the highlight back; null: the first row does. */
internal val LocalCameFrom = compositionLocalOf<String?> { null }

/** Everything that has an icon or a page here ([popOutEntries]). */
internal val LocalPopOutEntries = compositionLocalOf<List<PopOutEntry>> { emptyList() }

/** What the highlighted setting does, under the settings and always as high, so they don't move. */
@Composable
private fun PanelFoot(hint: NarrowHint?) = Column(
    Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.md + NuvioTheme.spacing.sm), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
) {
    Box(Modifier.fillMaxWidth().height(NuvioTheme.spacing.hairline).background(NuvioTheme.colors.TextPrimary.copy(alpha = if (hint == null) 0f else 0.14f)))
    Text(hint?.text.orEmpty(), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, minLines = 3, maxLines = 3, overflow = TextOverflow.Ellipsis)
    Text(
        if (hint?.more != true) "" else stringResource(R.string.setting_about_hold), style = MaterialTheme.typography.labelSmall,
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

/** One icon, drawn by the side menu that is in use: a little smaller, so that the arrow fits under them. */
@Composable
private fun PopOutIcon(entry: PopOutEntry, modern: Boolean, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val look = entry.look()
    val place = modifier.padding(horizontal = (POP_OUT_ICONS - ICON_WIDE) / 2, vertical = 2.dp).width(ICON_WIDE).height(ICON_HIGH)
    if (modern) SidebarNavigationItem(
        label = look.name, iconRes = look.iconRes, icon = look.icon, appIcon = entry.app?.appIcon, appIconGlyph = entry.app?.appIconGlyph == true,
        isApp = entry.app?.appPackage != null, selected = selected, focusEnabled = entry.app == null, labelAlpha = 1f, iconScale = 1f,
        onFocusChanged = {}, modifier = place, iconOnly = true, onClick = onClick
    ) else LegacySidebarButton(
        label = look.name, iconRes = look.iconRes, icon = look.icon, selected = selected, expanded = entry.app == null,
        modifier = place, launcherItem = entry.app, iconOnly = true, onClick = onClick
    )
}

/** How wide the icons are: as the closed side menu at the screen's edge. */
internal val POP_OUT_ICONS = NuvioTheme.sizes.avatars.md + SIDE_BAR_INSET * 2

private val ICON_WIDE = 42.dp
private val ICON_HIGH = 34.dp

private const val SETTLE_MS = 180L
private const val FOCUS_TRIES = 20
