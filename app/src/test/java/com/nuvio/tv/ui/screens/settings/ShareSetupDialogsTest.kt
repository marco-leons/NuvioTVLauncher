package com.nuvio.tv.ui.screens.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nuvio.tv.core.setupshare.SharedApps
import com.nuvio.tv.core.setupshare.SharedRow
import com.nuvio.tv.core.setupshare.SharedRowKind
import com.nuvio.tv.core.setupshare.SharedSetup
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** With everything in it, a setup has more parts than fit on a TV: the remote must still reach all of them and the buttons. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareSetupDialogsTest {
    @get:Rule val compose = createComposeRule()

    private val setup = SharedSetup(
        settings = mapOf("theme_settings/selected_theme" to JsonPrimitive("OCEAN"), "launcher_menu_logo/shown" to JsonPrimitive(true)),
        rows = List(27) { SharedRow(SharedRowKind.KEY, "addon_movie_$it", "Row $it") },
        collections = JsonArray(List(8) { JsonObject(emptyMap()) }),
        apps = SharedApps()
    )

    private fun settle() = repeat(12) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }

    private fun show(content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { content() } }
        settle()
    }

    private val top get() = compose.onAllNodes(isRoot()).fetchSemanticsNodes().last().root as ViewRootForTest

    private fun down() {
        compose.runOnUiThread {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) top.view.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_DOWN))
        }
        settle()
    }

    private fun picture(name: String) {
        val folder = System.getenv("TABLET_SHOTS") ?: return
        compose.runOnUiThread {
            val bitmap = Bitmap.createBitmap(top.view.width, top.view.height, Bitmap.Config.ARGB_8888)
            top.view.draw(Canvas(bitmap))
            File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    private fun lit(text: String) = compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() &&
        compose.onAllNodes(isFocused().and(hasText(text, substring = true).or(hasAnyDescendant(hasText(text, substring = true))))).fetchSemanticsNodes().isNotEmpty()

    private fun walk(name: String, vararg rows: String, button: String) {
        rows.forEachIndexed { i, row ->
            if (i > 0) down()
            assertTrue("\"$row\" isn't highlighted after $i times down", lit(row))
            compose.onNodeWithText(button).assertIsDisplayed()
            picture("$name-$i")
        }
        down()
        assertTrue("The buttons can't be reached", lit(button) || lit("Cancel"))
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `every part of my setup can be reached`() {
        show { ChooseSharedDialog(setup, { _, _ -> }, {}) }
        walk("share", "Theme", "Look", "Home Rows", "Collections", "App Order and Folders", "Rows to Share", button = "Make Code")
    }

    @Test fun `every part of a friend's setup can be reached`() {
        val addons = List(12) { "Some Long Add-on Name $it" }
        show { ChooseLoadedDialog(ReceivedSetup(setup, addons, rowsBlocked = false), {}, {}) }
        walk("load", "Theme", "Look", "Home Rows", "Collections", "App Order and Folders", button = "Use This Setup")
    }
}
