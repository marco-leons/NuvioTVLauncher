package com.nuvio.tv.ui.screens.home

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import com.nuvio.tv.core.apps.mainColour
import com.nuvio.tv.livetv.ui.drawGuideBackdrop
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * A dim version of the Live TV guide's glow behind Home: in [colour] when given (an app's or a station's main colour,
 * from [mainColourOf]), else in the theme's colours. A new colour fades in over the last one, as the hero's film and
 * series pictures do. [alpha] is read only while drawing, so a fade of the whole glow recomposes nothing.
 * Fork file, used by [AppsRowBackdrop]; the colour itself comes from core/apps/MainColour.kt.
 *
 * Each glow is painted once into a half-size picture (as the guide does), then only copied: drawn straight from its
 * six full-screen gradients every frame, it took about 100 ms a frame on the Onn (gfxinfo). Built here, not with the
 * guide's resolveBackdrop: that turns plain black on black themes.
 */
@Composable
fun ColourGlow(colour: Color?, modifier: Modifier = Modifier, alpha: () -> Float = { 1f }) {
    val colors = NuvioTheme.colors
    val glow = remember(colour, colors.Secondary, colors.SecondaryVariant) {
        if (colour != null) glowStyle(colour, lerp(colour, Color.Black, 0.35f)) to COLOUR_DIM
        else glowStyle(colors.Secondary, colors.SecondaryVariant) to THEME_DIM
    }
    var under by remember { mutableStateOf<Pair<String, Float>?>(null) }
    var over by remember { mutableStateOf(glow) }
    val blend = remember { Animatable(1f) }
    LaunchedEffect(glow) {
        if (glow == over) return@LaunchedEffect
        under = over
        over = glow
        blend.snapTo(0f)
        blend.animateTo(1f, tween(NuvioMotion.tokens.durations.overlay))
        under = null
    }
    // Painted pictures kept while shown, so a fade doesn't paint the one it fades from again.
    val painted = remember { HashMap<Pair<Pair<String, Float>, IntSize>, ImageBitmap>() }
    Box(
        modifier
            .graphicsLayer {
                this.alpha = alpha()
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .drawWithCache {
                val w = size.width.toInt().coerceAtLeast(1)
                val h = size.height.toInt().coerceAtLeast(1)
                val half = IntSize((w / 2).coerceAtLeast(1), (h / 2).coerceAtLeast(1))
                val from = under
                val to = over
                painted.keys.retainAll { it.second == half && (it.first == from || it.first == to) }
                fun paint(g: Pair<String, Float>) = painted.getOrPut(g to half) {
                    val bw = half.width.toFloat()
                    val bh = half.height.toFloat()
                    ImageBitmap(half.width, half.height).also { bmp ->
                        CanvasDrawScope().draw(this, layoutDirection, Canvas(bmp), Size(bw, bh)) {
                            drawGuideBackdrop(g.first, bw, bh)
                            drawRect(Color.Black.copy(alpha = g.second))
                        }
                    }
                }
                val bottom = from?.let { paint(it) }
                val top = paint(to)
                onDrawBehind {
                    bottom?.let { drawImage(it, dstSize = IntSize(w, h)) }
                    drawImage(top, dstSize = IntSize(w, h), alpha = if (bottom != null) blend.value else 1f)
                }
            }
    )
}

/**
 * The main colour of the art [load] gives, worked out once per [key] (say package and icon): the commonest hue
 * among its colourful pixels. Null for art with none (grey, black and white), or that didn't load.
 */
suspend fun mainColourOf(key: String, load: suspend () -> Bitmap?): Color? {
    val colour = mainColours[key] ?: run {
        val art = load() ?: return null
        val found = withContext(Dispatchers.Default) { mainColour(art) }
        (found ?: Color.Unspecified).also { mainColours[key] = it }
    }
    return colour.takeIf { it != Color.Unspecified }
}

/** Main colours already worked out, by key; [Color.Unspecified] for art that has none. */
private val mainColours = ConcurrentHashMap<String, Color>()

/** The guide's "auto" backdrop key for these colours (as in 1.2.5 beta 8). */
private fun glowStyle(a: Color, b: Color): String {
    fun key(c: Color) = lerp(c, Color.Black, 0.25f).toArgb().toLong() and 0xFFFFFFFFL
    return "auto:${key(a)}:${key(b)}"
}

/** How much the theme's glow is darkened toward black: the guide's own glow is brighter than Nuvio's black pages. */
private const val THEME_DIM = 0.5f

/** Less for a main colour, so it reads (YouTube's red should look red). */
private const val COLOUR_DIM = 0.3f
