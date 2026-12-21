package com.nuvio.tv.radio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.toArgb
import com.nuvio.tv.core.apps.mainColour
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Home's backdrop for a highlighted radio station: a soft glow in the main colour of its logo (not white,
 * black or grey), as the Apps row does for apps, instead of the logo blown up. A logo with no main colour
 * gets a plain dark glow. The glows are small pictures in the cache folder, one per colour.
 */
object RadioGlow {
    private const val NEUTRAL = 0xFF2A2D34.toInt()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val permits = Semaphore(3)
    private val asked = HashSet<String>()
    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var dir: File? = null

    /** Station id -> its glow picture (a file link). */
    private val _glows = MutableStateFlow<Map<String, String>>(emptyMap())
    val glows: StateFlow<Map<String, String>> = _glows.asStateFlow()

    fun init(context: Context) {
        if (dir == null) dir = File(context.applicationContext.cacheDir, "radio_glow").apply { mkdirs() }
    }

    /** Works out the glows of [stations] not done yet, from the logo [logoFor] gives each. */
    fun prefetch(stations: List<RadioStation>, logoFor: (RadioStation) -> String) {
        val folder = dir ?: return
        val todo = synchronized(asked) { stations.filter { asked.add(it.id) } }
        todo.forEach { station ->
            scope.launch {
                val colour = permits.withPermit { runCatching { colourOf(logoFor(station)) }.getOrNull() } ?: NEUTRAL
                val file = runCatching { glowFile(folder, colour) }.getOrNull() ?: return@launch
                _glows.update { it + (station.id to file.toURI().toString()) }
            }
        }
    }

    private fun colourOf(logo: String): Int? {
        if (!logo.startsWith("http")) return null
        val bytes = http.newCall(Request.Builder().url(logo).build()).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.bytes()
        } ?: return null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        return mainColour(bitmap)?.toArgb().also { bitmap.recycle() }
    }

    /** A 320x180 glow of [colour] fading to near black, made once per colour. */
    private fun glowFile(folder: File, colour: Int): File {
        val file = File(folder, "%08x.png".format(colour))
        if (file.exists()) return file
        val w = 320
        val h = 180
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0B0F.toInt())
        val dimmed = blend(colour, 0xFF0B0B0F.toInt(), 0.35f)
        val paint = Paint().apply {
            shader = RadialGradient(w * 0.72f, h * 0.3f, w * 0.75f, intArrayOf(dimmed, 0xFF0B0B0F.toInt()), null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        val tmp = File(folder, file.name + ".tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        tmp.renameTo(file)
        return file
    }

    private fun blend(a: Int, b: Int, towardB: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - towardB) + ((b shr shift) and 0xFF) * towardB).toInt()
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
