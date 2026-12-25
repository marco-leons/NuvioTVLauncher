package com.nuvio.tv.ui.screens.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.nuvio.tv.core.apps.MenuApp
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A highlighted app in the gear panel gets a border and keeps its background, so a white logo stays in view. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GearAppHighlightTest {
    @get:Rule val compose = createComposeRule()

    private fun app(name: String, color: Int) =
        MenuApp(name, name, Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }, false)

    private lateinit var view: View

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        view = LocalView.current
        NuvioTheme { Column(Modifier.width(440.dp).padding(16.dp)) { content() } }
    }

    private fun highlighted(name: String): Bitmap {
        val node = compose.onNode(isFocusable() and (hasContentDescription(name) or hasAnyDescendant(hasContentDescription(name))))
        node.performSemanticsAction(SemanticsActions.RequestFocus)
        compose.mainClock.advanceTimeBy(1_000)
        val box = node.fetchSemanticsNode().boundsInRoot
        return compose.runOnIdle {
            val page = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            Bitmap.createBitmap(page, box.left.toInt(), box.top.toInt(), box.width.toInt(), box.height.toInt())
        }
    }

    private fun check(picture: Bitmap) {
        val middle = picture.height / 2
        assertEquals("the logo", Color.WHITE, picture.getPixel(picture.width / 2, middle))
        // Between the border and the logo.
        assertTrue("the background stays dark", Color.luminance(picture.getPixel(picture.width / 8, middle)) < 0.3f)
        assertTrue("the border is there", Color.luminance(picture.getPixel(2, middle)) > 0.6f)
    }

    @Test
    fun `a pinned app`() {
        show { GearPinsRow(listOf(app("White", Color.WHITE), app("Red", Color.RED)), null, {}, {}) }
        check(highlighted("White"))
    }

    @Test
    fun `a recent app`() {
        show { RecentAppsLine(listOf(app("White", Color.WHITE), app("Red", Color.RED)), Modifier, {}, {}) }
        check(highlighted("White"))
    }
}
