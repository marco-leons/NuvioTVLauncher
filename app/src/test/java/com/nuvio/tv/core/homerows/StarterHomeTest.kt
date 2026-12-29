package com.nuvio.tv.core.homerows

import com.nuvio.tv.core.discover.DiscoverSlices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterHomeTest {
    private val all = StarterHome.entries.flatMap { it.rows } + starterRows(StarterLike.entries.toSet(), STARTER_GENRES.toSet(), listOf(8 to "Netflix"), "NL")

    @Test
    fun `every row can be shown`() = all.forEach { row ->
        when (row) {
            is StarterRow.Slice -> assertNotNull(row.id, DiscoverSlices.byId(row.id))
            is StarterRow.Filter -> assertTrue("$row", HomeListRow(name = "x", kind = HomeListKind.FILTER, filter = row.filter).usable())
            is StarterRow.Live -> assertTrue("$row", row.row().run { isKnown && source == row.source })
            is StarterRow.Fixed -> Unit
        }
    }

    @Test
    fun `no Home has a row twice`() {
        StarterHome.entries.forEach { assertEquals(it.name, it.rows.distinct(), it.rows) }
        val mine = starterRows(StarterLike.entries.toSet(), STARTER_GENRES.toSet(), listOf(8 to "Netflix"), "NL")
        assertEquals(mine.distinct(), mine)
    }

    @Test
    fun `apps and Continue Watching come first, then what someone watches`() {
        val rows = starterRows(setOf(StarterLike.KIDS, StarterLike.APPS), setOf("genre_35"), listOf(8 to "Netflix"), "NL")
        assertEquals(StarterLike.APPS.rows.first(), rows.first())
        assertEquals("continue_watching", (rows[1] as StarterRow.Fixed).key)
        assertEquals("Netflix", (rows[2] as StarterRow.Filter).arg)
        assertEquals(StarterRow.Slice("genre_35"), rows[3])
        assertEquals(6, rows.size)
        assertEquals("nothing ticked", 1, starterRows(emptySet(), emptySet(), emptyList(), null).size)
    }
}
