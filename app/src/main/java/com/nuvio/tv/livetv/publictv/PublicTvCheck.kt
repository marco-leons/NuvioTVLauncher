package com.nuvio.tv.livetv.publictv

import com.nuvio.tv.core.today.TodayHttp
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Whether a channel plays here: its playlist answers, and isn't copy protected. What was found is kept for ten minutes. */
internal class PublicTvCheck(private val now: () -> Long = System::currentTimeMillis, private val ask: suspend (String) -> String) {
    private val found = ConcurrentHashMap<String, Pair<Boolean, Long>>()

    /** Those of [channels] that play. */
    suspend fun playing(channels: List<PublicChannel>): List<PublicChannel> = coroutineScope {
        val turns = Semaphore(AT_ONCE)
        channels.map { channel -> async { channel.takeIf { turns.withPermit { plays(it.address) } } } }.awaitAll().filterNotNull()
    }

    private suspend fun plays(address: String): Boolean {
        found[address]?.let { (plays, at) -> if (now() - at < KEPT_MS) return plays }
        return looked(address).also { found[address] = it to now() }
    }

    private suspend fun looked(address: String): Boolean = try {
        val playlist = ask(address)
        val quality = firstQuality(playlist)
        when {
            !isOpen(playlist) -> false
            quality == null -> "#EXTINF" in playlist
            // The list of qualities can answer everywhere, and the picture itself only in its own country.
            else -> ask(URI(address).resolve(quality).toString()).let { isOpen(it) && "#EXTINF" in it }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    companion object {
        private const val AT_ONCE = 8
        private const val KEPT_MS = 10 * 60_000L

        /** A playlist that isn't copy protected. Plain AES-128, whose key anyone gets, plays in any player. */
        internal fun isOpen(playlist: String): Boolean {
            if (!playlist.trimStart('\uFEFF', ' ', '\r', '\n').startsWith("#EXTM3U")) return false
            return playlist.lineSequence().filter { it.startsWith("#EXT-X-KEY") || it.startsWith("#EXT-X-SESSION-KEY") }.none { key ->
                "METHOD=SAMPLE-AES" in key || Regex("KEYFORMAT=\"([^\"]*)\"").find(key)?.groupValues?.get(1).let { it != null && it != "identity" }
            }
        }

        /** The first quality a list of qualities has; null when [playlist] is the picture itself. */
        internal fun firstQuality(playlist: String): String? {
            val lines = playlist.lines().map { it.trim() }
            val at = lines.indexOfFirst { it.startsWith("#EXT-X-STREAM-INF") }.takeIf { it >= 0 } ?: return null
            return lines.drop(at + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
        }

        fun over(http: TodayHttp) = PublicTvCheck { http.text(it) }
    }
}
