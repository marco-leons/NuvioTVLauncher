package com.nuvio.tv.mobile

import com.nuvio.tv.core.homerows.TvHomeApp
import com.nuvio.tv.core.homerows.TvHomeRow
import com.nuvio.tv.core.homerows.TvHomeState
import com.nuvio.tv.core.homerows.toBody
import com.nuvio.tv.core.phonelink.PhoneLinkException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TvHomeEditorTest {
    private val home = TvHomeState(
        rows = listOf(TvHomeRow("pinned", "Pinned", canMove = false), TvHomeRow("a", "A"), TvHomeRow("b", "B"), TvHomeRow("c", "C")),
        apps = listOf(TvHomeApp("one", "One"), TvHomeApp("two", "Two"))
    )
    private val sent = mutableListOf<Pair<String, JsonObject>>()
    private var reachable = true

    private fun TestScope.editor() = TvHomeEditor(this) { type, body ->
        sent += type to body
        if (!reachable) throw PhoneLinkException(PhoneLinkException.UNREACHABLE)
        home.toBody()
    }.also { it.load(); advanceUntilIdle(); sent.clear() }

    private fun TvHomeEditor.keys() = home!!.rows.map { it.key }

    @Test
    fun `a dragged row goes to the TV once, where it was dropped`() = runTest {
        val editor = editor()
        editor.start("c")
        editor.moveBy("c", -1)
        editor.moveBy("c", -1)
        assertNull("not above a pinned row", editor.moveBy("c", -1))
        assertEquals(listOf("pinned", "c", "a", "b"), editor.keys())
        assertTrue(sent.isEmpty())
        editor.drop()
        advanceUntilIdle()
        val (type, body) = sent.single()
        assertEquals("home.set", type)
        assertEquals("\"c\"" to "1", body["row"].toString() to body["to"].toString())
        assertEquals("the TV's answer has the last word", home, editor.home)
    }

    @Test
    fun `a row put back sends nothing`() = runTest {
        val editor = editor()
        editor.start("a")
        editor.moveBy("a", 1)
        editor.cancel()
        editor.start("a")
        editor.drop()
        advanceUntilIdle()
        assertEquals(home, editor.home)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `apps move among themselves`() = runTest {
        val editor = editor()
        editor.start("one")
        assertEquals(1, editor.moveBy("one", 1))
        assertNull(editor.moveBy("one", 1))
        editor.drop()
        advanceUntilIdle()
        assertEquals("\"one\"", sent.single().second["app"].toString())
    }

    @Test
    fun `a TV that can't be reached is said`() = runTest {
        val editor = editor()
        reachable = false
        editor.turn("a")
        assertFalse(editor.home!!.rows[1].on)
        advanceUntilIdle()
        assertTrue(editor.failed)
        reachable = true
        editor.load()
        advanceUntilIdle()
        assertFalse(editor.failed)
        assertTrue(editor.home!!.rows[1].on)
    }
}
