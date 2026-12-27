package com.nuvio.tv.core.letterboxd

import java.io.InputStream
import java.util.zip.ZipInputStream

/** The most a file from Letterboxd may be, and each file in it. Theirs are far smaller. */
internal const val LETTERBOXD_FILE_MAX = 8 * 1024 * 1024
private const val ENTRIES_MAX = 1_000

/** A film as Letterboxd writes it down. */
data class LetterboxdFilm(val name: String, val year: Int?)

/** One list in a file from Letterboxd. [name] is null for the lists every account has: those are told by their [kind]. */
data class LetterboxdList(val kind: Kind, val name: String?, val films: List<LetterboxdFilm>) {
    enum class Kind { WATCHLIST, WATCHED, RATINGS, DIARY, LIKES, LIST }
}

/** The lists in what Letterboxd's Export Your Data gives: the whole zip, or one CSV file. Empty when [bytes] is neither. */
internal fun readLetterboxdExport(fileName: String, bytes: ByteArray): List<LetterboxdList> {
    val zipped = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
    if (!zipped) return listOfNotNull(readList(fileName, bytes.toString(Charsets.UTF_8)))
    return ZipInputStream(bytes.inputStream()).use { zip ->
        generateSequence { zip.nextEntry }.take(ENTRIES_MAX).mapNotNull { entry ->
            // What was deleted from the account is in there too, and the profile, which is nobody's business.
            val wanted = !entry.isDirectory && entry.name.endsWith(".csv", ignoreCase = true) && kindOf(entry.name) != null
            if (wanted) zip.upTo(LETTERBOXD_FILE_MAX)?.let { readList(entry.name, it.toString(Charsets.UTF_8)) } else null
        }.toList().sortedBy { it.kind }
    }
}

private fun InputStream.upTo(limit: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val part = ByteArray(16 * 1024)
    while (true) {
        val read = read(part)
        if (read < 0) return out.toByteArray()
        out.write(part, 0, read)
        if (out.size() > limit) return null
    }
}

/** What a file in the export is, by its place there. Null for what isn't a list of films. */
private fun kindOf(path: String): LetterboxdList.Kind? {
    val name = path.substringAfterLast('/').lowercase()
    val folders = path.lowercase().split('/').dropLast(1)
    if ("deleted" in folders || "orphaned" in folders) return null
    return when (val folder = folders.lastOrNull().orEmpty()) {
        "lists" -> LetterboxdList.Kind.LIST
        "likes" -> LetterboxdList.Kind.LIKES.takeIf { name == "films.csv" }
        else -> when {
            name.startsWith("watchlist") -> LetterboxdList.Kind.WATCHLIST
            name.startsWith("watched") -> LetterboxdList.Kind.WATCHED
            name.startsWith("ratings") -> LetterboxdList.Kind.RATINGS
            name.startsWith("diary") -> LetterboxdList.Kind.DIARY
            name in OTHER_FILES || folder.isNotEmpty() -> null
            else -> LetterboxdList.Kind.LIST
        }
    }
}

private val OTHER_FILES = setOf("profile.csv", "comments.csv", "reviews.csv")

private fun readList(path: String, text: String): LetterboxdList? {
    val kind = kindOf(path) ?: return null
    val lines = readCsv(text.removePrefix("\uFEFF"))
    val header = lines.indexOfFirst { "Name" in it && "Year" in it }.takeIf { it >= 0 } ?: return null
    val name = lines[header].indexOf("Name")
    val year = lines[header].indexOf("Year")
    val date = lines[header].indexOf("Date")
    var rows = lines.drop(header + 1).filter { !it.getOrNull(name).isNullOrBlank() }
    // Dated files begin with the oldest; a list has the order its maker gave it.
    if (date >= 0) rows = rows.sortedByDescending { it.getOrNull(date).orEmpty() }
    val films = rows.map { LetterboxdFilm(it[name].trim(), it.getOrNull(year)?.trim()?.toIntOrNull()) }.distinct()
    if (films.isEmpty()) return null
    return LetterboxdList(kind, if (kind == LetterboxdList.Kind.LIST) listName(lines.take(header)) ?: path.fileTitle() else null, films)
}

/** A list's file starts with a few lines about the list itself. */
private fun listName(about: List<List<String>>): String? {
    val header = about.indexOfFirst { "Name" in it }.takeIf { it >= 0 } ?: return null
    return about.getOrNull(header + 1)?.getOrNull(about[header].indexOf("Name"))?.trim()?.ifEmpty { null }
}

private fun String.fileTitle() = substringAfterLast('/').substringBeforeLast('.').replace('-', ' ').trim().replaceFirstChar(Char::titlecase).ifEmpty { "Letterboxd" }

/** The fields of a CSV text, line by line. A field in quotes may hold commas, line ends and doubled quotes. */
internal fun readCsv(text: String): List<List<String>> {
    val lines = ArrayList<List<String>>()
    var line = ArrayList<String>()
    val field = StringBuilder()
    var quoted = false
    fun endLine() {
        line.add(field.toString())
        field.clear()
        if (line.size > 1 || line[0].isNotEmpty()) lines.add(line)
        line = ArrayList()
    }
    var at = 0
    while (at < text.length) {
        val c = text[at]
        when {
            quoted && c == '"' && text.getOrNull(at + 1) == '"' -> { field.append('"'); at++ }
            c == '"' -> quoted = !quoted
            quoted -> field.append(c)
            c == ',' -> { line.add(field.toString()); field.clear() }
            c == '\n' -> endLine()
            c != '\r' -> field.append(c)
        }
        at++
    }
    endLine()
    return lines
}
