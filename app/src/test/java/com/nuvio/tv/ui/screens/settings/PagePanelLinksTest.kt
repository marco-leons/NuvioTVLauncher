package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.input.key.Key
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.R
import com.nuvio.tv.launcher.SidebarPageMenuRequest
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Settings links to a page's own panel for what is on it (PagePanelLinks.kt). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PagePanelLinksTest {
    @get:Rule val compose = createComposeRule()
    private fun string(id: Int) = ApplicationProvider.getApplicationContext<android.content.Context>().getString(id)

    @After fun close() = SidebarPageMenuRequest.close()

    @Test fun `every page with a panel is linked from Settings`() =
        assertEquals(PAGES_WITH_SETTINGS, PAGE_PANELS.map { it.page }.toSet())

    @Test fun `Home's settings leave out what its panel has and link to it`() {
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalRowsOnPages provides rowsOnPages(SettingsCategory.LAYOUT, null)) {
                    Column {
                        PagePanelLinks()
                        LayoutHomeContentSection(LayoutSettingsUiState()) {}
                    }
                }
            }
        }
        compose.onNodeWithText(string(R.string.layout_poster_labels)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.layout_overall_ratings)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.layout_catalog_type)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.panel_link_home)).requestFocus()
        compose.onNodeWithText(string(R.string.panel_link_home)).performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(SideMenuPages.HOME, SidebarPageMenuRequest.page.value)
    }

    @Test fun `searching for a setting on a panel leads to its page, and for another to Settings`() {
        val all = SettingsCategory.entries.associateWith { it.name }
        val found = settingsSearchCatalogue(all, SettingsDepth()) { string(it) }
        fun page(title: Int) = found.first { it.title == string(title) && it.destination != null }.let { panelOf(it) { id -> string(id) } }
        assertEquals(SideMenuPages.HOME, page(R.string.layout_poster_labels))
        assertEquals(SideMenuPages.RECORDINGS, page(R.string.iptv_dvr_auto_skip))
        assertEquals(SideMenuPages.SPORTS, page(R.string.sportsui_sx_t_hide_scores))
        assertEquals(SideMenuPages.DOWNLOADS, page(R.string.dls_video_quality))
        assertEquals(SideMenuPages.APPS, page(R.string.launcher_settings_wallpaper))
        assertEquals(SideMenuPages.LIVE_TV, page(R.string.iptv_settings_show_channel_logos))
        assertNull(page(R.string.iptv_settings_quick_channels))
    }
}
