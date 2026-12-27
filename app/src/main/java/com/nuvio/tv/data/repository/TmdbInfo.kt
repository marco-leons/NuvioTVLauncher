package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import com.nuvio.tv.core.tmdb.TmdbEnrichment
import com.nuvio.tv.core.tmdb.TmdbEpisodeEnrichment
import com.nuvio.tv.core.tmdb.TmdbMetadataService
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.core.tmdb.fetchEpisodeEnrichment
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbDetailsResponse
import com.nuvio.tv.data.remote.dto.AppExtrasCastMemberDto
import com.nuvio.tv.data.remote.dto.AppExtrasDto
import com.nuvio.tv.data.remote.dto.MetaBehaviorHintsDto
import com.nuvio.tv.data.remote.dto.MetaDto
import com.nuvio.tv.data.remote.dto.MetaResponseDto
import com.nuvio.tv.data.remote.dto.MetaScheduleDto
import com.nuvio.tv.data.remote.dto.MetaScheduleResponseDto
import com.nuvio.tv.data.remote.dto.ScheduleVideoDto
import com.nuvio.tv.data.remote.dto.TrailerStreamDto
import com.nuvio.tv.data.remote.dto.VideoDto
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaCastMember
import com.nuvio.tv.launcher.ExperimentalSwitch
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response
import java.io.IOException
import java.net.URLDecoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Titles open with what TMDB knows, also when no add-on gives information. */
val TMDB_INFO = ExperimentalSwitch("tmdb_info", R.string.tmdb_info, R.string.tmdb_info_sub)

private const val OWN_ADDRESS = "https://tmdb-info.nuvio.invalid" // Never asked: TmdbFirstApi answers it itself
private const val CINEMETA = "cinemeta.strem.io"
private const val NOT_FOUND = 404
private const val ANIMATION = 16
private val META_ADDRESS = Regex("/meta/([^/]+)/([^/]+)\\.json")

/** What TMDB knows about a title, as an add-on would say it. */
@Singleton
class TmdbInfo @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val ids: TmdbService,
    private val metadata: TmdbMetadataService,
    private val tmdb: TmdbApi,
    private val settings: TmdbSettingsDataStore
) {
    val on: StateFlow<Boolean> get() = TMDB_INFO.on(context)

    /** Stands behind the viewer's own add-ons, for the titles none of them knows. */
    val addon: Addon = Addon(
        id = "builtin.tmdb-info", name = "TMDB", version = "1", description = null, logo = null, baseUrl = OWN_ADDRESS, catalogs = emptyList(),
        types = listOf(ContentType.MOVIE, ContentType.SERIES),
        resources = listOf(AddonResource("meta", listOf("movie", "series"), listOf("tt", "tmdb:")))
    )

    /**
     * The title with [id] (tt… or tmdb:…), or null when TMDB doesn't have it. With [elseCinemeta] also for a Japanese
     * animated series: TMDB puts its seasons together, and the add-ons with streams count as Cinemeta does.
     */
    internal suspend fun title(type: String, id: String, elseCinemeta: Boolean): MetaDto? {
        val series = type != "movie"
        val tmdbId = when {
            id.startsWith("tt") -> ids.imdbToTmdb(id, type)
            id.startsWith("tmdb:") -> id.removePrefix("tmdb:").toIntOrNull()
            else -> null
        } ?: return null
        val language = settings.settings.first().language
        val details = (if (series) tmdb.getTvDetails(tmdbId, BuildConfig.TMDB_API_KEY, language) else tmdb.getMovieDetails(tmdbId, BuildConfig.TMDB_API_KEY, language)).body() ?: return null
        if (series && elseCinemeta && details.originalLanguage == "ja" && details.genres.orEmpty().any { it.id == ANIMATION }) return null
        val about = metadata.fetchEnrichment(tmdbId.toString(), if (series) ContentType.SERIES else ContentType.MOVIE, language) ?: return null
        val seasons = if (series) details.seasons.orEmpty().filter { (it.episodeCount ?: 0) > 0 }.mapNotNull { it.seasonNumber } else emptyList()
        val episodes = if (seasons.isEmpty()) emptyMap() else metadata.fetchEpisodeEnrichment(tmdbId.toString(), seasons, language)
        // A season that didn't come leaves a hole in the show; the next source may have it whole.
        if (series && seasons.any { season -> episodes.keys.none { it.first == season } }) return null
        val imdb = id.takeIf { it.startsWith("tt") } ?: ids.tmdbToImdb(tmdbId, type)
        return tmdbMeta(type, id, imdb, details, about, episodes)
    }
}

/** Puts the answers of TMDB together. The add-ons with streams know a title by its [imdb] id, so its videos carry that one. */
internal fun tmdbMeta(
    type: String, id: String, imdb: String?, details: TmdbDetailsResponse, about: TmdbEnrichment, episodes: Map<Pair<Int, Int>, TmdbEpisodeEnrichment>
): MetaDto? {
    val name = about.localizedTitle ?: details.title ?: details.name ?: return null
    val videoId = imdb ?: id
    fun people(members: List<MetaCastMember>) = members.map { AppExtrasCastMemberDto(it.name, it.character, it.photo, it.tmdbId) }.ifEmpty { null }
    return MetaDto(
        id = id,
        type = type,
        name = name,
        poster = about.poster,
        background = about.backdrop,
        logo = about.logo,
        description = about.description,
        releaseInfo = about.releaseInfo,
        released = (details.releaseDate ?: details.firstAirDate)?.ifBlank { null },
        status = about.status,
        imdbRating = about.rating?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f", it) },
        imdbId = imdb,
        genres = about.genres,
        runtime = about.runtimeMinutes?.takeIf { it > 0 }?.let { "$it min" },
        director = about.director,
        writer = about.writer,
        country = about.countries?.joinToString()?.ifBlank { null },
        language = about.language,
        videos = episodes.toSortedMap(compareBy({ it.first }, { it.second })).map { (at, episode) ->
            VideoDto(
                id = "$videoId:${at.first}:${at.second}", title = episode.title, released = episode.airDate, thumbnail = episode.thumbnail,
                season = at.first, episode = at.second, overview = episode.overview, runtime = episode.runtimeMinutes?.toString(), seasonPoster = episode.seasonPoster
            )
        }.ifEmpty { null },
        trailerStreams = about.trailers.mapNotNull { trailer -> trailer.ytId?.let { TrailerStreamDto(ytId = it, name = trailer.name) } }.ifEmpty { null },
        appExtras = AppExtrasDto(cast = people(about.castMembers), directors = people(about.directorMembers), writers = people(about.writerMembers), certification = about.ageRating),
        behaviorHints = if (type == "movie") MetaBehaviorHintsDto(defaultVideoId = videoId) else null
    )
}

/** Asks TMDB before Cinemeta while [TMDB_INFO] is on, and Cinemeta when TMDB has no answer. Every other add-on is asked as always. */
internal class TmdbFirstApi(private val api: AddonApi, private val info: TmdbInfo) : AddonApi by api {
    override suspend fun getMeta(metaUrl: String): Response<MetaResponseDto> = answer(metaUrl, api::getMeta) { MetaResponseDto(it) }

    override suspend fun getMetaSchedule(metaUrl: String): Response<MetaScheduleResponseDto> = answer(metaUrl, api::getMetaSchedule) { MetaScheduleResponseDto(it.schedule()) }

    private suspend fun <T> answer(url: String, ask: suspend (String) -> Response<T>, of: (MetaDto) -> T): Response<T> {
        val own = url.startsWith(OWN_ADDRESS)
        if (!own && !(info.on.value && url.substringBefore("/meta/").contains(CINEMETA))) return ask(url)
        val (type, id) = META_ADDRESS.find(url)?.destructured ?: return ask(url)
        val title = try {
            info.title(URLDecoder.decode(type, "UTF-8"), URLDecoder.decode(id, "UTF-8"), elseCinemeta = !own)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (own) throw if (e is IOException) e else IOException(e) else null
        }
        return when {
            title != null -> Response.success(of(title))
            own -> Response.error(NOT_FOUND, "".toResponseBody())
            else -> ask(url)
        }
    }
}

private fun MetaDto.schedule() = MetaScheduleDto(
    name, poster, background, logo,
    videos?.map { ScheduleVideoDto(id = it.id, title = it.title, released = it.released, thumbnail = it.thumbnail, season = it.season, episode = it.episode) }
)
