package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class HomeWatchedTitlesTest {
    private fun title(name: String) = mockk<MetaPreview> { every { id } returns name; every { apiType } returns "movie" }
    private val row = CatalogRow(
        addonId = "a", addonName = "A", addonBaseUrl = "u", catalogId = "c", catalogName = "C", type = ContentType.MOVIE,
        items = listOf(title("seen"), title("new"), title("begun"))
    )

    @Test
    fun `only what is watched is left out`() {
        val status = mapOf(homeItemStatusKey("seen", "movie") to true, homeItemStatusKey("begun", "movie") to false)
        assertEquals(listOf("new", "begun"), row.withoutWatched(status).items.map { it.id })
        assertSame("nothing to leave out: the same row, so Home isn't drawn again", row, row.withoutWatched(emptyMap()))
    }
}
