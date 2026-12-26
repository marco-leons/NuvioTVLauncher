package com.nuvio.tv.core.ratinglimit

import android.content.Context
import android.util.Log
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.remote.api.TmdbApi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "RatingLimit"
private const val KNOWN_KEEP_MS = 30L * 24 * 60 * 60 * 1000
private const val UNKNOWN_KEEP_MS = 12L * 60 * 60 * 1000
/** The title wasn't found on TMDB, which a network that drops out also looks like: asked again soon. */
private const val UNRESOLVED_KEEP_MS = 30L * 60 * 1000
private const val KEEP_TITLES = 6000
private const val LOOKUPS_AT_ONCE = 6

data class TitleRating(val rank: Int?, val certification: String?)

/** What a title's rating is found by: its own [id], else its [otherId] (IMDb or "tmdb:"), else the [ageRating] that came with it. */
data class RatedTitle(val id: String, val type: String, val otherId: String? = null, val ageRating: String? = null)

/**
 * Looks up US ratings. A profile with a limit only gets the titles that fit it, in every list and on every page (see
 * AgeLimitLists), and Discover's Family night keeps to PG and under. A title without a US rating counts as not fitting.
 */
@Singleton
class RatingLimitGate @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tmdbApi: TmdbApi,
    private val tmdbService: TmdbService,
    private val profileManager: ProfileManager
) {
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val _limits = MutableStateFlow<Map<Int, RatingLimit>>(emptyMap())
    val limits: StateFlow<Map<Int, RatingLimit>> = _limits.asStateFlow()
    @Volatile private var loaded = false

    private val cacheLock = Mutex()
    private var cache: MutableMap<String, JSONObject>? = null
    private val writeLock = Mutex()
    @Volatile private var cacheDirty = false
    private fun cacheFile() = File(context.filesDir, "rating_limit/ratings.json")

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            _limits.value = prefs.all.mapNotNull { (key, value) ->
                val id = key.removePrefix("p").toIntOrNull() ?: return@mapNotNull null
                RatingLimit.fromCode(value as? String)?.let { id to it }
            }.toMap()
            loaded = true
        }
    }

    fun limitFor(profileId: Int): RatingLimit? {
        ensureLoaded()
        return _limits.value[profileId]
    }

    fun activeLimit(): RatingLimit? = limitFor(profileManager.activeProfileId.value)

    /** The limit of the profile in use, as it and the profile change. */
    fun activeLimitFlow(): Flow<RatingLimit?> = combine(limits, profileManager.activeProfileId) { _, id -> limitFor(id) }.distinctUntilChanged()

    /** Setup Sync wrote the limits: read them again. */
    fun reload() {
        loaded = false
        ensureLoaded()
    }

    fun setLimit(profileId: Int, limit: RatingLimit?) {
        ensureLoaded()
        prefs.edit().apply { if (limit == null) remove("p$profileId") else putString("p$profileId", limit.code) }.apply()
        _limits.value = if (limit == null) _limits.value - profileId else _limits.value + (profileId to limit)
    }

    /** A removed profile's slot is reused by the next new profile, which must not inherit the limit. */
    fun forgetProfile(profileId: Int) = setLimit(profileId, null)

    fun forgetAll() {
        ensureLoaded()
        prefs.edit().apply { prefs.all.keys.forEach { remove(it) } }.apply()
        _limits.value = emptyMap()
    }

    /**
     * The items whose rating fits the limit; ratings are looked up a few at a time and kept. With [keepUnknown] a
     * title with no US rating stays, for lists another country's rating has already checked.
     */
    suspend fun <T> keepFitting(
        limit: RatingLimit,
        items: List<T>,
        keepUnknown: Boolean = false,
        idOf: (T) -> Pair<String, String>
    ): List<T> = keepWithin(limit, items, keepUnknown) { item -> idOf(item).let { (id, type) -> RatedTitle(id, type) } }

    /** [keepFitting] for lists that know more of a title than its id. */
    suspend fun <T> keepWithin(
        limit: RatingLimit,
        items: List<T>,
        keepUnknown: Boolean = false,
        titleOf: (T) -> RatedTitle
    ): List<T> {
        val gate = kotlinx.coroutines.sync.Semaphore(LOOKUPS_AT_ONCE)
        val fits = kotlinx.coroutines.coroutineScope {
            items.map { item ->
                async {
                    gate.withPermit {
                        val rank = rating(titleOf(item), save = false).rank
                        if (rank == null) keepUnknown else limit.allows(rank)
                    }
                }
            }.awaitAll()
        }
        saveCache()
        return items.filterIndexed { index, _ -> fits[index] }
    }

    /** Whether [title] is already known to fit [limit], without asking TMDB. */
    suspend fun fitsForSure(limit: RatingLimit, title: RatedTitle): Boolean =
        cached(ratingTitleKey(title.id, title.type))?.let { limit.allows(it.optInt("rank", -1).takeIf { rank -> rank >= 0 }) } == true

    /** The rating of [title], kept under its own id too, so a page opened with only that id finds the same one. */
    suspend fun rating(title: RatedTitle, save: Boolean = true): TitleRating {
        val own = rating(title.id, title.type, save = false)
        val found = if (own.rank != null) own else {
            val other = title.otherId?.takeIf { (it.startsWith("tt") || it.startsWith("tmdb:")) && it != title.id }?.let { rating(it, title.type, save = false) }
            val better = other?.takeIf { it.rank != null } ?: ratingRank(title.ageRating)?.let { TitleRating(it, title.ageRating) }
            better?.also { remember(ratingTitleKey(title.id, title.type), it) } ?: own
        }
        if (save) saveCache()
        return found
    }

    suspend fun rating(contentId: String, contentType: String, save: Boolean = true): TitleRating {
        val key = ratingTitleKey(contentId, contentType)
        cached(key)?.let { return TitleRating(it.optInt("rank", -1).takeIf { r -> r >= 0 }, it.optString("cert").ifBlank { null }) }
        val tv = key.startsWith("tv|")
        val found = try {
            lookUp(key.substringAfter('|'), tv)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "No rating: ${error.javaClass.simpleName}")
            return TitleRating(null, null)
        }
        if (found == null) remember(key, TitleRating(null, null), at = System.currentTimeMillis() - UNKNOWN_KEEP_MS + UNRESOLVED_KEEP_MS)
        else remember(key, found)
        if (save) saveCache()
        return found ?: TitleRating(null, null)
    }

    /** Null when TMDB doesn't know the title or couldn't be asked which one it is. */
    private suspend fun lookUp(id: String, tv: Boolean): TitleRating? {
        val tmdb = tmdbService.ensureTmdbId(id, if (tv) "tv" else "movie")?.toIntOrNull() ?: return null
        val key = BuildConfig.TMDB_API_KEY
        val certification = if (tv) {
            val response = tmdbApi.getTvContentRatings(tmdb, key)
            if (!response.isSuccessful) throw java.io.IOException("TMDB ${response.code()}")
            response.body()?.results.orEmpty().firstOrNull { it.iso31661 == "US" }?.rating?.takeIf { ratingRank(it) != null }
        } else {
            val response = tmdbApi.getMovieReleaseDates(tmdb, key)
            if (!response.isSuccessful) throw java.io.IOException("TMDB ${response.code()}")
            usFilmCertification(response.body()?.results.orEmpty()
                .map { country -> country.iso31661 to country.releaseDates.orEmpty().map { it.certification } })
        }
        return TitleRating(ratingRank(certification), certification)
    }

    private suspend fun cached(key: String): JSONObject? = cacheLock.withLock {
        val entries = loadCache()
        val entry = entries[key] ?: return@withLock null
        val age = System.currentTimeMillis() - entry.optLong("at")
        val keep = if (entry.optInt("rank", -1) >= 0) KNOWN_KEEP_MS else UNKNOWN_KEEP_MS
        entry.takeIf { age in 0 until keep }
    }

    private suspend fun remember(key: String, rating: TitleRating, at: Long = System.currentTimeMillis()) = cacheLock.withLock {
        loadCache()[key] = JSONObject().put("rank", rating.rank ?: -1).put("cert", rating.certification ?: "").put("at", at)
        cacheDirty = true
    }

    /** Writes the ratings file once per batch, outside the lock the play check waits on. */
    private suspend fun saveCache() = writeLock.withLock {
        val kept = cacheLock.withLock {
            if (!cacheDirty) return@withLock null
            cacheDirty = false
            val all = loadCache()
            if (all.size > KEEP_TITLES) {
                all.entries.sortedBy { it.value.optLong("at") }.take(all.size - KEEP_TITLES).forEach { all.remove(it.key) }
            }
            JSONObject().apply { all.forEach { (key, value) -> put(key, value) } }.toString()
        } ?: return@withLock
        withContext(Dispatchers.IO) {
            runCatching { cacheFile().apply { parentFile?.mkdirs() }.writeText(kept) }
        }
    }

    private suspend fun loadCache(): MutableMap<String, JSONObject> {
        cache?.let { return it }
        val read = withContext(Dispatchers.IO) {
            runCatching {
                val json = JSONObject(cacheFile().readText())
                json.keys().asSequence().associateWith { json.getJSONObject(it) }.toMutableMap()
            }.getOrDefault(HashMap())
        }
        cache = read
        return read
    }

    companion object {
        const val PREFS = "discover_rating_limit"
    }
}
