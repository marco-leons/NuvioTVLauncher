package com.nuvio.tv.ui.screens.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.DeviceLocalPlayerPreferences
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.launcher.PopOutPart
import com.nuvio.tv.launcher.popOutEntries
import com.nuvio.tv.launcher.testMenu
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.model.LiveTvSettings
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Reset This Page": the page's own settings go back, and what someone made or put in stays. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PageDefaultsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val factory = ProfileDataStoreFactory(context)
    private val live = mockk<LiveTvPreferences>()
    private val defaults = PageDefaults(
        context, mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }, factory, live, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        DeviceLocalPlayerPreferences(context)
    )

    @Test fun `only pages with settings can be reset`() {
        assertTrue(PageDefaults.has(SideMenuPages.HOME))
        listOf("LAUNCHER", "VPN", "SHARING", "DEFAULT_LAUNCHER", "LIVE_SETUP", "LIVE_SAFETY", SideMenuPages.DOWNLOADS, SideMenuPages.LIBRARY).forEach { assertFalse(it, PageDefaults.has(it)) }
        val ids = popOutEntries(testMenu(), SettingsCategory.entries).map { it.id }
        assertTrue(ids.containsAll(listOf(PopOutPart.SIDEBAR, PopOutPart.LIVE_INFO, PopOutPart.CARDS).map { it.id }.filter(PageDefaults::has)))
    }

    @Test fun `Home's look goes back and its rows stay`() = runBlocking {
        val store = factory.get(1, "layout_settings")
        val layout = stringPreferencesKey("selected_layout")
        val rows = stringPreferencesKey("home_catalog_order_keys")
        store.edit { it[layout] = "GRID"; it[rows] = "a,b" }
        defaults.reset(SideMenuPages.HOME)
        val saved = store.data.first()
        assertNull(saved[layout])
        assertEquals("a,b", saved[rows])
    }

    @Test fun `what Setup Sync carries is written down, so it can't come back`() = runBlocking {
        val store = factory.get(1, "player_settings")
        val subtitles = booleanPreferencesKey("use_libass")
        store.edit { it[subtitles] = false }
        defaults.reset(SettingsCategory.PLAYBACK.name)
        assertEquals(true, store.data.first()[subtitles])

        val weather = context.getSharedPreferences("launcher_weather", Context.MODE_PRIVATE)
        weather.edit().putString("units", "f").putString("city", "Utrecht").commit()
        defaults.reset(PopOutPart.QUICK_SETTINGS.id)
        assertEquals("auto", weather.getString("units", null))
        assertEquals("Utrecht", weather.getString("city", null))
    }

    @Test fun `a page of Live TV only puts back its own settings`() = runBlocking {
        val change = slot<(LiveTvSettings) -> LiveTvSettings>()
        coEvery { live.updateSettings(capture(change)) } returns Unit
        defaults.reset(SideMenuPages.SEARCH)
        val mine = LiveTvSettings(searchPreview = false, smallHeader = true, parentalPin = "1234")
        assertEquals(mine.copy(searchPreview = LiveTvSettings().searchPreview), change.captured(mine))
    }
}
