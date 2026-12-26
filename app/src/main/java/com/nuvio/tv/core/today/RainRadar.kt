package com.nuvio.tv.core.today

import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

/** The rain at one moment ([at] in milliseconds): where its map tiles start. */
data class RadarFrame(val at: Long, val base: String) {
    fun tile(tile: MapTile): String = "$base/512/${tile.zoom}/${tile.x}/${tile.y}/$UNIVERSAL_BLUE/1_1.png"

    private companion object {
        /** The only colours RainViewer still draws. */
        const val UNIVERSAL_BLUE = 2
    }
}

/** A square of the world map. [left] and [top] say where it goes, in tiles from the corner of the part that is shown. */
data class MapTile(val zoom: Int, val x: Int, val y: Int, val left: Float, val top: Float) {
    val street: String get() = "https://tile.openstreetmap.org/$zoom/$x/$y.png"
}

/** The rain of the last two hours, from RainViewer: free for personal use, up to zoom 7 and 100 pictures a minute. */
@Singleton
class RainRadar @Inject constructor(private val http: TodayHttp) {
    /** Oldest first. */
    suspend fun frames(): List<RadarFrame> = frames(JSONObject(http.text("https://api.rainviewer.com/public/weather-maps.json")))

    companion object {
        /** Every other picture, 20 minutes apart: with four tiles each that stays far under the limit. */
        private const val FRAMES = 7

        internal fun frames(answer: JSONObject): List<RadarFrame> {
            val host = answer.getString("host")
            val past = answer.getJSONObject("radar").getJSONArray("past")
            val all = (0 until past.length()).map { past.getJSONObject(it) }.map { RadarFrame(it.getLong("time") * 1000, host + it.getString("path")) }
            return all.asReversed().filterIndexed { i, _ -> i % 2 == 0 }.take(FRAMES).asReversed()
        }

        /** The tiles that fill a part of the map [wide] by [high] tiles, with [lat], [lon] in its middle. */
        fun tiles(lat: Double, lon: Double, zoom: Int, wide: Float, high: Float): List<MapTile> {
            val count = 1 shl zoom
            val left = (lon + 180) / 360 * count - wide / 2
            val top = (1 - asinh(tan(Math.toRadians(lat.coerceIn(-85.0, 85.0)))) / PI) / 2 * count - high / 2
            return (floor(top).toInt()..floor(top + high).toInt()).filter { it in 0 until count }.flatMap { y ->
                (floor(left).toInt()..floor(left + wide).toInt()).map { x -> MapTile(zoom, Math.floorMod(x, count), y, (x - left).toFloat(), (y - top).toFloat()) }
            }
        }
    }
}
