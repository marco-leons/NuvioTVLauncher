package com.nuvio.tv.core.cast

import android.util.Log
import com.nuvio.tv.livetv.player.LiveHttp
import com.nuvio.tv.livetv.player.TsSegmenter
import java.io.File
import java.net.HttpURLConnection
import kotlin.concurrent.thread

/** Reads a live MPEG-TS channel once and keeps its last minute as HLS pieces in [folder], for [CastRelay] to hand out. */
internal class CastTsFeed(private val media: CastMedia, private val folder: File) {
    private val segmenter = TsSegmenter(folder, targetSec = 3.0, keepSec = 60.0)
    @Volatile private var stopped = false
    @Volatile private var connection: HttpURLConnection? = null

    val playlistName: String get() = segmenter.playlist.name

    fun start() {
        folder.mkdirs()
        thread(name = "cast-live", isDaemon = true) {
            val buffer = ByteArray(64 * 1024)
            var failures = 0
            while (!stopped && failures < MAX_FAILURES) {
                try {
                    val opened = LiveHttp.open(media.url, media.headers).also { connection = it }
                    if (stopped) break
                    opened.inputStream.use { input ->
                        while (!stopped) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read > 0) failures = 0
                            segmenter.write(buffer, 0, read)
                        }
                    }
                } catch (e: Exception) {
                    if (!stopped) Log.w(TAG, "live connection dropped: ${e.javaClass.simpleName}")
                }
                connection?.disconnect()
                if (stopped) break
                failures++
                segmenter.reconnected()
                runCatching { Thread.sleep(RETRY_MS) }
            }
            runCatching { segmenter.discard() }
            folder.deleteRecursively()
        }
    }

    fun stop() {
        stopped = true
        // Disconnecting can wait on the provider's answer.
        thread(name = "cast-live-stop", isDaemon = true) { runCatching { connection?.disconnect() } }
    }

    /** A piece or the playlist by [name], waiting for the first playlist to be written. */
    fun file(name: String): File? {
        val file = File(folder, name).takeIf { it.parentFile == folder } ?: return null
        var waited = 0L
        while (file == segmenter.playlist && !file.isFile && !stopped && waited < FIRST_PIECE_MS) {
            Thread.sleep(POLL_MS)
            waited += POLL_MS
        }
        return file.takeIf { it.isFile }
    }

    private companion object {
        const val TAG = "CastTsFeed"
        const val MAX_FAILURES = 10
        const val RETRY_MS = 1_000L
        const val FIRST_PIECE_MS = 20_000L
        const val POLL_MS = 100L
    }
}
