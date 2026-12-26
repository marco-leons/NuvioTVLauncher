package com.nuvio.tv.core.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class AppUseTest {
    private val day = 86_400_000L
    private val start = 1_790_000_000_000L
    private fun app(name: String, folder: List<String>? = null) = InstalledApp(name, name, true, folder = folder?.let { AppFolder(name, name, it) })
    private fun used(vararg days: Int) = days.sumOf { AppUse.worth(start + it * day) }

    @Test
    fun `the most used app goes first and the rest keep the user's order`() {
        val sorted = AppUse.sort(listOf(app("a"), app("b"), app("c"), app("d")), mapOf("c" to used(1, 2, 3), "d" to used(2)))
        assertEquals(listOf("c", "d", "a", "b"), sorted.map { it.packageName })
    }

    @Test
    fun `an app used lately passes one that was used more a while ago`() {
        val counted = mapOf("old" to used(1, 2, 3, 4, 5, 6), "new" to used(50, 51))
        assertEquals("new", AppUse.sort(listOf(app("old"), app("new")), counted).first().packageName)
        assertEquals(2.0, AppUse.worth(start + 14 * day) / AppUse.worth(start), 1e-6)
    }

    @Test
    fun `a folder counts as much as its apps together`() {
        val counted = mapOf("a" to used(1, 1), "b" to used(1), "c" to used(1), "d" to used(1))
        assertEquals("folder:1", AppUse.sort(listOf(app("a"), app("folder:1", listOf("b", "c", "d"))), counted).first().packageName)
    }
}
