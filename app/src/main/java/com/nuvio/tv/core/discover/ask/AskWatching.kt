package com.nuvio.tv.core.discover.ask

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/* What the player asks the AI: a recap up to here, and subtitle lines in another language. */

/** All a recap is made from; nothing in it is from after the place the viewer has reached. */
data class RecapMaterial(
    val title: String,
    /** "S1E4", or null for a movie. */
    val episode: String?,
    /** "S1E1 Name: what happens", oldest first. */
    val earlier: List<String>,
    /** The lines spoken so far in what is playing. */
    val spoken: String
)

sealed interface AskTranslation {
    /** By the line's place in what was asked; a line that is missing wasn't translated. */
    data class Lines(val byIndex: Map<Int, String>) : AskTranslation
    data class Failed(val failure: AskFailure) : AskTranslation
}

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

private fun string() = buildJsonObject { put("type", "string") }

private fun schemaOf(vararg fields: Pair<String, JsonObject>): JsonObject = buildJsonObject {
    put("type", "object")
    put("additionalProperties", false)
    put("required", strings(*fields.map { it.first }.toTypedArray()))
    putJsonObject("properties") { fields.forEach { (name, type) -> put(name, type) } }
}

internal fun buildRecapPrompt(material: RecapMaterial, answerLanguage: String): AskPrompt {
    val system = """
        You remind a viewer of a TV app what has happened so far in what they are watching. Answer with JSON only, in this shape:
        {"recap":"..."}
        - recap: what happened up to now, in at most 110 words, in $answerLanguage, in plain sentences. End with where the viewer is now.
        - Use only the text below. You may know this title: never mention, hint at or correct anything that the text does not say, because it would spoil what comes next.
        - The spoken lines have no names with them. Leave out who said something when it is not clear.
        - If the text says too little for a recap, return an empty recap.
    """.trimIndent()
    val user = buildString {
        append("Watching: ").append(material.title)
        material.episode?.let { append(' ').append(it) }
        if (material.earlier.isNotEmpty()) append("\n\nEarlier episodes:\n").append(material.earlier.joinToString("\n"))
        if (material.spoken.isNotBlank()) append("\n\nSpoken so far in this ").append(if (material.episode == null) "film" else "episode").append(":\n").append(material.spoken)
    }
    return AskPrompt(system, user, schemaOf("recap" to string()))
}

internal fun parseRecap(text: String): String? {
    val start = text.indexOf('{')
    val end = text.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    val root = runCatching { json.parseToJsonElement(text.substring(start, end + 1)).jsonObject }.getOrNull() ?: return null
    return (root["recap"] as? JsonPrimitive)?.contentOrNull?.trim()?.ifBlank { null }
}

internal fun buildTranslatePrompt(lines: List<String>, language: String, title: String): AskPrompt {
    val system = """
        You translate the subtitles of "$title" into $language. Answer with JSON only, in this shape:
        {"lines":[{"n":1,"t":"..."}]}
        - One entry for each numbered line, with the same number. t: only the translation of that line. Never join, split, skip or explain lines.
        - Natural spoken $language, short enough to read. Keep names, and keep tags such as <i> and line breaks (written as \n).
        - The lines follow one another: use the lines around a line to understand it.
    """.trimIndent()
    val user = lines.withIndex().joinToString("\n") { (i, line) -> "${i + 1}. ${line.trim().replace("\n", "\\n")}" }
    val line = schemaOf("n" to buildJsonObject { put("type", "integer") }, "t" to string())
    return AskPrompt(system, user, schemaOf("lines" to buildJsonObject { put("type", "array"); put("items", line) }))
}

private val TRANSLATED_LINE = Regex("""\{[^{}]*"t"\s*:\s*"(?:[^"\\]|\\.)*"[^{}]*\}""")

/** Reads the lines one by one, so an answer that stops half way still gives the ones before it. */
internal fun parseTranslation(text: String, size: Int): Map<Int, String> =
    TRANSLATED_LINE.findAll(text).mapNotNull { found ->
        val line = runCatching { json.parseToJsonElement(found.value).jsonObject }.getOrNull() ?: return@mapNotNull null
        val index = (line["n"] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() }?.minus(1)?.takeIf { it in 0 until size }
        val words = (line["t"] as? JsonPrimitive)?.contentOrNull?.replace("\\n", "\n")?.trim()?.ifBlank { null }
        if (index == null || words == null) null else index to words
    }.toMap()
