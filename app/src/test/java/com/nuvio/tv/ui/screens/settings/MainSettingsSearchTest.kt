package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AdvancedArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MainSettingsSearchTest {
    @Test
    fun `a title match outranks subtitle and breadcrumb matches`() {
        val actual = SettingsSearchResult(SettingsCategory.LIVE_TV, "Hidden Groups", "Live TV › Setup")
        val related = SettingsSearchResult(SettingsCategory.SPORTS, "Preferred Channels", "Sports", "Filter by hidden groups")
        assertEquals(listOf(actual, related), findSettings(listOf(related, actual), "  Hidden  Groups "))
        assertTrue(findSettings(listOf(related, actual), "  ").isEmpty())
    }

    @Test
    fun `guide clock result retains its live tab and section`() {
        val catalogue = settingsSearchCatalogue(mapOf(SettingsCategory.LIVE_TV to "Live TV"), SettingsDepth()) { id ->
            when (id) {
                R.string.iptv_settings_24_hour_clock -> "24-hour clock"
                R.string.iptv_settings_guide -> "Guide"
                else -> "resource $id"
            }
        }
        val result = findSettings(catalogue, "24-hour clock").single()
        assertEquals("Live TV › Guide", result.breadcrumb)
        assertEquals(SettingsSearchDestination(SettingsCategory.LIVE_TV, "layout", LiveTvPage.GUIDE), result.destination)
        assertTrue(catalogue.all { it.category == SettingsCategory.LIVE_TV })
    }

    @Test
    fun `backing up by scanning a code with your phone is not offered on the phone`() {
        fun titles(phone: Boolean) = settingsSearchCatalogue(mapOf(SettingsCategory.SHARING to "Account"), SettingsDepth(), phone) { "resource $it" }.map { it.title }
        assertTrue("resource ${R.string.iptv_backup_with_phone}" in titles(phone = false))
        assertTrue("resource ${R.string.iptv_backup_with_phone}" !in titles(phone = true))
        assertTrue("resource ${R.string.iptv_backup_save_on_tv}" in titles(phone = true))
    }

    @Test
    fun `sidebar settings are found by the names they had before`() {
        val catalogue = settingsSearchCatalogue(mapOf(SettingsCategory.SIDE_MENU to "Sidebar"), SettingsDepth()) { "resource $it" }
        fun found(query: String) = findSettings(catalogue, query).map { it.title }
        assertEquals(listOf("resource ${R.string.iptv_side_menu_put_back_the_usual_order}"), found("Put Back the Usual Order"))
        assertEquals(listOf("resource ${R.string.iptv_settings_open_the_app_on}"), found("When the App Starts"))
        assertTrue("resource ${R.string.iptv_settings_line_above_live_tv}" in found("How the Menu Looks"))
        assertTrue("resource ${R.string.layout_modern_sidebar_blur}" in found("Sidebar & Navigation"))
    }

    @Test
    fun `Essential finds the hidden settings too, and says what they need`() {
        val categories = mapOf(SettingsCategory.LAYOUT to "Layout", SettingsCategory.PLAYBACK to "Playback", SettingsCategory.LIVE_TV to "Live TV")
        fun catalogue(depth: SettingsDepth) = settingsSearchCatalogue(categories, depth) { "resource $it" }
        fun List<SettingsSearchResult>.unlocks(title: Int) = single { it.title == "resource $title" }.unlocks

        val essential = catalogue(SettingsDepth(all = false))
        assertEquals(AdvancedArea.POSTERS, essential.unlocks(R.string.layout_landscape_posters))
        assertEquals(AdvancedArea.PLAYBACK, essential.unlocks(R.string.playback_skip_intro))
        assertEquals(AdvancedArea.LIVE_TV, essential.unlocks(R.string.iptv_settings_buffer_size))
        assertEquals(null, essential.unlocks(R.string.layout_show_hero))
        // On both Playback pages: only the one that shows now.
        assertEquals(null, essential.unlocks(R.string.autoplay_post_play_recommendations))

        assertEquals(null, catalogue(SettingsDepth(all = false, areas = setOf(AdvancedArea.POSTERS))).unlocks(R.string.layout_landscape_posters))
        assertTrue(catalogue(SettingsDepth()).all { it.unlocks == null })
    }
}
