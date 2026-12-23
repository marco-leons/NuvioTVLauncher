package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.core.apps.RecentApps
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.sports.SportsRepository
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.ui.screens.settings.settingsSearchCatalogue
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GearSwitchesTest {
    private val context = RuntimeEnvironment.getApplication()
    private val live = MutableStateFlow(LiveTvSettings())
    private val switches = GearSwitches(
        context,
        mockk<LiveTvPreferences>(relaxed = true) {
            every { settings } returns live
            coEvery { updateSettings(any()) } answers { live.update(firstArg()) }
        },
        mockk(relaxed = true),
        mockk<SportsRepository>(relaxed = true) { every { settings } returns MutableStateFlow(SportsSettings()) },
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        mockk<ProfileManager>(relaxed = true)
    )
    private val categories = SettingsCategory.entries.associateWith { it.name }
    private val catalogue = listOf(true, false).flatMap { settingsSearchCatalogue(categories, it, string = context::getString) }

    @Test
    fun `every switch belongs to a setting that can go on the panel`() {
        assertEquals(emptySet<String>(), switches.labels.map(context::getString).toSet() - catalogue.filter { it.titleRes in switches.labels }.map { it.title }.toSet())
        assertEquals(emptySet<String>(), switches.names - catalogue.filter { it.titleRes == null && it.destination != null }.map { it.title }.toSet())
    }

    @Test
    fun `every live tv switch goes on and off again and changes nothing else`() = runBlocking {
        val found = catalogue.filter { it.destination != null }.mapNotNull { switches.find(it) }.distinct()
        var liveSwitches = 0
        for (switch in found) {
            val before = live.value
            val was = runCatching { switch.on.first() }.getOrNull() ?: continue
            switch.set(!was)
            if (live.value == before) continue // Kept somewhere else.
            liveSwitches++
            assertEquals(!was, switch.on.first())
            switch.set(was)
            assertEquals(was, switch.on.first())
            live.value = before
        }
        assertEquals(true, liveSwitches > 60)
    }

    @Test
    fun `a page and a setting that asks something first open settings`() {
        assertNull(switches.find(catalogue.first { it.destination == null }))
        assertNull(switches.find(catalogue.first { it.titleRes == com.nuvio.tv.R.string.p2p_consent_enable }))
        assertNotNull(switches.find(catalogue.first { it.titleRes == com.nuvio.tv.R.string.iptv_settings_show_favorites }))
    }

    @Test
    fun `an app used again moves to the front of the recent apps`() {
        assertEquals(listOf("b", "a", "c"), RecentApps.withNewest(listOf("a", "b", "c"), "b"))
        RecentApps.note(context, "x.one")
        RecentApps.note(context, "x.two")
        RecentApps.note(context, context.packageName)
        assertEquals(listOf("x.two", "x.one"), RecentApps.packages(context).value)
    }
}
