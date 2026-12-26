package com.nuvio.tv.core.setupshare

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/** What a person can put in a code, or take from one. */
enum class SetupPart { THEME, LOOK, ROWS, COLLECTIONS, APPS }

enum class SharedRowKind {
    /** A row of an add-on, or one Nuvio makes itself: the key is the same everywhere. */
    @SerialName("a") KEY,
    /** A ready-made Discover row: [SharedRow.id] is the Discover list. */
    @SerialName("d") DISCOVER,
    /** One of the shared collections: [SharedRow.id] is its id in the code. */
    @SerialName("c") COLLECTION,
    /** Sports, Favorites, Recent, Downloaded or Recordings: [SharedRow.id] is the kind, [SharedRow.data] the source. */
    @SerialName("t") LIVE,
    /** A public list or own filter: [SharedRow.data] is HomeListRowsStore's text. */
    @SerialName("l") LIST
}

@Serializable
data class SharedRow(
    @SerialName("k") val kind: SharedRowKind,
    @SerialName("i") val id: String,
    /** The row's name for the person choosing, not a name to save. */
    @SerialName("n") val name: String = "",
    /** The name its owner typed for it. */
    @SerialName("t") val title: String = "",
    /** The add-on it comes from; blank when it needs none. */
    @SerialName("a") val addon: String = "",
    @SerialName("d") val data: String = "",
    @SerialName("x") val off: Boolean = false
)

@Serializable
data class SharedFolder(@SerialName("i") val id: String, @SerialName("n") val name: String, @SerialName("a") val apps: List<String>)

@Serializable
data class SharedApps(@SerialName("o") val order: List<String> = emptyList(), @SerialName("f") val folders: List<SharedFolder> = emptyList())

/** A launcher setup without anything private in it: see [SetupShareFilter]. */
@Serializable
data class SharedSetup(
    /** By "<store>/<key>", see [SetupShareFilter.THEME] and [SetupShareFilter.LOOK]. */
    @SerialName("s") val settings: Map<String, JsonPrimitive> = emptyMap(),
    /** The added theme in use, as a theme file. */
    @SerialName("m") val addedTheme: JsonObject? = null,
    @SerialName("r") val rows: List<SharedRow> = emptyList(),
    @SerialName("c") val collections: JsonArray = JsonArray(emptyList()),
    @SerialName("a") val apps: SharedApps? = null
) {
    val parts: Set<SetupPart>
        get() = buildSet {
            if (addedTheme != null || settings.keys.any(SetupShareFilter.THEME::containsKey)) add(SetupPart.THEME)
            if (settings.keys.any(SetupShareFilter.LOOK::containsKey)) add(SetupPart.LOOK)
            if (rows.isNotEmpty()) add(SetupPart.ROWS)
            if (collections.isNotEmpty()) add(SetupPart.COLLECTIONS)
            if (apps != null) add(SetupPart.APPS)
        }

    /** Only [parts] of it. A collection's row goes with the collection. */
    fun only(parts: Set<SetupPart>) = SharedSetup(
        settings = settings.filterKeys {
            (SetupPart.THEME in parts && it in SetupShareFilter.THEME) || (SetupPart.LOOK in parts && it in SetupShareFilter.LOOK)
        },
        addedTheme = addedTheme.takeIf { SetupPart.THEME in parts },
        rows = if (SetupPart.ROWS !in parts) emptyList()
        else rows.filter { it.kind != SharedRowKind.COLLECTION || SetupPart.COLLECTIONS in parts },
        collections = if (SetupPart.COLLECTIONS in parts) collections else JsonArray(emptyList()),
        apps = apps.takeIf { SetupPart.APPS in parts }
    )
}

/** A setup as text to copy and paste. All of it is in the text, so no server is needed. */
object SetupCode {
    private const val MARK = "NUVIO1."
    private const val MAX_TEXT = 400_000
    private const val MAX_JSON = 2_000_000
    private const val CHECK_BYTES = 4
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    fun encode(setup: SharedSetup): String {
        val plain = json.encodeToString(SharedSetup.serializer(), setup).toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        val check = CRC32().apply { update(plain) }.value
        for (i in CHECK_BYTES - 1 downTo 0) out.write((check shr (8 * i)).toInt() and 0xFF)
        val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
        DeflaterOutputStream(out, deflater).use { it.write(plain) }
        deflater.end()
        return MARK + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    }

    /** The setup in [text], cleaned like any text from a stranger, or null when it isn't a whole code. Text around the code is fine. */
    fun decode(text: String): SharedSetup? = runCatching {
        if (text.length > MAX_TEXT) return null
        val from = text.indexOf(MARK).takeIf { it >= 0 } ?: return null
        // Chat apps may break a long code over lines.
        val packed = text.substring(from + MARK.length).filterNot { it.isWhitespace() }
            .takeWhile { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }
        val bytes = Base64.getUrlDecoder().decode(packed)
        val check = (0 until CHECK_BYTES).fold(0L) { sum, i -> (sum shl 8) or (bytes[i].toLong() and 0xFF) }
        val plain = unpack(bytes) ?: return null
        if (CRC32().apply { update(plain) }.value != check) return null
        val setup = json.decodeFromJsonElement(SharedSetup.serializer(), known(json.parseToJsonElement(plain.toString(Charsets.UTF_8)) as JsonObject))
        SetupShareFilter.clean(setup)
    }.getOrNull()

    /** Leaves out rows of a kind a newer version added, so the rest can still be read. */
    private fun known(root: JsonObject): JsonObject {
        val rows = root["r"] as? JsonArray ?: return root
        return JsonObject(root + ("r" to JsonArray(rows.filter { row: JsonElement ->
            runCatching { json.decodeFromJsonElement(SharedRow.serializer(), row) }.isSuccess
        })))
    }

    private fun unpack(bytes: ByteArray): ByteArray? {
        val out = ByteArrayOutputStream()
        val inflater = java.util.zip.Inflater(true)
        try {
            InflaterInputStream(ByteArrayInputStream(bytes, CHECK_BYTES, bytes.size - CHECK_BYTES), inflater).use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    // A few bytes can unpack to gigabytes.
                    if (out.size() > MAX_JSON) return null
                }
            }
        } finally {
            inflater.end()
        }
        return out.toByteArray()
    }
}
