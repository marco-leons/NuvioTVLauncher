package com.nuvio.tv.ui.screens.web

import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.webkit.PermissionRequest
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.nuvio.tv.core.web.WebChoices
import com.nuvio.tv.core.web.WebSite
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowWebView
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Takes its size and the focus as the real web view does: Robolectric's leaves those to a browser it doesn't have. */
@Implements(WebView::class)
class FocusableWebView : ShadowWebView() {
    @RealObject private lateinit var view: WebView

    private fun <R> plain(name: String, vararg with: Pair<Class<*>, Any?>): R =
        Shadow.directlyOn(view, View::class.java, name, *with.map { ClassParameter(it.first, it.second) }.toTypedArray())

    @Implementation
    protected fun requestFocus(direction: Int, from: Rect?): Boolean = plain("requestFocus", INT to direction, Rect::class.java to from)

    @Implementation
    protected fun findFocus(): View? = plain("findFocus")

    @Implementation
    protected fun onMeasure(width: Int, height: Int) { plain<Any?>("onMeasure", INT to width, INT to height) }

    @Implementation
    protected fun setFrame(left: Int, top: Int, right: Int, bottom: Int): Boolean = plain("setFrame", INT to left, INT to top, INT to right, INT to bottom)

    private companion object { val INT: Class<*> = Int::class.javaPrimitiveType!! }
}

/** The Web page and an open website, as far as they go without a real web view. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class, shadows = [FocusableWebView::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WebPageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val done = mutableListOf<String>()
    private val own = WebSite("The website with the longest name anyone could give it", "https://example.com/")

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun draw(tv: Boolean = true, content: @Composable () -> Unit) {
        if (tv) asTelevision()
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().pageBackground()) { content() } } }
        settle()
    }

    private fun press(text: String, hold: Boolean = false) {
        compose.mainClock.autoAdvance = true // Scrolling waits for the clock
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true))
        settle()
        compose.onAllNodes(hasText(text, substring = true) and hasClickAction()).onFirst().performSemanticsAction(if (hold) SemanticsActions.OnLongClick else SemanticsActions.OnClick)
        settle()
    }

    @Composable
    private fun Page(choices: WebChoices = WebChoices(own = listOf(own))) =
        WebContent(choices, { done += it.name }, { done += "hold ${it.name}" }, { done += "address" }, { done += "back" })

    @Test fun `every shortcut opens, and can be held`() {
        draw { Page() }
        compose.picture("web")
        compose.onNode(isFocused() and hasText("Go to a Website")).assertIsDisplayed()
        press("Go to a Website"); press("WhatsApp"); press("Jitsi Meet"); press("The website"); press("Reddit", hold = true)
        assertEquals(listOf("address", "WhatsApp", "Jitsi Meet", own.name, "hold Reddit"), done)
        compose.picture("web-end")
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `removed shortcuts can be put back`() {
        draw { Page(WebChoices(hidden = setOf("https://x.com/"))) }
        press("Put Back")
        assertEquals(listOf("back"), done)
    }

    @Test
    @Config(qualifiers = "w411dp-h924dp-port-xhdpi")
    fun `on a phone`() {
        draw(tv = false) { Page() }
        compose.picture("web-phone")
        compose.assertTapsFit()
    }

    @Test fun `the menu of a website`() {
        draw { Column(Modifier.width(480.dp).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { SiteMenuRows(true, false, {}, {}, {}, {}, {}) } }
        compose.picture("web-menu")
        compose.onNode(isFocused() and hasText("Close This Website")).assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `a website opens under the pointer and closes`() {
        draw { WebSiteScreen("https://example.com/") { done += "closed" } }
        compose.picture("web-site")
        compose.onNode(hasText("Hold OK", substring = true)).assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        assertEquals(listOf("closed"), done)
    }

    @Test fun `the remote reaches the website, and holding OK opens its menu`() {
        draw { WebSiteScreen("https://example.com/") { done += "closed" } }
        val focused = compose.activity.window.decorView.findFocus()
        assertTrue("$focused", focused is WebView)
        val down = SystemClock.uptimeMillis()
        fun ok(action: Int, after: Long, repeat: Int) = compose.runOnUiThread {
            compose.activity.dispatchKeyEvent(KeyEvent(down, down + after, action, KeyEvent.KEYCODE_DPAD_CENTER, repeat))
        }
        ok(KeyEvent.ACTION_DOWN, 0, 0)
        ok(KeyEvent.ACTION_DOWN, 500, 1)
        settle()
        compose.picture("web-site-menu")
        compose.onNode(hasText("Close This Website")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(listOf("closed"), done)
    }

    private fun request(vararg wanted: String) = mockk<PermissionRequest>(relaxed = true) { every { resources } returns arrayOf(*wanted) }

    @Test fun `a website gets the camera only after a yes, and never another app`() {
        val page = WebPage(compose.activity, "https://meet.jit.si/", desktop = true)
        val view = page.view!!
        assertEquals("https://meet.jit.si/", shadowOf(view).lastLoadedUrl)
        assertFalse(view.settings.allowFileAccess)

        val chrome = shadowOf(view).webChromeClient
        val call = request(PermissionRequest.RESOURCE_VIDEO_CAPTURE, PermissionRequest.RESOURCE_AUDIO_CAPTURE)
        chrome.onPermissionRequest(call)
        verify(exactly = 0) { call.grant(any()) }
        assertFalse(page.calling)
        page.answer(listOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
        verify(exactly = 1) { call.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) }
        assertTrue(page.calling)
        val again = request(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
        chrome.onPermissionRequest(again)
        page.answer(emptyList())
        verify { again.deny() }
        assertNull(page.asking)
        val midi = request(PermissionRequest.RESOURCE_MIDI_SYSEX)
        chrome.onPermissionRequest(midi)
        verify { midi.deny() }

        fun leaves(link: String) = view.webViewClient.shouldOverrideUrlLoading(view, mockk<WebResourceRequest> { every { url } returns Uri.parse(link); every { isForMainFrame } returns true })
        listOf("intent://x#Intent;end", "market://details?id=a", "tg://resolve", "file:///sdcard").forEach { assertTrue(it, leaves(it)) }
        assertFalse(leaves("https://example.com/"))
        page.release()
        page.release()
    }
}
