package com.nuvio.tv.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GearPanelPinsTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `the side menu's pins are copied once and then left alone`() {
        val pins = GearPanelPins.pins(context)
        val profile = com.nuvio.tv.core.profile.ActiveProfile.id
        GearPanelPins.startFrom(context, profile, listOf("a", "b"))
        assertEquals(listOf("a", "b"), pins.value)

        GearPanelPins.toggle(context, "a")
        GearPanelPins.toggle(context, "nuvio:music")
        GearPanelPins.startFrom(context, profile, listOf("a", "b", "c"))
        assertEquals(listOf("b", "nuvio:music"), pins.value)

        GearPanelPins.reload(context)
        assertEquals(listOf("b", "nuvio:music"), pins.value)
    }
}
