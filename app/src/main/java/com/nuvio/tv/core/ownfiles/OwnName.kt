package com.nuvio.tv.core.ownfiles

import com.nuvio.tv.core.streams.ReleaseNameValues
import com.nuvio.tv.livetv.data.TitleMatchFixes
import kotlinx.serialization.Serializable

/** What a video file is, by its name and folders: a film, or an episode when it has an [episode]. */
@Serializable
data class OwnName(val title: String, val year: Int? = null, val season: Int? = null, val episode: Int? = null) {
    val series: Boolean get() = episode != null

    /** The same for every file of one film or show. */
    val key: String get() = "${if (series) "s" else "m"}|${TitleMatchFixes.norm(title).ifEmpty { title }}|${year ?: ""}"

    companion object {
        /**
         * Reads [path], with / between its folders, inside the folder you chose. [alone]: no other video is in its
         * folder, so the folder's name may say more than the file's.
         */
        fun of(path: String, alone: Boolean): OwnName {
            val folders = path.split('/').dropLast(1)
            val file = path.substringAfterLast('/').substringBeforeLast('.')
            return episode(file, folders) ?: film(file, folders.lastOrNull().takeIf { alone })
        }

        private fun film(file: String, folder: String?): OwnName {
            val own = read(file)
            // "Inception (2010)/inception.mkv", or a release's folder with a scrambled file name in it.
            val from = if (own.year == null && folder != null) read(folder).takeIf { it.year != null } else null
            return from ?: own
        }

        private fun episode(file: String, folders: List<String>): OwnName? {
            val season = folders.lastOrNull()?.let { SEASON_FOLDER.matchEntire(it.trim()) }
            val shows = if (season == null) folders else folders.dropLast(1)
            val folder = shows.lastOrNull()?.let(::read)
            val marked = EPISODE.find(file)
            val (at, number) = when {
                marked != null -> marked.numbers()
                season != null -> (season.groupValues[1].toIntOrNull() ?: 0) to
                    (EPISODE_IN_SEASON.find(file)?.groupValues?.get(1)?.toIntOrNull() ?: return null)
                else -> return null
            }
            val named = marked?.let { file.substring(0, it.range.first) }?.takeIf { name -> name.any(Char::isLetterOrDigit) }?.let(::read)
            // "Show (2019)/Season 1/Show S01E01.mkv": the folder knows the year.
            val show = when {
                named == null -> folder ?: return null
                named.year == null && folder != null && TitleMatchFixes.norm(folder.title) == TitleMatchFixes.norm(named.title) -> folder
                else -> named
            }
            return show.copy(season = at, episode = number)
        }

        /** S01E02 or 1x02. */
        private fun MatchResult.numbers(): Pair<Int, Int> = groupValues.drop(1).filter { it.isNotEmpty() }.let { (season, episode) -> season.toInt() to episode.toInt() }

        private fun read(name: String): OwnName {
            val parsed = ReleaseNameValues.parse(name)
            val title = parsed.title ?: name.replace(SEPARATORS, " ").trim(' ', '-', '(', '[').ifEmpty { name }
            return OwnName(title, parsed.year)
        }

        private val SEPARATORS = Regex("[._\\s]+")
        private val EPISODE = Regex("(?<![0-9a-z])(?:s([0-9]{1,2})[ ._-]*e([0-9]{1,3})|([0-9]{1,2})x([0-9]{2,3}))(?![0-9])", RegexOption.IGNORE_CASE)
        private val SEASON_FOLDER = Regex("(?:(?:season|seizoen|staffel|saison|s)[ ._-]*([0-9]{1,2})(?:[^0-9].*)?|specials)", RegexOption.IGNORE_CASE)
        /** "01 - Pilot", "E01" or "Episode 1", for files in a season's folder. */
        private val EPISODE_IN_SEASON = Regex("^(?:episode|aflevering|folge|ep|e)?[ ._-]*([0-9]{1,3})(?![0-9p])", RegexOption.IGNORE_CASE)
    }
}
