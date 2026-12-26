package com.nuvio.tv.ui.screens.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.nuvio.tv.core.today.MapTile
import com.nuvio.tv.core.today.RadarFrame
import com.nuvio.tv.core.today.RainRadar
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.components.skinShape
import kotlinx.coroutines.delay
import java.time.Instant
import kotlin.math.floor

/**
 * The rain of the last two hours over a street map with [place] in its middle, in [modifier]'s room. [load] gets a tile's
 * picture. [moving] false shows only the newest one, for boxes that are short of power.
 */
@Composable
internal fun RadarMap(frames: List<RadarFrame>, place: Pair<Double, Double>, load: suspend (String) -> ImageBitmap?, moving: Boolean, modifier: Modifier = Modifier) {
    val shape = skinShape(NuvioTheme.skin.parts.rowCorner)
    BoxWithConstraints(modifier.clip(shape).skinCard(shape, NuvioTheme.colors.BackgroundElevated)) {
        val high = maxHeight / maxWidth
        val rain = remember(place, high) { RainRadar.tiles(place.first, place.second, RAIN_ZOOM, 1f, high) }
        // Its next zoom, whose names are half as big.
        val streets = remember(place, high) { RainRadar.tiles(place.first, place.second, RAIN_ZOOM + 1, 2f, high * 2) }
        val pictures = remember(frames, rain) { mutableStateMapOf<String, ImageBitmap>() }
        var loaded by remember(frames, rain) { mutableStateOf(false) }
        var shown by remember(frames) { mutableIntStateOf(frames.lastIndex) }
        LaunchedEffect(frames, rain, moving) {
            suspend fun get(url: String) { if (url !in pictures) load(url)?.let { pictures[url] = it } }
            streets.forEach { get(it.street) }
            // The newest first: the others are only for the movement.
            (if (moving) frames.asReversed() else frames.takeLast(1)).forEach { frame -> rain.forEach { get(frame.tile(it)) } }
            loaded = true
        }
        LaunchedEffect(frames, loaded, moving) {
            shown = frames.lastIndex
            while (loaded && moving && frames.size > 1) {
                delay(if (shown == frames.lastIndex) LAST_MS else FRAME_MS)
                shown = (shown + 1) % frames.size
            }
        }
        val frame = frames.getOrNull(shown)
        val here = NuvioTheme.colors.Secondary
        val ring = NuvioTheme.colors.OnSecondary
        Canvas(Modifier.fillMaxSize()) {
            streets.forEach { tile -> pictures[tile.street]?.let { draw(it, tile, size.width / 2, GREY) } }
            if (frame != null) rain.forEach { tile -> pictures[frame.tile(tile)]?.let { draw(it, tile, size.width, null) } }
            drawCircle(here, radius = DOT * density)
            drawCircle(ring, radius = DOT * density, style = Stroke(density))
        }
        if (frame != null) Box(
            Modifier.align(Alignment.TopStart).padding(NuvioTheme.spacing.sm).skinCard(shape, NuvioTheme.colors.Background)
                .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs)
        ) { Line(clock(Instant.ofEpochMilli(frame.at))) }
    }
}

private fun DrawScope.draw(picture: ImageBitmap, tile: MapTile, side: Float, filter: ColorFilter?) {
    // Whole pixels, so there is no line between two tiles.
    val left = floor(tile.left * side).toInt()
    val top = floor(tile.top * side).toInt()
    drawImage(
        picture, dstOffset = IntOffset(left, top), colorFilter = filter,
        dstSize = IntSize(floor((tile.left + 1) * side).toInt() - left, floor((tile.top + 1) * side).toInt() - top)
    )
}

/** The map in greys, so that all the colour on it is rain. */
private val GREY = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
private const val RAIN_ZOOM = 6
private const val DOT = 5f
private const val FRAME_MS = 600L
private const val LAST_MS = 2_000L
