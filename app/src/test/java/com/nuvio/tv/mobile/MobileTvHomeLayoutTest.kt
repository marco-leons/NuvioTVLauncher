package com.nuvio.tv.mobile

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nuvio.tv.core.homerows.TvHomeApp
import com.nuvio.tv.core.homerows.TvHomeRow
import com.nuvio.tv.core.homerows.TvHomeState
import com.nuvio.tv.core.homerows.toBody
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Arranging the TV's Home on a phone: long names, and every button within a finger's reach. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MobileTvHomeLayoutTest {
    @get:Rule val compose = createComposeRule()

    private val home = TvHomeState(
        rows = List(12) { TvHomeRow("$it", "A Row With Quite A Long Name On The Television $it", "Some Add-on", on = it % 3 != 0, canMove = it > 0) },
        apps = List(12) { TvHomeApp("app$it", "An App With A Long Name $it") }
    )

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    @Test
    fun `rows and apps`() {
        val editor = TvHomeEditor(CoroutineScope(Dispatchers.Unconfined)) { _, _ -> home.toBody() }.also { it.load() }
        compose.setContent { NuvioTheme { TvHomeLayout(editor) } }
        settle()
        compose.assertTapsFit()
        compose.onNodeWithText("Apps").performClick()
        settle()
        compose.onNodeWithText("An App With A Long Name 0").assertExists()
        compose.assertTapsFit()
    }
}
