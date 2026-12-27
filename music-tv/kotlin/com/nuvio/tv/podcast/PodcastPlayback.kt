package com.nuvio.tv.podcast

import android.content.Context
import android.util.Log
import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.InAppMusic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Plays episodes through Music's player, so its notification, the media keys and Now Playing work for them too. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object PodcastPlayback {
    private const val BEFORE = 10
    private const val AFTER = 40
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Plays [episode] from where it was left. The ones that came out after it follow, whichever way [all] is sorted. */
    fun play(context: Context, show: PodcastShow, episode: PodcastEpisode, all: List<PodcastEpisode> = listOf(episode)) {
        val app = context.applicationContext
        val (songs, index) = queue(show, episode, all)
        scope.launch {
            // Opens Music first when it's closed; its files can fail to open on some devices.
            try {
                InAppMusic.playQueue(app, songs, index)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                Log.w("PodcastPlayback", "couldn't play ${episode.id}", e)
            }
        }
    }

    /** What is queued for [episode], in the order the episodes came out, and its place in there. */
    internal fun queue(show: PodcastShow, episode: PodcastEpisode, all: List<PodcastEpisode>): Pair<List<Song>, Int> {
        val inOrder = all.sortedBy { it.publishedMs }
        val at = inOrder.indexOfFirst { it.id == episode.id }
        if (at < 0) return listOf(episode.toSong(show)) to 0
        val from = (at - BEFORE).coerceAtLeast(0)
        return inOrder.subList(from, minOf(at + AFTER + 1, inOrder.size)).map { it.toSong(show) } to at - from
    }
}

/** An episode with the podcast it is from. */
data class PodcastNewEpisode(val show: PodcastShow, val episode: PodcastEpisode)

/** The new episodes of the podcasts you follow. Looked up when the tab opens, and kept for a while. */
internal object PodcastNewest {
    private const val DAY_MS = 24 * 60 * 60_000L
    private const val NEW_FOR_DAYS = 14
    private const val PER_SHOW = 3
    private const val MOST = 30
    private const val FRESH_MS = 20 * 60_000L

    private var kept: List<PodcastNewEpisode> = emptyList()
    private var keptFor: Set<String> = emptySet()
    private var keptAtMs = 0L

    suspend fun of(followed: List<PodcastShow>): List<PodcastNewEpisode> {
        val ids = followed.mapTo(HashSet()) { it.id }
        val now = System.currentTimeMillis()
        if (ids == keptFor && now - keptAtMs < FRESH_MS) return kept
        val gate = Semaphore(3)
        val answers = coroutineScope {
            followed.map { show ->
                async {
                    gate.withPermit {
                        try { show to PodcastApi.feed(show).episodes } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                    }
                }
            }.awaitAll()
        }
        val found = pick(answers.filterNotNull(), now)
        // With a feed missing, it is asked again the next time.
        if (null !in answers) { kept = found; keptFor = ids; keptAtMs = now }
        return found
    }

    internal fun pick(feeds: List<Pair<PodcastShow, List<PodcastEpisode>>>, now: Long): List<PodcastNewEpisode> =
        feeds.flatMap { (show, episodes) -> episodes.filter { it.publishedMs > now - NEW_FOR_DAYS * DAY_MS }.take(PER_SHOW).map { PodcastNewEpisode(show, it) } }
            .sortedByDescending { it.episode.publishedMs }.take(MOST)
}
