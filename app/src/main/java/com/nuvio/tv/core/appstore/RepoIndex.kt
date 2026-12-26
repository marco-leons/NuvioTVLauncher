package com.nuvio.tv.core.appstore

import com.squareup.moshi.JsonReader

/** An app as F-Droid's kind of list has it. [description] is kept on disk and read only for the page of one app. */
internal data class RepoApp(
    val packageName: String,
    val name: String,
    val summary: String,
    val description: String,
    /** Path of its picture, under the list's own address. */
    val icon: String?,
    val repo: String?,
    val tv: Boolean,
    /** The newest file for this TV, one for each signature. */
    val files: List<StoreFile>
)

/** What decides which of an app's files fit, and in which language its texts are. */
internal data class RepoDevice(val sdk: Int, val abis: List<String>, val languages: List<String>)

/**
 * Reads the list of an F-Droid repository (index-v2.json) as it comes in. The one of F-Droid is 80 MB, so it is never in
 * memory as a whole: only one app at a time is.
 */
internal class RepoIndex(private val json: JsonReader, private val source: StoreSource, private val address: String, private val device: RepoDevice) {

    /** Gives every app with a file for this TV to [emit]. */
    fun read(emit: (RepoApp) -> Unit) = json.each { key ->
        if (key == "packages") json.each { app(it)?.let(emit) } else json.skipValue()
    }

    /** Goes through the object [this] is at; [on] reads or skips the value of each name. */
    private fun JsonReader.each(on: (String) -> Unit) {
        if (peek() != JsonReader.Token.BEGIN_OBJECT) return skipValue()
        beginObject()
        while (hasNext()) on(nextName())
        endObject()
    }

    private fun text(): String? = if (json.peek() == JsonReader.Token.STRING || json.peek() == JsonReader.Token.NUMBER) json.nextString() else { json.skipValue(); null }

    private fun strings(): List<String> {
        val all = mutableListOf<String>()
        if (json.peek() != JsonReader.Token.BEGIN_ARRAY) { json.skipValue(); return all }
        json.beginArray()
        while (json.hasNext()) text()?.let(all::add)
        json.endArray()
        return all
    }

    /** A text, or anything else, that is there once for each language: the one of the user, English, or the first. */
    private fun <T : Any> localized(value: () -> T?): T? {
        var best: T? = null
        var rank = Int.MAX_VALUE
        json.each { language ->
            val at = device.languages.indexOf(language).takeIf { it >= 0 } ?: device.languages.size
            if (at < rank) value()?.let { best = it; rank = at } else json.skipValue()
        }
        return best
    }

    private fun app(packageName: String): RepoApp? {
        var name: String? = null
        var summary: String? = null
        var description: String? = null
        var icon: String? = null
        var sourceCode: String? = null
        var tv = false
        val files = mutableListOf<StoreFile>()
        json.each { part ->
            when (part) {
                "metadata" -> json.each { key ->
                    when (key) {
                        "name" -> name = localized(::text)
                        "summary" -> summary = localized(::text)
                        "description" -> description = localized(::text)
                        "icon" -> icon = localized { path() }
                        "sourceCode" -> sourceCode = text()
                        else -> json.skipValue()
                    }
                }
                "versions" -> json.each { version()?.let { (file, forTv) -> files += file; tv = tv || forTv } }
                else -> json.skipValue()
            }
        }
        // The newest of each signature: an app installed with one can't be updated to another.
        val newest = files.groupBy { it.signers }.map { (_, same) -> same.maxBy { it.versionCode ?: 0 } }.sortedByDescending { it.versionCode }
        if (newest.isEmpty()) return null
        return RepoApp(packageName, plain(name ?: packageName, NAME_MAX), plain(summary.orEmpty(), SUMMARY_MAX), plain(description.orEmpty(), DESCRIPTION_MAX), icon, githubRepo(sourceCode), tv, newest)
    }

    private fun path(): String? {
        var path: String? = null
        json.each { if (it == "name") path = text() else json.skipValue() }
        return path
    }

    /** A version's file and whether it is made for a TV; null when it doesn't run here, or is a test version. */
    private fun version(): Pair<StoreFile, Boolean>? {
        var path = ""
        var sha = ""
        var size = 0L
        var versionName = ""
        var versionCode = 0L
        var minSdk = 1
        var maxSdk = Int.MAX_VALUE
        var abis = emptyList<String>()
        var signers = emptySet<String>()
        var test = false
        var tv = false
        json.each { part ->
            when (part) {
                "file" -> json.each { key ->
                    when (key) {
                        "name" -> path = text().orEmpty()
                        "sha256" -> sha = text().orEmpty()
                        "size" -> size = text()?.toLongOrNull() ?: 0
                        else -> json.skipValue()
                    }
                }
                "releaseChannels" -> test = strings().isNotEmpty()
                "manifest" -> json.each { key ->
                    when (key) {
                        "versionName" -> versionName = text().orEmpty()
                        "versionCode" -> versionCode = text()?.toLongOrNull() ?: 0
                        "nativecode" -> abis = strings()
                        "maxSdkVersion" -> maxSdk = text()?.toIntOrNull() ?: maxSdk
                        "usesSdk" -> json.each { if (it == "minSdkVersion") minSdk = text()?.toIntOrNull() ?: 1 else json.skipValue() }
                        "signer" -> json.each { if (it == "sha256") signers = strings().map(String::lowercase).toSet() else json.skipValue() }
                        "features" -> tv = features().any { "leanback" in it || it == "android.hardware.type.television" }
                        else -> json.skipValue()
                    }
                }
                else -> json.skipValue()
            }
        }
        val runs = device.sdk in minSdk..maxSdk && (abis.isEmpty() || abis.any { it in device.abis })
        if (test || !runs || sha.isEmpty() || !path.startsWith("/") || signers.isEmpty()) return null
        return StoreFile(source, versionName, versionCode, address + path, sha.lowercase(), size, signers) to tv
    }

    private fun features(): List<String> {
        val names = mutableListOf<String>()
        if (json.peek() != JsonReader.Token.BEGIN_ARRAY) { json.skipValue(); return names }
        json.beginArray()
        while (json.hasNext()) json.each { if (it == "name") text()?.let(names::add) else json.skipValue() }
        json.endArray()
        return names
    }

    companion object {
        private const val NAME_MAX = 60
        private const val SUMMARY_MAX = 120
        private const val DESCRIPTION_MAX = 900
        private val GITHUB = Regex("^https?://(?:www\\.)?github\\.com/([\\w.-]+)/([\\w.-]+)", RegexOption.IGNORE_CASE)
        private val TAGS = Regex("<[^>]*>")
        private val SPACES = Regex("[ \\t\\r\\u000B\\u000C]+")
        private val LINES = Regex("\\n\\s*\\n\\s*")
        private val ENTITIES = mapOf("&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'", "&nbsp;" to " ", "&amp;" to "&")

        fun githubRepo(address: String?): String? = GITHUB.find(address.orEmpty())
            ?.let { "${it.groupValues[1]}/${it.groupValues[2].removeSuffix(".git")}" }

        /** [text] without its HTML, cut off at a word after [max] letters. */
        fun plain(text: String, max: Int): String {
            var clean = text.replace(TAGS, "")
            ENTITIES.forEach { (code, sign) -> clean = clean.replace(code, sign) }
            clean = clean.replace(SPACES, " ").replace(LINES, "\n\n").trim()
            return if (clean.length <= max) clean else clean.take(max).substringBeforeLast(' ') + "…"
        }
    }
}
