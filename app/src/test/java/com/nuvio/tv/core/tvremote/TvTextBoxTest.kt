package com.nuvio.tv.core.tvremote

import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Two of Compose's own text boxes, as Nuvio's pages have them. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class TvTextBoxTest {
    @get:Rule val compose = createComposeRule()
    private var search by mutableStateOf("ab")
    private var password by mutableStateOf("")
    private var searched = 0
    private lateinit var page: View
    private val searchFocus = FocusRequester()
    private val passwordFocus = FocusRequester()
    private val box = TvTextBox { page.findFocus() }

    @Before fun show() {
        compose.setContent {
            page = LocalView.current
            Column {
                BasicTextField(
                    search, { search = it }, Modifier.focusRequester(searchFocus), singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { searched++ })
                )
                BasicTextField(password, { password = it }, Modifier.focusRequester(passwordFocus), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            }
        }
    }

    @Test fun `no box is open until one has the focus`() = compose.runOnIdle { assertNull(box.read()) }

    @Test fun `what is typed on the phone replaces the text`() {
        compose.runOnIdle { searchFocus.requestFocus() }
        val open = compose.runOnIdle { box.read()!! }
        assertEquals("ab", open.text)
        assertEquals(EditorInfo.IME_ACTION_SEARCH, open.action)
        for (text in listOf("abc", "The Expanse", "", "é 😀")) {
            compose.runOnIdle { assertTrue(box.write(open.box, text)) }
            compose.runOnIdle { assertEquals(text, search); assertEquals(text, box.read()!!.text) }
        }
        compose.runOnIdle { assertTrue(box.finish(open.box)) }
        compose.runOnIdle { assertEquals(1, searched) }
    }

    @Test fun `a password is written but never read back, and an old box takes nothing`() {
        compose.runOnIdle { searchFocus.requestFocus() }
        val old = compose.runOnIdle { box.read()!!.box }
        compose.runOnIdle { passwordFocus.requestFocus() }
        val open = compose.runOnIdle { box.read()!! }
        assertNotEquals(old, open.box)
        assertTrue(open.secret)
        assertNull(open.text)
        compose.runOnIdle { assertFalse(box.write(old, "x")); assertTrue(box.write(open.box, "hunter2")) }
        compose.runOnIdle { assertEquals("hunter2", password); assertEquals("ab", search); assertNull(box.read()!!.text) }
    }
}
