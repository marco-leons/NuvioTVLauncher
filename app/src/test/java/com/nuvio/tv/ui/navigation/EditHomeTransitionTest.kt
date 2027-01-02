package com.nuvio.tv.ui.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditHomeTransitionTest {
    private val home = Screen.Home.route
    private val edit = Screen.CatalogOrder.route

    @Test
    fun `only between Home and Edit Home`() {
        assertTrue(EditHomeTransition.applies(home, edit))
        assertTrue(EditHomeTransition.applies(edit, home))
        assertFalse(EditHomeTransition.applies(edit, Screen.Collections.route))
        assertFalse(EditHomeTransition.applies(Screen.Collections.route, edit))
        assertFalse(EditHomeTransition.applies(home, Screen.Collections.route))
    }
}
