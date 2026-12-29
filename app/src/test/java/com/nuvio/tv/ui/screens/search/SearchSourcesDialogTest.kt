package com.nuvio.tv.ui.screens.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogExtra
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.mui.SearchPlacesMenu
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Addons in Search: what its rows say, and that every row is in full view when highlighted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchSourcesDialogTest {
    @get:Rule val compose = createComposeRule()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
    private val sources = searchSources((1..9).map { n ->
        Addon(
            id = "addon$n", name = "Addon $n", version = "1", description = null, logo = null, baseUrl = "https://addon$n.example",
            catalogs = (1..n).map {
                CatalogDescriptor(ContentType.MOVIE, id = "c$it", name = "Catalog $it", extra = listOf(CatalogExtra(name = "search")))
            },
            types = listOf(ContentType.MOVIE), resources = emptyList()
        )
    })

    private fun show(content: @Composable () -> Unit) {
        asTelevision()
        compose.setContent { NuvioTheme { CompositionLocalProvider(LocalInputModeManager provides remote, content = content) } }
        settle()
    }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    @Test
    fun `an addon says whether it is searched, or how much of it`() {
        val third = sources[2]
        val hidden = sources[1].toggled(third.toggled(emptySet(), third.catalogs[0]))
        show { SearchSourcesMenu(SearchSourcesState(sources, hidden), {}) {} }
        compose.onNode(hasText("Addon 1") and hasText("On")).assertExists()
        compose.onNode(hasText("Addon 2") and hasText("Off")).assertExists()
        compose.onNode(hasText("Addon 3") and hasText("2 of 3")).assertExists()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `what search looks through, with no addons to pick when movies and series are off`() {
        val settings = LiveTvSettings(showInSidebar = true, onDemandEnabled = true, searchPlacesOff = "catalog,nutube")
        show { SearchPlacesMenu(settings, {}) {} }
        compose.onNode(hasText("Live TV") and hasText("On")).assertExists()
        compose.onNode(hasText("nuTube") and hasText("Off")).assertExists()
        compose.onNodeWithText("Addons in Search").assertIsNotEnabled()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `an addon's catalogs`() {
        val source = sources.last()
        show { SearchSourceMenu(source, source.toggled(emptySet(), source.catalogs[0]), {}, {}, {}) }
        compose.onNode(hasText("Catalog 1 · Movie") and hasText("Off")).assertExists()
        compose.onNode(hasText("Catalog 2 · Movie") and hasText("On")).assertExists()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `a hidden addon has no catalogs to pick from`() {
        show { SearchSourceMenu(sources[1], sources[1].toggled(emptySet()), {}, {}, {}) }
        compose.onNodeWithText("Catalog 1 · Movie").assertIsNotEnabled()
    }
}
