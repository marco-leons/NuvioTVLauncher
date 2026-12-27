package com.nuvio.tv.core.setupshare

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.net.URI

/**
 * What may be in a shared setup. Everything is a list of what is allowed, used both when a code is made (nothing private
 * goes in) and when one is loaded (it comes from someone else, so nothing in it is trusted).
 */
object SetupShareFilter {
    /** What a setting's value must look like. */
    sealed interface Rule {
        data object Switch : Rule
        data class Number(val range: IntRange) : Rule
        /** A choice's name; the setting itself falls back to its default for a name it doesn't know. */
        data object Word : Rule
    }

    const val THEME_STORE = "theme_settings"
    const val LAYOUT_STORE = "layout_settings"
    const val LAUNCHER_SKIN = "$THEME_STORE/launcher_skin"
    const val SETTINGS_SKIN = "$THEME_STORE/settings_skin"
    private const val WORD = 64
    private const val NAME = 80
    private const val KEY = 200
    private const val URL = 500
    private const val LIST_DATA = 16_000
    private const val MOST_ROWS = 300
    private const val MOST_COLLECTIONS = 60
    private const val MOST_FOLDERS = 100
    private const val MOST_APPS = 500

    val THEME: Map<String, Rule> = buildMap {
        for (key in listOf("selected_theme", "custom_theme_colors", "selected_font", "settings_ui_style", "launcher_skin", "settings_skin"))
            put("$THEME_STORE/$key", Rule.Word)
        for (key in listOf("amoled_mode", "amoled_surfaces_mode")) put("$THEME_STORE/$key", Rule.Switch)
    }

    /** Layout settings, then the launcher's own ("<preferences file>/<key>"). */
    val LOOK: Map<String, Rule> = buildMap {
        for (key in listOf(
            "card_depth_enabled", "card_depth_cast_enabled", "card_depth_continue_watching_enabled", "card_depth_episode_cards_enabled",
            "card_depth_posters_enabled", "card_depth_trailers_enabled", "detail_season_posters_enabled", "focused_poster_backdrop_expand_enabled",
            "modern_landscape_posters_enabled", "modern_sidebar_enabled", "modern_sidebar_blur_enabled", "poster_labels_enabled",
            "modern_poster_labels_enabled", "sidebar_collapsed_by_default", "always_show_landscape_clearlogo", "catalog_addon_name_enabled",
            "catalog_type_suffix_enabled", "classic_focus_gradient_enabled", "hero_section_enabled", "modern_hero_full_screen_backdrop",
            "use_episode_thumbnails_in_cw"
        )) put("$LAYOUT_STORE/$key", Rule.Switch)
        for (key in listOf("card_depth_edge_coverage", "card_depth_edge_strength", "card_depth_sheen_strength"))
            put("$LAYOUT_STORE/$key", Rule.Number(0..100))
        put("$LAYOUT_STORE/focused_poster_backdrop_expand_delay_seconds", Rule.Number(0..30))
        put("$LAYOUT_STORE/poster_card_corner_radius_dp", Rule.Number(0..60))
        put("$LAYOUT_STORE/poster_card_width_dp", Rule.Number(60..300))
        put("$LAYOUT_STORE/poster_card_height_dp", Rule.Number(80..450))
        for (key in listOf("selected_layout", "continue_watching_card_style")) put("$LAYOUT_STORE/$key", Rule.Word)
        for (key in listOf("shape", "menu_shape", "row_size_v2", "name_mode", "row_orientation")) put("launcher_app_tile_shape/$key", Rule.Word)
        put("launcher_clock/mode", Rule.Word)
        put("launcher_menu_logo/shown", Rule.Switch)
    }

    /** The preferences files of [LOOK] that aren't a profile's DataStore. */
    val LAUNCHER_FILES = setOf("launcher_app_tile_shape", "launcher_clock", "launcher_menu_logo")

    /** Rows of Live TV that mean the same on every TV. Groups, playlists and On Demand categories are someone's own. */
    val LIVE_KINDS = setOf("sports", "downloads", "recordings", "channels")
    /** ChannelGroup.FAVORITES and RECENT. */
    private val LIVE_CHANNEL_SOURCES = setOf("__fav__", "__recent__")

    /** [setup] with only what is allowed in it. */
    fun clean(setup: SharedSetup): SharedSetup {
        val collections = JsonArray(setup.collections.take(MOST_COLLECTIONS).mapNotNull(::cleanCollection))
        val ids = collections.mapNotNull { ((it as JsonObject)["id"] as? JsonPrimitive)?.contentOrNull }.toSet()
        return SharedSetup(
            settings = setup.settings.filter { (key, value) -> (THEME[key] ?: LOOK[key])?.let { fits(it, value) } == true },
            addedTheme = setup.addedTheme,
            rows = setup.rows.mapNotNull(::cleanRow).filter { it.kind != SharedRowKind.COLLECTION || it.id in ids }
                .distinctBy { Triple(it.kind, it.id, it.data) }.take(MOST_ROWS),
            collections = collections,
            apps = setup.apps?.let { apps ->
                SharedApps(
                    apps.order.filter(::isAppId).take(MOST_APPS),
                    apps.folders.take(MOST_FOLDERS).filter { isAppId(it.id) }
                        .map { SharedFolder(it.id, line(it.name, NAME), it.apps.filter(::isAppId).take(MOST_APPS)) }
                )
            }
        )
    }

    private fun fits(rule: Rule, value: JsonPrimitive): Boolean = when (rule) {
        Rule.Switch -> !value.isString && value.booleanOrNull != null
        is Rule.Number -> !value.isString && value.intOrNull?.let { it in rule.range } == true
        Rule.Word -> value.isString && value.content.length in 1..WORD && value.content.all { it.isLetterOrDigit() || it in "_-#,.:" }
    }

    private fun cleanRow(row: SharedRow): SharedRow? {
        val fine = when (row.kind) {
            SharedRowKind.KEY -> isPublicKey(row.id)
            SharedRowKind.DISCOVER -> isPublicKey(row.id)
            SharedRowKind.COLLECTION -> row.id.length in 1..KEY
            SharedRowKind.LIVE -> row.id in LIVE_KINDS && isPublicLiveSource(row.id, row.data)
            SharedRowKind.LIST -> row.data.length in 2..LIST_DATA
        }
        if (!fine) return null
        return row.copy(name = line(row.name, NAME), title = line(row.title, NAME), addon = line(row.addon, NAME))
    }

    fun isPublicLiveSource(kind: String, source: String): Boolean = when (kind) {
        "channels" -> source in LIVE_CHANNEL_SOURCES
        "sports" -> source.length <= KEY * 5 && source.all { it.isLetterOrDigit() || it in "_-.,: /" } && !source.contains("//")
        "downloads", "recordings" -> source.isEmpty()
        else -> false
    }

    /** False for a key with an address in it, or a part that looks like someone's own id or token. */
    fun isPublicKey(key: String): Boolean = key.length in 1..KEY && !key.contains("://") && !looksPersonal(key)

    private val UUID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    private val MAIL = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")

    private fun looksPersonal(text: String): Boolean = UUID.containsMatchIn(text) || MAIL.containsMatchIn(text) ||
        text.split(Regex("[^A-Za-z0-9]+")).any { part ->
            val digits = part.count(Char::isDigit)
            (part.length >= 16 && digits >= 2 && part.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) ||
                (part.length >= 20 && digits >= 2 && digits < part.length && part.any(Char::isLetter))
        }

    /** A picture's address when anyone can open it: https, no sign-in, no query, not on a home network. */
    fun publicUrl(url: String?): String? {
        if (url.isNullOrBlank() || url.length > URL) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (uri.scheme?.lowercase() != "https" || uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
        // A name with a real ending: no plain numbers, "localhost" or "nas.local".
        if ('.' !in host || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa")) return null
        return url.takeIf { host.substringAfterLast('.').any(Char::isLetter) }
    }

    private val COLLECTION_KEYS = setOf("id", "title", "pinToTop", "focusGlowEnabled", "viewMode", "showAllTab")
    private val FOLDER_KEYS = setOf("id", "title", "focusGifEnabled", "coverEmoji", "tileShape", "hideTitle")
    private val FOLDER_URLS = setOf("coverImageUrl", "focusGifUrl", "heroBackdropUrl", "heroVideoUrl", "titleLogoUrl")
    private val SOURCE_KEYS = setOf(
        "provider", "addonId", "type", "catalogId", "genre", "tmdbSourceType", "title", "tmdbId", "traktListId", "mediaType", "sortBy", "sortHow"
    )

    /** A collection in CollectionsDataStore's form, with only the fields above, or null when nothing is left to show. */
    private fun cleanCollection(element: JsonElement): JsonObject? {
        val from = element as? JsonObject ?: return null
        if (from.word("id") == null || from.word("title") == null) return null
        val folders = (from["folders"] as? JsonArray).orEmpty().take(MOST_FOLDERS).mapNotNull { folder ->
            val f = folder as? JsonObject ?: return@mapNotNull null
            if (f.word("id") == null || f.word("title") == null) return@mapNotNull null
            val sources = (f["sources"] as? JsonArray).orEmpty().take(MOST_FOLDERS).mapNotNull(::cleanSource)
            if (sources.isEmpty()) return@mapNotNull null
            JsonObject(f.kept(FOLDER_KEYS) + f.urls(FOLDER_URLS) + ("sources" to JsonArray(sources)))
        }
        if (folders.isEmpty()) return null
        return JsonObject(from.kept(COLLECTION_KEYS) + from.urls(setOf("backdropImageUrl")) + ("folders" to JsonArray(folders)))
    }

    private fun cleanSource(element: JsonElement): JsonObject? {
        val from = element as? JsonObject ?: return null
        if (from.word("provider") == null) return null
        for (key in listOf("addonId", "catalogId")) if (from.word(key)?.let(::isPublicKey) == false) return null
        val filters = (from["filters"] as? JsonObject)?.let { f -> JsonObject(f.kept(f.keys)) }
        return JsonObject(from.kept(SOURCE_KEYS) + (if (filters != null) mapOf("filters" to filters) else emptyMap()))
    }

    private fun JsonObject.word(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.kept(keys: Set<String>): Map<String, JsonElement> = filter { (key, value) ->
        key in keys && value is JsonPrimitive && value.contentOrNull != null && value.content.length <= KEY
    }

    private fun JsonObject.urls(keys: Set<String>): Map<String, JsonElement> =
        filter { (key, _) -> key in keys && publicUrl(word(key)) != null }

    private fun isAppId(id: String) = id.length in 1..KEY && id.all { it.isLetterOrDigit() || it in "._-:" }

    private fun line(text: String, most: Int) = text.filterNot(Char::isISOControl).trim().take(most)
}
