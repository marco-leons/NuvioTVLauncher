package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.nuvio.tv.core.launcher.LauncherInFront
import kotlinx.coroutines.delay
import java.time.LocalTime
import kotlin.random.Random

private const val STARS = 90
private const val LOOK_AGAIN_MS = 5 * 60_000L

/** The sky at one moment: its colours from the top down to the horizon, and how bright the stars are (0..1). */
internal data class SkyLook(val top: Color, val middle: Color, val horizon: Color, val stars: Float)

// Kept dark enough for the text on it.
private val NIGHT = SkyLook(Color(0xFF04060F), Color(0xFF0A1024), Color(0xFF141C38), 1f) // theme-check: ok: a painted sky
private val DAWN = SkyLook(Color(0xFF16203F), Color(0xFF513C5C), Color(0xFFA0604F), 0.15f) // theme-check: ok: a painted sky
private val DAY = SkyLook(Color(0xFF123A66), Color(0xFF235C8C), Color(0xFF4B86A8), 0f) // theme-check: ok: a painted sky
private val DUSK = SkyLook(Color(0xFF141634), Color(0xFF4D2A52), Color(0xFF9C4A3C), 0.25f) // theme-check: ok: a painted sky

/** What the sky is like at which minute of the day; between two of them it changes evenly. */
private val COURSE = listOf(0 to NIGHT, 330 to NIGHT, 420 to DAWN, 540 to DAY, 1020 to DAY, 1170 to DUSK, 1290 to NIGHT, 1440 to NIGHT)

internal fun skyAt(minuteOfDay: Int): SkyLook {
    val at = minuteOfDay.coerceIn(0, 1439)
    val i = COURSE.indexOfLast { it.first <= at }
    val (from, a) = COURSE[i]
    val (to, b) = COURSE[i + 1]
    val part = (at - from).toFloat() / (to - from)
    return SkyLook(lerp(a.top, b.top, part), lerp(a.middle, b.middle, part), lerp(a.horizon, b.horizon, part), a.stars + (b.stars - a.stars) * part)
}

/** The minute of the day (0 to 1439), looked at again every few minutes. */
@Composable
internal fun rememberMinuteOfDay(): State<Int> = produceState(minuteNow()) {
    while (true) {
        delay(LOOK_AGAIN_MS)
        LauncherInFront.await()
        value = minuteNow()
    }
}

/** The sky as it is at this time of day: blue by day, red in the morning and evening, dark with stars at night. */
@Composable
fun DaySky(modifier: Modifier = Modifier) {
    val minute by rememberMinuteOfDay()
    DaySky(minute, modifier)
}

/** The sky at [minuteOfDay]. */
@Composable
internal fun DaySky(minuteOfDay: Int, modifier: Modifier = Modifier) {
    Spacer(modifier.fillMaxSize().drawWithCache {
        val look = skyAt(minuteOfDay)
        val sky = Brush.verticalGradient(listOf(look.top, look.middle, look.horizon))
        val places = Random(7).let { random -> List(STARS) { Triple(random.nextFloat(), random.nextFloat() * 0.7f, random.nextFloat()) } }
        onDrawBehind {
            drawRect(sky)
            if (look.stars > 0f) places.forEach { (x, y, bright) ->
                drawCircle(Color.White, radius = (0.5f + bright) * density * 0.7f, center = Offset(x * size.width, y * size.height), alpha = look.stars * (0.2f + 0.6f * bright)) // theme-check: ok: stars
            }
        }
    })
}

private fun minuteNow(): Int = LocalTime.now().let { it.hour * 60 + it.minute }
