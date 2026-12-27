package com.nuvio.tv.core.ownfiles

import android.content.Context
import android.net.Uri
import com.nuvio.tv.R
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.streams.StreamRankingFacts
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.livetv.ondemand.VodDownloadPlay
import com.nuvio.tv.livetv.ondemand.VodDownloadPlayback
import com.nuvio.tv.livetv.ondemand.VodNetworkPlayback
import com.nuvio.tv.ui.screens.player.StreamSidecarSubtitles
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface OwnFilesEntryPoint {
    fun ownFiles(): OwnFiles
}

internal fun ownFiles(context: Context): OwnFiles =
    EntryPointAccessors.fromApplication(context.applicationContext, OwnFilesEntryPoint::class.java).ownFiles()

/** The same for every file of yours, so the next episode comes from your files too. */
private const val BINGE_GROUP = "nuvio-own-files"

/** One of your own files in the list of streams. */
val Stream.isOwnFile: Boolean get() = behaviorHints?.bingeGroup == BINGE_GROUP

/** Plays your own files, and puts them first in the list of streams of the title they are. */
object OwnFileStreams {
    /** A computer that hasn't answered by then is asleep: your other streams don't wait for it. */
    private const val WAIT_MS = 4_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val links: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Whether [url] plays one of your own files. */
    fun owns(url: String): Boolean = url in links || VodNetworkPlayback.owns(url)

    /** [source] with your own copies of the title first. Titles you have no file of aren't held up. */
    fun withOwnFiles(
        context: Context, source: Flow<NetworkResult<List<AddonStreams>>>, type: String, videoId: String, season: Int?, episode: Int?
    ): Flow<NetworkResult<List<AddonStreams>>> {
        if (!OWN_FILES.on(context).value) return source
        return flow {
            val mine = runCatching { find(context, type, videoId, season, episode) }.getOrDefault(emptyList())
            if (mine.isEmpty()) return@flow emitAll(source)
            emitAll(source.map { withMine(it, AddonStreams(groupName(context), null, mine)) })
        }
    }

    internal fun withMine(result: NetworkResult<List<AddonStreams>>, mine: AddonStreams): NetworkResult<List<AddonStreams>> = when (result) {
        is NetworkResult.Success -> NetworkResult.Success(listOf(mine) + result.data)
        is NetworkResult.Error -> NetworkResult.Success(listOf(mine))
        is NetworkResult.Loading -> result
    }

    private fun groupName(context: Context) = context.withAppLocale().getString(R.string.own_files)

    private suspend fun find(context: Context, type: String, videoId: String, season: Int?, episode: Int?): List<Stream> = withContext(Dispatchers.IO) {
        val index = ownFiles(context).current() ?: return@withContext emptyList()
        // An episode's id is its show's with the season and episode after it.
        val id = if (type == "movie" || season == null) videoId else videoId.removeSuffix(":$season:$episode")
        index.filesOf(id, season, episode).mapNotNull { file -> link(context, file)?.let { stream(context, file, it) } }
    }

    private fun stream(context: Context, file: OwnFile, url: String): Stream {
        val height = StreamRankingFacts.parse(file.fileName).resolution
        val quality = height.takeIf { it > 0 }?.let { if (it >= 2160) "4K" else "${it}p" }
        val folder = OwnFolders.all(context).value.firstOrNull { it.id == file.folder }?.label(context)
        return Stream(
            name = listOfNotNull(groupName(context), quality).joinToString("\n"),
            title = file.fileName,
            description = listOfNotNull(file.fileName, android.text.format.Formatter.formatShortFileSize(context, file.size), folder).joinToString("\n"),
            url = url, ytId = null, infoHash = null, fileIdx = null, externalUrl = null,
            behaviorHints = StreamBehaviorHints(
                notWebReady = null, bingeGroup = BINGE_GROUP, countryWhitelist = null, proxyHeaders = null,
                videoSize = file.size, filename = file.fileName
            ),
            addonName = groupName(context), addonLogo = null,
            quality = quality, qualityValue = height.takeIf { it > 0 } ?: -1,
            subtitles = subtitles(context, file)
        )
    }

    /** [file] for the player: null when its computer or drive can't be reached now. */
    suspend fun play(context: Context, file: OwnFile, title: OwnTitle?): VodDownloadPlay? = withContext(Dispatchers.IO) {
        val url = link(context, file) ?: return@withContext null
        StreamSidecarSubtitles.set(url, subtitles(context, file))
        val name = title?.name ?: file.name.title
        val episode = file.name.takeIf { it.series }
        VodDownloadPlay(
            uri = Uri.parse(url), title = if (title == null) file.fileName else name,
            contentId = title?.id, contentType = title?.type ?: "movie", contentName = name,
            videoId = title?.id?.let { if (episode == null) it else "$it:${episode.season}:${episode.episode}" },
            season = episode?.season, episode = episode?.episode, episodeTitle = null, poster = title?.poster
        )
    }

    private suspend fun link(context: Context, file: OwnFile): String? {
        val folder = OwnFolders.all(context).value.firstOrNull { it.id == file.folder } ?: return null
        // In its own scope: the network's own waits are much longer than ours.
        val there = scope.async { runCatching { OwnFolders.open(context, folder)?.takeIf { it.has(file.path) } }.getOrNull() }
        val place = withTimeoutOrNull(WAIT_MS) { there.await() } ?: return null
        val url = place.file(file.path)?.let { Uri.fromFile(it).toString() }
            ?: VodNetworkPlayback.url(file.path.substringAfterLast('.').lowercase()) { place.open(file.path) }
        if (links.size > 500) links.clear()
        links += url
        VodDownloadPlayback.mark(Uri.parse(url))
        return url
    }

    /** The subtitle files beside [file]. The player only reads those from a link, on a drive too. */
    private fun subtitles(context: Context, file: OwnFile): List<Subtitle> = file.subtitles.map { path ->
        val name = path.substringAfterLast('/')
        Subtitle(
            id = "own:$path", lang = languageOf(name), addonName = groupName(context), addonLogo = null, isStreamProvided = true, label = name,
            url = VodNetworkPlayback.url(path.substringAfterLast('.').lowercase()) {
                OwnFolders.all(context).value.firstOrNull { it.id == file.folder }?.let { OwnFolders.open(context, it) }?.open(path)
            }
        )
    }

    /** "Movie.en.srt" and "Movie.eng.forced.srt" say their language; otherwise it's unknown. */
    internal fun languageOf(name: String): String = name.split('.').dropLast(1).drop(1).takeLast(2).lastOrNull { it.lowercase() in LANGUAGES }?.lowercase() ?: "und"

    private val LANGUAGES: Set<String> by lazy {
        java.util.Locale.getISOLanguages().flatMapTo(HashSet()) { code -> listOfNotNull(code, runCatching { java.util.Locale(code).isO3Language }.getOrNull()) }
    }
}
