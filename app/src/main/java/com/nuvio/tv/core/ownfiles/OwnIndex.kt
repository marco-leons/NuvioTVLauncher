package com.nuvio.tv.core.ownfiles

import com.hierynomus.mssmb2.SMBApiException
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.livetv.data.TitleMatchFixes
import com.nuvio.tv.livetv.record.SmbFolder
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** A video in the [OwnFolder] with the id [folder]. [subtitles] are the paths of the subtitle files beside it. */
@Serializable
data class OwnFile(val folder: String, val path: String, val size: Long, val name: OwnName, val subtitles: List<String> = emptyList()) {
    val fileName: String get() = path.substringAfterLast('/')
}

/** The film or show on TMDB that files belong to. */
@Serializable
data class OwnTitle(val tmdb: Int, val series: Boolean, val name: String, val year: Int? = null, val imdb: String? = null, val poster: String? = null, val backdrop: String? = null) {
    val id: String get() = imdb ?: "tmdb:$tmdb"
    val type: String get() = if (series) "series" else "movie"

    /** Whether [contentId], as the rest of the app names titles, is this one. */
    fun isTitle(contentId: String): Boolean = contentId == imdb || contentId == "tmdb:$tmdb"
}

/** What an [OwnName.key] turned out to be: null when nothing was found. [picked]: chosen by hand. */
@Serializable
data class OwnMatch(val title: OwnTitle? = null, val picked: Boolean = false)

/** One poster in My Files: a film or show with all its files. */
data class OwnItem(val keys: Set<String>, val name: OwnName, val title: OwnTitle?, val files: List<OwnFile>) {
    val series: Boolean get() = title?.series ?: name.series

    fun toPreview() = MetaPreview(
        id = title?.id ?: "own:${keys.first()}",
        type = if (series) ContentType.SERIES else ContentType.MOVIE,
        rawType = if (series) "series" else "movie",
        name = title?.name ?: name.title,
        poster = title?.poster,
        posterShape = PosterShape.POSTER,
        background = title?.backdrop,
        logo = null,
        description = null,
        releaseInfo = (title?.year ?: name.year)?.toString(),
        imdbRating = null,
        genres = emptyList(),
        imdbId = title?.imdb
    )
}

/** Every file found, and what each is. [readAt]: when the folders were last read, in milliseconds. */
@Serializable
data class OwnIndex(val files: List<OwnFile> = emptyList(), val matches: Map<String, OwnMatch> = emptyMap(), val readAt: Long = 0) {
    /** By name; two spellings of one title are one item. */
    fun items(): List<OwnItem> = files.groupBy { it.name.key }.entries
        .groupBy { (key, _) -> matches[key]?.title?.let { "${it.type}:${it.tmdb}" } ?: key }.values
        .map { same ->
            OwnItem(
                same.mapTo(LinkedHashSet()) { it.key }, same.first().value.first().name, matches[same.first().key]?.title,
                same.flatMap { it.value }.sortedWith(compareBy({ it.name.season }, { it.name.episode }, { it.path }))
            )
        }
        .sortedBy { sortName(it.title?.name ?: it.name.title) }

    /** The files of [contentId], or of one of its episodes. */
    fun filesOf(contentId: String, season: Int? = null, episode: Int? = null): List<OwnFile> = files.filter { file ->
        matches[file.name.key]?.title?.let { it.isTitle(contentId) && (!it.series || (file.name.season == season && file.name.episode == episode)) } == true
    }

    fun has(contentId: String): Boolean = files.any { matches[it.name.key]?.title?.isTitle(contentId) == true }
}

private fun sortName(name: String) = name.lowercase().removePrefix("the ").removePrefix("a ")

private val VIDEO = setOf("mkv", "mp4", "m4v", "avi", "mov", "ts", "m2ts", "webm", "mpg", "mpeg", "wmv")
private val SUBTITLES = setOf("srt", "ass", "ssa", "vtt")
/** Folders with things beside the film itself. */
private val EXTRAS = setOf("sample", "samples", "extras", "featurettes", "trailers", "behind the scenes", "deleted scenes", "interviews", "bdmv", "video_ts",
    "\$recycle.bin", "system volume information", "lost.dir", "android", "@eadir", "#recycle")
private val NOT_THE_FILM = Regex("(?:^|[ ._-])(?:sample|trailer)$", RegexOption.IGNORE_CASE)
private const val DEEPEST = 6
private const val MOST_FILES = 10_000

/** Every film and episode in a folder that [list] can list, by path. Throws when the folder itself can't be read. */
internal fun readFolder(folder: String, list: (String) -> List<SmbFolder.Entry>): List<OwnFile> {
    val found = ArrayList<OwnFile>()
    fun read(path: String, depth: Int) {
        val entries = try { list(path) } catch (e: SMBApiException) {
            // One folder that is closed to us doesn't hide the rest.
            if (depth == 0) throw e else return
        }.filterNot { it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
        fun pathOf(name: String) = if (path.isEmpty()) name else "$path/$name"
        val files = entries.filterNot { it.isFolder }
        val videos = files.filter { it.name.extension() in VIDEO && !NOT_THE_FILM.containsMatchIn(it.name.substringBeforeLast('.')) }
        val subtitles = files.filter { it.name.extension() in SUBTITLES }
        videos.forEach { video ->
            val base = video.name.substringBeforeLast('.')
            found += OwnFile(
                folder, pathOf(video.name), video.size, OwnName.of(pathOf(video.name), alone = videos.size == 1),
                subtitles.filter { videos.size == 1 || it.name.startsWith("$base.", ignoreCase = true) }.map { pathOf(it.name) }
            )
        }
        if (depth < DEEPEST) entries.filter { it.isFolder && it.name.lowercase() !in EXTRAS }.forEach { if (found.size < MOST_FILES) read(pathOf(it.name), depth + 1) }
    }
    read("", 0)
    return found
}

private fun String.extension() = substringAfterLast('.', "").lowercase()

/** The one of [found] that is [name], or null when none clearly is. [found] has the best known ones first. */
internal fun bestMatch(name: OwnName, found: List<TitleMatchFixes.Candidate>): TitleMatchFixes.Candidate? {
    val wanted = TitleMatchFixes.norm(name.title)
    val near = found.filter { it.series == name.series && (name.year == null || it.year == null || abs(it.year - name.year) <= 1) }
    return near.firstOrNull { TitleMatchFixes.norm(it.name) == wanted }
        // "The Office US" for "The Office", or half of a longer name.
        ?: near.firstOrNull { candidate ->
            val other = TitleMatchFixes.norm(candidate.name)
            minOf(other.length, wanted.length) >= 4 && (other in wanted || wanted in other)
        }
        // Another language's name: the year is all there is to go by.
        ?: near.firstOrNull { name.year != null && it.year == name.year }
}
