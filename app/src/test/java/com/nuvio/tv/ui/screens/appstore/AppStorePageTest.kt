package com.nuvio.tv.ui.screens.appstore

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.nuvio.tv.core.appstore.InstalledPackage
import com.nuvio.tv.core.appstore.StoreApp
import com.nuvio.tv.core.appstore.StoreFile
import com.nuvio.tv.core.appstore.StoreProblem
import com.nuvio.tv.core.appstore.StoreSource
import com.nuvio.tv.core.appstore.StoreUpdate
import com.nuvio.tv.core.appstore.StoreWork
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The App Store's page and its pop-ups, on a TV and a phone: nothing cut off, and the buttons do what they say. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppStorePageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun file(name: String) = StoreFile(StoreSource.GITHUB, name, null, "https://f", "aa", 31_000_000, setOf("a"))
    private fun here(play: Boolean) = InstalledPackage("p", "1.9.2", 9, setOf("a"), play)
    private val apps = List(40) {
        StoreApp(listOf("app.$it"), if (it % 5 == 1) "An App With a Very Long Name That Never Fits $it" else "App $it", "What it does, in one line that is not that short at all", tv = it % 7 != 3, play = it % 3 != 0, repo = "a/b$it".takeIf { _ -> it % 3 == 0 }, color = 0xE50914 * (it % 3))
    }
    private var state by mutableStateOf(AppStoreState())
    private val done = mutableListOf<String>()

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun show(first: AppStoreState, tv: Boolean = true) {
        if (tv) asTelevision()
        state = first
        val actions = AppStoreActions(
            onQuery = { done += "query $it" }, onFilter = { done += "filter $it" }, onRefresh = { done += "refresh" }, onShow = { done += "show ${it.id}" },
            onClose = { done += "close" }, onInstall = { done += "install ${it.versionName}" }, onLaunch = { done += "launch" }, onPlay = { done += "play" },
            onUpdate = { app, _ -> done += "update ${app.id}" }, onUpdateAll = { done += "update all" }, onOpenPlay = { done += "play ${it.id}" }, onSearchPlay = { done += "search play" }
        )
        compose.setContent { NuvioTheme { AppStoreContent(state, 156.dp, actions) } }
        settle()
    }

    private fun press(text: String) {
        compose.onNode(hasText(text) and androidx.compose.ui.test.hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private val full get() = AppStoreState(
        apps = apps, installed = mapOf("app.1" to here(true), "app.3" to here(false), "app.6" to here(false)),
        updates = listOf(StoreUpdate(apps[3], here(false), file("v2.0-stable")), StoreUpdate(apps[6], here(false), file("2.1"))), fromPlay = listOf(apps[1], apps[4]),
        work = mapOf("app.6" to StoreWork.Downloading(42)), unreachable = listOf("F-Droid")
    )

    @Test
    fun `the apps to pick from`() {
        show(full)
        compose.picture("store-apps")
        compose.onNode(isFocused() and hasText("Discover")).assertIsDisplayed()
        press("App 0")
        press("Phone Apps")
        assertEquals(listOf("show app.0", "filter PHONE"), done)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `the updates`() {
        show(full)
        press("Updates (2)")
        compose.picture("store-updates")
        press("Update All")
        press(apps[6].name)
        press(apps[1].name)
        assertEquals(listOf("update all", "update app.6", "play app.1"), done)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `nothing found opens the search in Google Play`() {
        show(AppStoreState(query = "something that no list has", apps = emptyList()))
        compose.picture("store-nothing")
        press("Search in Google Play")
        assertEquals(listOf("search play"), done)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `an app's pop-up, from looking to installed`() {
        val app = apps[3].copy(play = true)
        val about = StoreDetails(app, "A long description. ".repeat(40))
        show(full.copy(installed = emptyMap(), details = about))
        compose.onNodeWithText("Looking for the newest version…").assertIsDisplayed()
        state = state.copy(details = about.copy(file = file("v2.0"), looking = false))
        settle()
        compose.picture("store-app")
        compose.onNode(isFocused() and hasText("Install")).assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
        press("Install")
        state = state.copy(work = mapOf(app.id to StoreWork.Failed(StoreProblem.OTHER_MAKER)))
        settle()
        compose.onAllNodes(hasText("signed by someone else", substring = true))[1].assertIsDisplayed() // on the card behind it too
        state = state.copy(work = mapOf(app.id to StoreWork.Installing))
        settle()
        assertTrue(compose.onAllNodes(hasText("Install")).fetchSemanticsNodes().isEmpty())
        state = state.copy(work = emptyMap(), installed = mapOf(app.id to here(false)), details = about.copy(looking = false))
        settle()
        compose.onNode(isFocused() and hasText("Open")).assertIsDisplayed()
        press("Open")
        press("Open in Google Play")
        assertEquals(listOf("install v2.0", "launch", "play"), done)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `Android's permission is explained`() {
        asTelevision()
        compose.setContent { NuvioTheme { AllowDialog({ done += "open" }, {}) } }
        settle()
        compose.assertNothingCutOff { settle() }
        press("Open Settings")
        assertEquals(listOf("open"), done)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun `by finger on a small phone`() {
        show(full, tv = false)
        compose.picture("store-phone")
        compose.assertTapsFit()
        press("Updates (2)")
        compose.picture("store-phone-updates")
        compose.assertTapsFit()
        state = state.copy(details = StoreDetails(apps[2], "A long description. ".repeat(40), file("v2.0"), looking = false))
        settle()
        compose.picture("store-phone-app")
        compose.assertTapsFit()
    }
}
