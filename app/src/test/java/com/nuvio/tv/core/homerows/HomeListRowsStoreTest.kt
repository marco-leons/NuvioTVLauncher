package com.nuvio.tv.core.homerows

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeListRowsStoreTest {
    private class MemoryStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private val active = MutableStateFlow(1)
    private val kept = HashMap<Int, MemoryStore>()
    private val store = HomeListRowsStore(
        mockk<ProfileDataStoreFactory> { every { get(any(), any()) } answers { kept.getOrPut(firstArg()) { MemoryStore() } } },
        mockk<ProfileManager> { every { activeProfileId } returns active }
    )
    private val trakt = HomeListRow(name = "Best Of", kind = HomeListKind.TRAKT, listId = 42)

    @Test
    fun `a list is kept once, in its own profile`() = runTest {
        val first = store.add(trakt)!!
        assertEquals(first.id, store.add(trakt.copy(name = "Again"))!!.id)
        assertEquals(1, store.rows.first().size)
        active.value = 2
        assertTrue(store.rows.first().isEmpty())
    }

    @Test
    fun `the newest row comes first, and there is an end to them`() = runTest {
        repeat(HOME_LIST_ROWS_MAX) { store.add(trakt.copy(listId = it + 1L), now = it.toLong()) }
        assertEquals(HOME_LIST_ROWS_MAX.toLong(), store.rows.first().first().listId)
        assertNull(store.add(trakt.copy(listId = 999)))
    }

    @Test
    fun `a row can be shared and added elsewhere`() = runTest {
        val row = store.add(trakt)!!
        val text = store.exportRow(row.id)!!
        assertFalse(row.id in text)
        active.value = 2
        val key = store.importRow(text)!!
        val added = store.rows.first().single()
        assertEquals(homeListRowKey(added.id), key)
        assertEquals("Best Of" to 42L, added.name to added.listId)
        assertTrue(BuiltInCatalogs.isBuiltInKey(key))
        assertNull(store.importRow("{}"))
    }

    @Test
    fun `renaming and removing`() = runTest {
        val row = store.add(trakt)!!
        store.rename(row.id, "  Mine ")
        assertEquals("Mine", store.row(row.id)!!.name)
        store.rename(row.id, " ")
        assertEquals("Mine", store.row(row.id)!!.name)
        store.remove(row.id)
        assertTrue(store.rows.first().isEmpty())
    }

    @Test
    fun `rows go together and apart again`() = runTest {
        val one = store.add(trakt, now = 1)!!
        val two = store.add(trakt.copy(name = "Other", listId = 7), now = 2)!!
        store.shuffle(one.id, HomeRowShuffle.WEEKLY)
        assertEquals(HomeRowShuffle.WEEKLY, store.row(one.id)!!.shuffle)
        assertTrue(store.combine(one.id, two.id))
        val row = store.rows.first().single()
        assertEquals(one.id to listOf(42L, 7L), row.id to row.parts.map { it.listId })
        assertFalse(store.combine(one.id, "gone"))
        val others = store.takeApart(one.id)!!
        assertEquals(listOf(42L, 7L), listOf(one.id, others.single()).map { store.row(it)!!.listId })
        assertEquals("Other", store.row(others.single())!!.name)
        assertNull(store.takeApart(one.id))
    }
}
