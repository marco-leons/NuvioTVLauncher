package com.nuvio.tv.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * While the side menu's settings are open beside a page, the part of the page that the highlighted setting changes is
 * lit up: a page marks its parts with [settingSpot], and SettingSpots.kt says which setting changes which.
 */

/** A part of a page that settings change. */
enum class SettingSpot {
    SIDE_MENU, HOME_BANNER, HOME_ROW_NAMES, HOME_POSTERS, HOME_CONTINUE_WATCHING,
    GUIDE_INFO, GUIDE_PREVIEW, GUIDE_CHANNELS, GUIDE_GROUPS, GUIDE_TIMES,
    APPS, SPORTS_SCORES, SPORTS_VIDEO, CALENDAR_DAYS, NUTUBE_TABS, NUTUBE_VIDEOS
}

/** The part that is lit now, if any, and how brightly: read while drawing only. */
object SettingSpotlight {
    var lit by mutableStateOf<SettingSpot?>(null)
        internal set
    internal var glow by mutableFloatStateOf(0f)
    internal var color by mutableStateOf(Color.Unspecified)
}

/** Lights up what is [SettingSpotlight.lit]: it glows twice, then keeps a quiet line, so the change itself stays easy to see. */
@Composable
internal fun SettingSpotlightEffect() {
    val color = NuvioTheme.colors.Secondary
    SideEffect { SettingSpotlight.color = color }
    LaunchedEffect(SettingSpotlight.lit) {
        if (SettingSpotlight.lit == null) return@LaunchedEffect
        suspend fun to(from: Float, target: Float) =
            animate(from, target, animationSpec = tween(GLOW_MS, easing = FastOutSlowInEasing)) { value, _ -> SettingSpotlight.glow = value }
        to(0f, 1f)
        to(1f, QUIET)
        to(QUIET, 1f)
        to(1f, QUIET)
    }
    DisposableEffect(Unit) { onDispose { SettingSpotlight.lit = null } }
}

/** Marks this as the part of the page called [spot], which lights up while a setting that changes it is highlighted. */
fun Modifier.settingSpot(spot: SettingSpot): Modifier = this then SettingSpotElement(spot)

private data class SettingSpotElement(val spot: SettingSpot) : ModifierNodeElement<SettingSpotNode>() {
    override fun create() = SettingSpotNode(spot)
    override fun update(node: SettingSpotNode) { node.spot = spot }
}

private class SettingSpotNode(var spot: SettingSpot) : Modifier.Node(), DrawModifierNode {
    override fun ContentDrawScope.draw() {
        drawContent()
        if (SettingSpotlight.lit != spot) return
        val glow = SettingSpotlight.glow
        val color = SettingSpotlight.color
        val line = 2.dp.toPx()
        val corner = CornerRadius(12.dp.toPx())
        drawRoundRect(color, cornerRadius = corner, alpha = (glow - QUIET).coerceAtLeast(0f) * 0.3f)
        drawRoundRect(
            color, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), corner, style = Stroke(line), alpha = glow
        )
    }
}

private const val GLOW_MS = 380
private const val QUIET = 0.45f
