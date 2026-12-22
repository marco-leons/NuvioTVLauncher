package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.ui.screens.settings.settingsSearchCatalogue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GearPanelTilesTest {
    @Test
    fun `moving a tile steps over the shown ones and leaves hidden ones in place`() {
        val all = listOf("a", "hidden", "b", "c", "d")
        val shown = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "hidden", "a", "c", "d"), moveGearTile(all, shown, "a", 1))
        assertEquals(listOf("a", "hidden", "d", "b", "c"), moveGearTile(all, shown, "d", -2))
        assertEquals(all, moveGearTile(all, shown, "hidden", 1))
    }

    @Test
    fun `a setting keeps its id when the language changes`() {
        val category = mapOf(SettingsCategory.LIVE_GUIDE to "Guide")
        val english = settingsSearchCatalogue(category, false) { "text $it" }
        val dutch = settingsSearchCatalogue(category, false, englishString = { "text $it" }) { "tekst $it" }
        assertEquals(english.map { it.gearTileId }, dutch.map { it.gearTileId })
        assertEquals("page:LIVE_GUIDE", dutch.first().gearTileId)
    }

    @Test
    fun `a saved list is read back without repeats and rubbish is ignored`() {
        assertEquals(listOf("apps", "library"), GearPanelTiles.decode("""["apps","library","apps"]"""))
        assertEquals(emptyList<String>(), GearPanelTiles.decode("[]"))
        assertNull(GearPanelTiles.decode("nope"))
        assertNull(GearPanelTiles.decode(null))
    }
}
