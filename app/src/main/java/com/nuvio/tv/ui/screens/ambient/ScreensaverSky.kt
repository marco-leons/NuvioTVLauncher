package com.nuvio.tv.ui.screens.ambient

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.nuvio.tv.ui.components.DaySky
import com.nuvio.tv.ui.components.rememberMinuteOfDay
import com.nuvio.tv.ui.components.skyAt
import com.nuvio.tv.ui.screens.home.HomeWeather
import com.nuvio.tv.ui.screens.home.HomeWeatherRefresher
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** What the weather looks like: how many clouds, how grey the sky is, and what falls. */
internal enum class SkyWeather(val clouds: Int, val grey: Float) {
    CLEAR(1, 0f), PARTLY(4, 0.05f), OVERCAST(9, 0.65f), FOG(5, 0.7f), RAIN(9, 0.75f), SNOW(8, 0.6f)
}

/** Open-Meteo's weather codes (WMO). */
internal fun skyWeather(code: Int): SkyWeather = when (code) {
    0, 1 -> SkyWeather.CLEAR
    2 -> SkyWeather.PARTLY
    45, 48 -> SkyWeather.FOG
    in 71..77, 85, 86 -> SkyWeather.SNOW
    in 51..99 -> SkyWeather.RAIN
    else -> SkyWeather.OVERCAST
}

private const val SUN_UP = 390
private const val SUN_DOWN = 1230
private const val GLOW = 5f
private const val DROPS = 140
private const val FLAKES = 110
private const val HILL_POINTS = 64

/** How far the sun, or at night the moon, is on its way over the sky: 0 rises, 1 sets. */
internal fun skyBodyAt(minute: Int): Pair<Boolean, Float> =
    if (minute in SUN_UP..SUN_DOWN) true to (minute - SUN_UP).toFloat() / (SUN_DOWN - SUN_UP)
    else false to ((minute - SUN_DOWN + 1440) % 1440).toFloat() / (1440 - (SUN_DOWN - SUN_UP))

/** The sky of this moment over hills: the time of day gives its colours and the sun or moon, the weather clouds, rain, snow or fog. */
@Composable
internal fun ScreensaverSky() {
    HomeWeatherRefresher()
    val weather by HomeWeather.now.collectAsState()
    val minute by rememberMinuteOfDay()
    ScreensaverSky(minute, skyWeather(weather?.code ?: 0))
}

@Composable
internal fun ScreensaverSky(minute: Int, weather: SkyWeather) {
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { seconds = (it - start) / 1000f }
    }
    val cloud = remember { bakeCloud() }
    Box(Modifier.fillMaxSize()) {
        DaySky(minuteOfDay = minute)
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val look = skyAt(minute)
            val light = 1f - look.stars
            val grey = lerp(Color(0xFF11151C), Color(0xFF8A95A1), light) // theme-check: ok: a painted sky
            val cloudTint = ColorFilter.tint(lerp(Color(0xFF39435A), Color.White, light), BlendMode.SrcIn) // theme-check: ok: a painted sky
            val ridges = List(3) { hills(size, it) }
            // Farther hills fade into the horizon.
            val ground = listOf(0.35f, 0.6f, 0.82f).map { lerp(lerp(look.horizon, grey, weather.grey), Color(0xFF05080D), it) } // theme-check: ok: a painted sky
            val random = Random(11)
            val clouds = List(weather.clouds) { floatArrayOf((it + random.nextFloat()) / weather.clouds, random.nextFloat() * 0.42f, 0.35f + random.nextFloat() * 0.45f, 0.5f + random.nextFloat()) }
            val falling = List(if (weather == SkyWeather.RAIN) DROPS else if (weather == SkyWeather.SNOW) FLAKES else 0) { floatArrayOf(random.nextFloat(), random.nextFloat(), random.nextFloat()) }
            val mist = Brush.verticalGradient(0.35f to grey.copy(alpha = 0f), 0.85f to grey.copy(alpha = 0.85f), 1f to grey.copy(alpha = 0.6f))
            val body = SkyBody(minute, size)
            onDrawBehind {
                val t = seconds
                drawCircle(body.glow, body.radius * GLOW, body.at)
                if (weather.grey < 0.4f) drawCircle(body.color, body.radius, body.at)
                if (weather.grey > 0f) drawRect(grey, alpha = weather.grey)
                clouds.forEach { (x, y, wide, speed) ->
                    val w = wide * size.width
                    val left = ((x + t * speed * 0.004f) % 1f) * (size.width + w) - w
                    drawImage(cloud, dstOffset = IntOffset(left.toInt(), (y * size.height - w * 0.1f).toInt()), dstSize = IntSize(w.toInt(), (w * 0.45f).toInt()), alpha = 0.3f + 0.3f * light, colorFilter = cloudTint)
                }
                ridges.forEachIndexed { i, ridge ->
                    // Slowly past, so nothing stands still on the screen. A ridge repeats after one screen's width.
                    translate(left = -((t * (i + 1) * 0.0015f) % 1f) * size.width) { drawPath(ridge, ground[i]) }
                    if (weather == SkyWeather.FOG) drawRect(mist, alpha = 0.6f)
                }
                if (weather == SkyWeather.RAIN) rain(falling, t) else if (weather == SkyWeather.SNOW) snow(falling, t)
            }
        })
    }
}

/** The sun or the moon, and the glow around it. */
private class SkyBody(minute: Int, size: Size) {
    private val isSun = skyBodyAt(minute).first
    private val way = skyBodyAt(minute).second
    private val height = sin(way * PI.toFloat())
    val at = Offset(size.width * (0.08f + 0.84f * way), size.height * (0.72f - 0.55f * height))
    val radius = size.height * if (isSun) 0.055f else 0.035f
    val color = if (isSun) lerp(Color(0xFFFFB36B), Color(0xFFFFF3D0), height) else Color(0xFFE6EAF2) // theme-check: ok: a painted sky
    val glow = Brush.radialGradient(listOf(color.copy(alpha = 0.45f), color.copy(alpha = 0f)), at, radius * GLOW)
}

private fun DrawScope.rain(drops: List<FloatArray>, t: Float) = drops.forEach { (x, y, near) ->
    val length = size.height * (0.03f + 0.04f * near)
    val top = ((y + t * (0.9f + 0.7f * near)) % 1f) * (size.height + length) - length
    val left = x * size.width * 1.1f
    drawLine(Color(0xFFC9D6E6), Offset(left, top), Offset(left - length * 0.12f, top + length), strokeWidth = density * (0.5f + 0.7f * near), alpha = 0.2f + 0.3f * near) // theme-check: ok: rain
}

private fun DrawScope.snow(flakes: List<FloatArray>, t: Float) = flakes.forEach { (x, y, near) ->
    val top = ((y + t * (0.04f + 0.05f * near)) % 1f) * size.height * 1.02f
    val left = x * size.width + sin(t * 0.6f + x * 40f) * size.width * 0.012f
    drawCircle(Color.White, density * (0.8f + 1.8f * near), Offset(left, top), alpha = 0.4f + 0.5f * near) // theme-check: ok: snow
}

/** One line of hills, two screens wide and the same in both, closed along the bottom. */
private fun hills(size: Size, at: Int): Path = Path().apply {
    val base = size.height * (0.72f + 0.09f * at)
    val high = size.height * (0.075f - 0.015f * at)
    moveTo(0f, size.height)
    for (i in 0..HILL_POINTS * 2) {
        val turn = i.toFloat() / HILL_POINTS * 2f * PI.toFloat()
        lineTo(size.width * i / HILL_POINTS, base - high * (sin(turn * (at + 1) + at * 2.1f) + 0.45f * sin(turn * (at * 2 + 3) + 1.3f) + 0.15f * sin(turn * 7 + at)))
    }
    lineTo(size.width * 2, size.height)
    close()
}

/** A soft cloud, drawn once; the sky colours it. */
private fun bakeCloud(): ImageBitmap {
    val bitmap = Bitmap.createBitmap(256, 116, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val random = Random(3)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    repeat(26) {
        val x = 40f + random.nextFloat() * 176f
        val middle = 1f - kotlin.math.abs(x - 128f) / 128f
        val radius = 16f + 30f * middle * (0.6f + 0.4f * random.nextFloat())
        val y = (82f - random.nextFloat() * 34f * middle).coerceIn(radius, 116f - radius)
        paint.shader = RadialGradient(x, y, radius, 0x55FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, radius, paint)
    }
    return bitmap.asImageBitmap()
}
