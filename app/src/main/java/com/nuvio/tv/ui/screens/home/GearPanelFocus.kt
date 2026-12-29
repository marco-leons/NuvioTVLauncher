package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.toSize
import com.nuvio.tv.ui.util.tryRequestFocus

/**
 * The arrows in the gear panel. Its lines have one, two, four or six buttons, so the nearest button isn't always the
 * one straight above or below. Up and Down always go to the next line, to the button in the column the user last picked
 * with Left or Right, so Down and then Up comes back to where it started. Left and Right stay on their line.
 */
internal class GearPanelFocus {
    private class Stop(val requester: FocusRequester) { var coordinates: LayoutCoordinates? = null }

    private val stops = mutableMapOf<Any, Stop>()
    private var current: Any? = null
    private var column = 0f
    private var moving = false

    fun add(key: Any, requester: FocusRequester) { stops[key] = Stop(requester) }

    fun remove(key: Any) { stops -= key; if (current == key) current = null }

    fun placed(key: Any, coordinates: LayoutCoordinates) { stops[key]?.coordinates = coordinates }

    fun focused(key: Any) {
        current = key
        if (!moving) bounds(key)?.let { column = it.left }
    }

    /** Moves the highlight a line up or down; false when there is no line that way (or the highlight isn't on a stop). */
    fun move(down: Boolean): Boolean {
        val from = current?.let(::bounds) ?: return false
        val next = nextStop(from, column, stops.keys.mapNotNull { key -> bounds(key)?.let { key to it } }, down) ?: return false
        moving = true
        return try { stops.getValue(next).requester.tryRequestFocus() } finally { moving = false }
    }

    /** Moves the highlight one button along its line; it stays at the ends. False when it isn't on a stop. */
    fun moveAlong(right: Boolean): Boolean {
        val from = current?.let(::bounds) ?: return false
        val next = nextOnLine(from, stops.keys.mapNotNull { key -> bounds(key)?.let { key to it } }, right) ?: return true
        return stops.getValue(next).requester.tryRequestFocus()
    }

    private fun bounds(key: Any): Rect? = stops[key]?.coordinates?.takeIf { it.isAttached }
        ?.let { Rect(it.localToRoot(Offset.Zero), it.size.toSize()) }
}

/** The stop on the line below (or above) [from] that is at [column], or the nearest one to it on that line. */
internal fun <K> nextStop(from: Rect, column: Float, stops: List<Pair<K, Rect>>, down: Boolean): K? {
    val ahead = stops.filter { (_, it) -> if (down) it.top >= from.bottom else it.bottom <= from.top }
    val nearest = (if (down) ahead.minByOrNull { it.second.top } else ahead.maxByOrNull { it.second.bottom })?.second ?: return null
    return ahead.filter { (_, it) -> it.top < nearest.bottom && it.bottom > nearest.top }
        .minByOrNull { (_, it) -> maxOf(it.left - column, column - it.right, 0f) }?.first
}

/** The stop right after (or before) [from] on its line. */
internal fun <K> nextOnLine(from: Rect, stops: List<Pair<K, Rect>>, right: Boolean): K? {
    val line = stops.filter { (_, it) -> it.top < from.bottom && it.bottom > from.top }
    return if (right) line.filter { it.second.left >= from.right }.minByOrNull { it.second.left }?.first
    else line.filter { it.second.right <= from.left }.maxByOrNull { it.second.right }?.first
}

internal val LocalGearPanelFocus = staticCompositionLocalOf<GearPanelFocus?> { null }

/** Makes this button one the arrows can stop at in the gear panel; nothing anywhere else. */
@Composable
internal fun Modifier.gearStop(): Modifier {
    val focus = LocalGearPanelFocus.current ?: return this
    val key = remember { Any() }
    val requester = remember { FocusRequester() }
    DisposableEffect(focus) {
        focus.add(key, requester)
        onDispose { focus.remove(key) }
    }
    return focusRequester(requester)
        .onGloballyPositioned { focus.placed(key, it) }
        .onFocusChanged { if (it.hasFocus) focus.focused(key) }
}
