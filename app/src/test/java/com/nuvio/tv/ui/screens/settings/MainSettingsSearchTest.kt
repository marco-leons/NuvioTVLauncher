package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.R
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
    fun `guide clock result leads to the Guide page`() {
        val catalogue = settingsSearchCatalogue(mapOf(SettingsCategory.LIVE_GUIDE to "Guide"), false) { id ->
            when (id) {
                R.string.iptv_settings_24_hour_clock -> "24-hour clock"
                else -> "resource $id"
            }
        }
        val result = findSettings(catalogue, "24-hour clock").single()
        assertEquals("Guide", result.breadcrumb)
        assertEquals(SettingsSearchDestination(SettingsCategory.LIVE_GUIDE), result.destination)
        assertTrue(catalogue.all { it.category == SettingsCategory.LIVE_GUIDE })
    }
}
