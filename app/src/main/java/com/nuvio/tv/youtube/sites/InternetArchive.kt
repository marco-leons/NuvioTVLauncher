package com.nuvio.tv.youtube.sites

import com.nuvio.tv.core.today.TodayHttp
import com.nuvio.tv.core.today.forUrl
import org.json.JSONArray
import org.json.JSONObject

internal data class ArchiveItem(val id: String, val title: String, val maker: String, val year: String)
internal data class ArchiveFile(val name: String, val title: String, val seconds: Int)

/** The Internet Archive's own search and file lists. Its videos are plain files, which play in Nuvio's player. */
internal class InternetArchive(private val http: TodayHttp) {
    /** The videos of [collection] that people open most. */
    suspend fun popular(collection: String): List<ArchiveItem> = ask("collection:($collection)", sort = "&sort%5B%5D=week+desc")

    /** Videos with [words] in their title: descriptions name far too much else. */
    suspend fun search(words: String): List<ArchiveItem> = ask("title:(${plain(words)})", sort = "")

    /** The videos in [id], each once, in the order the Archive has them. */
    suspend fun files(id: String): List<ArchiveFile> = files(JSONObject(http.text("https://archive.org/metadata/${id.forUrl()}")))

    private suspend fun ask(what: String, sort: String): List<ArchiveItem> {
        val fields = listOf("identifier", "title", "creator", "year").joinToString("") { "&fl%5B%5D=$it" }
        return items(http.text("https://archive.org/advancedsearch.php?q=${"$what AND mediatype:(movies)".forUrl()}$fields$sort&rows=$ROWS&page=1&output=json"))
    }

    companion object {
        private const val ROWS = 40

        /** The kinds of file the player takes, the best one first. */
        private val KINDS = listOf("mp4", "m4v", "mkv", "webm", "mov", "ogv", "avi", "mpeg", "mpg")

        /** The search has signs of its own (quotes, brackets, a colon), which would make a title like "M*A*S*H" fail. */
        internal fun plain(words: String): String = words.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

        fun items(answer: String): List<ArchiveItem> {
            val docs = JSONObject(answer).optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
            return (0 until docs.length()).mapNotNull { i ->
                val doc = docs.getJSONObject(i)
                val id = doc.optString("identifier").ifBlank { return@mapNotNull null }
                ArchiveItem(id, doc.one("title").ifBlank { id }, doc.one("creator"), doc.one("year"))
            }
        }

        fun files(answer: JSONObject): List<ArchiveFile> {
            // Lent out, or not open to everyone.
            if (answer.optJSONObject("metadata")?.one("access-restricted-item") == "true") return emptyList()
            val files = answer.optJSONArray("files") ?: return emptyList()
            return (0 until files.length()).map { files.getJSONObject(it) }
                .filter { it.optString("private") != "true" && it.kind in KINDS }
                // The Archive keeps smaller copies of a video beside it, named after it.
                .groupBy { it.optString("original").ifBlank { it.optString("name") }.withoutKind() }
                .values.map { copies ->
                    val best = copies.minWith(compareBy({ KINDS.indexOf(it.kind) }, { it.optString("name").contains("512kb") }, { -(it.optString("size").toLongOrNull() ?: 0) }))
                    val name = best.optString("name")
                    ArchiveFile(
                        name = name,
                        title = copies.firstNotNullOfOrNull { it.optString("title").ifBlank { null } } ?: name.substringAfterLast('/').withoutKind().replace('_', ' '),
                        seconds = copies.maxOf { seconds(it.optString("length")) }
                    )
                }
        }

        private val JSONObject.kind: String get() = optString("name").substringAfterLast('.', "").lowercase()

        private fun String.withoutKind() = substringBeforeLast('.').removeSuffix("_512kb").removeSuffix(".ia")

        /** The Archive writes a length as "5042.31" or as "1:24:02". */
        internal fun seconds(length: String): Int = length.split(':').fold(0.0) { all, part -> all * 60 + (part.toDoubleOrNull() ?: 0.0) }.toInt()

        /** The Archive sends one word, or a list of them, or a number. */
        private fun JSONObject.one(key: String): String = when (val value = opt(key)) {
            is JSONArray -> value.optString(0)
            null, JSONObject.NULL -> ""
            else -> value.toString()
        }

        fun picture(id: String): String = "https://archive.org/services/img/${id.forUrl()}"

        fun address(id: String, file: String): String =
            "https://archive.org/download/${id.forUrl()}/" + file.split('/').joinToString("/") { it.forUrl().replace("+", "%20") }
    }
}
