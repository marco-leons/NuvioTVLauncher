package com.nuvio.tv.livetv.ondemand

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.R
import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.core.launcher.LauncherInFront
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.LowQualityGroups
import com.nuvio.tv.core.player.StreamQualityRank
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.BadStreamLinks
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.flattenInSearchOrder
import com.nuvio.tv.domain.repository.StreamRepository
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.livetv.calendar.CalendarEntry
import com.nuvio.tv.livetv.calendar.CalendarFollow
import com.nuvio.tv.livetv.calendar.CalendarKind
import com.nuvio.tv.livetv.calendar.CalendarRepository
import com.nuvio.tv.livetv.data.BackgroundWork
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Downloads each new episode of the shows picked for it ([NewEpisodeShows]) once it is out. */
val NEW_EPISODE_DOWNLOADS = ExperimentalSwitch("new_episode_downloads", R.string.new_episode_downloads, R.string.new_episode_downloads_sub)

/**
 * The shows whose new episodes are downloaded, for each profile, with the day each was picked: what came out before it
 * stays alone. Kept on this TV, like the downloads themselves.
 */
object NewEpisodeShows {
    private const val PREFS = "new_episode_shows"
    private const val DONE = "done"
    private val flows = ConcurrentHashMap<Int, MutableStateFlow<Map<String, LocalDate>>>()

    private fun prefs(context: Context, profile: Int): SharedPreferences =
        context.applicationContext.getSharedPreferences(ActiveProfile.prefsName(PREFS, profile), Context.MODE_PRIVATE)

    private fun flow(context: Context, profile: Int) = flows.getOrPut(profile) {
        MutableStateFlow(prefs(context, profile).all.mapNotNull { (id, day) ->
            if (id == DONE) null else runCatching { id to LocalDate.parse(day as String) }.getOrNull()
        }.toMap())
    }

    /** Each picked show's id to the day it was picked. */
    fun picked(context: Context, profile: Int): StateFlow<Map<String, LocalDate>> = flow(context, profile).asStateFlow()

    fun set(context: Context, profile: Int, show: String, on: Boolean, today: LocalDate = LocalDate.now()) {
        val flow = flow(context, profile)
        flow.value = if (on) flow.value + (show to today) else flow.value - show
        prefs(context, profile).edit().apply { if (on) putString(show, today.toString()) else remove(show) }.apply()
    }

    /** The profile was removed: the next one with its number starts without its shows. */
    fun forget(context: Context, profile: Int) {
        prefs(context, profile).edit().clear().apply()
        flow(context, profile).value = emptyMap()
    }

    /** Episodes that were handed to the downloads: not again, also when they were watched and thrown away. */
    internal fun done(context: Context, profile: Int): Set<String> = prefs(context, profile).getStringSet(DONE, null).orEmpty()

    /** [stillListed]: what could be downloaded now; anything else done before is forgotten. */
    internal fun markDone(context: Context, profile: Int, videoId: String, stillListed: Set<String>) =
        prefs(context, profile).edit().putStringSet(DONE, done(context, profile).filterTo(HashSet()) { it in stillListed } + videoId).apply()
}

/** The id a followed show is picked by: IMDb's when it is known, like the Calendar's episodes. */
internal val CalendarFollow.pickId: String get() = imdbId ?: id

/** What [NEW_EPISODE_DOWNLOADS] does. Nothing runs while it is off or no show is picked. */
@Singleton
class NewEpisodeDownloads @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val calendar: CalendarRepository,
    private val streams: StreamRepository,
    private val downloads: VodDownloads,
    private val profiles: ProfileManager,
    private val playerSettings: PlayerSettingsDataStore
) {
    private class Tries(val count: Int, val nextMs: Long)
    /** Episodes with no link yet: asked again later and later. */
    private val tries = HashMap<String, Tries>()

    private suspend fun run() = profiles.activeProfileId.collectLatest { profile ->
        NewEpisodeShows.picked(context, profile).collectLatest { shows ->
            if (shows.isEmpty()) return@collectLatest
            while (true) {
                val seen = calendar.state.value.updatedAt
                look(profile, shows)
                // An episode in the list can come out before the Calendar looks again.
                withTimeoutOrNull(LOOK_EVERY_MS) { calendar.state.first { it.updatedAt != seen } }
            }
        }
    }

    private suspend fun look(profile: Int, shows: Map<String, LocalDate>) {
        if (calendar.isOff || downloads.currentFolder(profile) == null) return
        val due = dueEpisodes(calendar.state.value.entries, shows, System.currentTimeMillis(), LocalDate.now())
        val listed = due.mapTo(HashSet()) { it.videoId }
        for (episode in due) {
            if (episode.videoId in NewEpisodeShows.done(context, profile)) continue
            val tried = tries[episode.videoId]
            if (tried != null && System.currentTimeMillis() < tried.nextMs) continue
            LauncherInFront.await()
            BackgroundWork.awaitOnDemandIdle()
            if (download(profile, episode)) NewEpisodeShows.markDone(context, profile, episode.videoId, listed)
            else {
                val count = (tried?.count ?: 0) + 1
                tries[episode.videoId] = Tries(count, System.currentTimeMillis() + waitAfter(count))
            }
        }
    }

    private suspend fun download(profile: Int, due: DueEpisode): Boolean = try {
        var found: List<Stream> = emptyList()
        withTimeoutOrNull(SEARCH_MS) {
            streams.getStreamsFromAllAddons("series", due.videoId, due.season, due.episode, contentId = due.entry.contentId).collect {
                if (it is NetworkResult.Success) found = it.data.flattenInSearchOrder()
            }
        }
        val settings = playerSettings.playerSettings.first()
        val pick = bestToSave(found, settings.streamQualityRules, settings.streamLowQualityGroups, downloads.freeBytes(profile))
        pick != null && downloads.enqueue(profile, CatalogDownloadPick(
            videoId = due.videoId, title = due.entry.title, season = due.season, episode = due.episode, stream = pick,
            episodeTitle = due.entry.episodeTitle.takeIf { due.episode == due.entry.episode },
            poster = due.entry.poster, still = due.entry.episodeImage, contentId = due.entry.contentId
        )) == null
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    internal class DueEpisode(val entry: CalendarEntry, val season: Int, val episode: Int) {
        val videoId = "${entry.contentId}:$season:$episode"
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    internal interface Entry {
        fun newEpisodeDownloads(): NewEpisodeDownloads
    }

    companion object {
        private const val HOUR_MS = 60L * 60 * 1000
        private const val LOOK_EVERY_MS = HOUR_MS
        private const val SEARCH_MS = 90_000L
        /** An episode nobody has a link for after this many days is let go. */
        private const val DAYS = 7L
        private const val KEEP_FREE_BYTES = 2_000_000_000L

        /** Call once at app start. */
        fun start(context: Context) {
            CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                NEW_EPISODE_DOWNLOADS.on(context).collectLatest { on ->
                    if (on) EntryPointAccessors.fromApplication(context.applicationContext, Entry::class.java).newEpisodeDownloads().run()
                }
            }
        }

        internal fun waitAfter(tries: Int): Long = HOUR_MS * minOf(12, 1 shl (tries - 1).coerceIn(0, 4))

        /** The episodes of the picked [shows] that are out, not watched, and no older than the day the show was picked. */
        internal fun dueEpisodes(entries: List<CalendarEntry>, shows: Map<String, LocalDate>, nowMs: Long, today: LocalDate): List<DueEpisode> =
            entries.filter { entry ->
                val since = shows[entry.contentId]
                since != null && entry.kind == CalendarKind.EPISODE && !entry.watched && entry.videoId != null &&
                    !entry.day.isBefore(maxOf(since, today.minusDays(DAYS))) &&
                    (entry.airMs?.let { it <= nowMs } ?: !entry.day.isAfter(today))
            }.sortedBy { it.day }.flatMap { entry ->
                val first = entry.episode ?: return@flatMap emptyList()
                (first..maxOf(first, entry.lastEpisode ?: first)).map { DueEpisode(entry, entry.season ?: 1, it) }
            }.distinctBy { it.videoId }

        /** The best link that can be downloaded and leaves some room on the drive. */
        internal fun bestToSave(found: List<Stream>, rules: DebridStreamPreferences?, lowQuality: LowQualityGroups, freeBytes: Long?): Stream? =
            StreamQualityRank.rank(found.filter { canDownloadCatalogStream(it) && !BadStreamLinks.isBad(it) }, rules, lowQuality).firstOrNull { stream ->
                val size = DirectDebridStreamFilter.streamSize(stream) ?: 0L
                freeBytes == null || size + KEEP_FREE_BYTES <= freeBytes
            }
    }
}
