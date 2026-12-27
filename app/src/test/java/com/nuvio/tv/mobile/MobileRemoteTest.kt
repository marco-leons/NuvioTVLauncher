package com.nuvio.tv.mobile

import android.app.Application
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.nuvio.tv.core.phonelink.LinkedTv
import com.nuvio.tv.core.phonelink.PairedPhone
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkHost
import com.nuvio.tv.core.phonelink.PhonePairingPrompt
import com.nuvio.tv.core.phonelink.TvLink
import com.nuvio.tv.core.phonelink.TvLinkState
import com.nuvio.tv.core.phonelink.TvPairing
import com.nuvio.tv.core.phonesound.ListenState
import com.nuvio.tv.core.phonesound.PhoneSoundPlayer
import com.nuvio.tv.core.tvremote.EverywhereState
import com.nuvio.tv.core.tvremote.RemoteState
import com.nuvio.tv.core.tvremote.RemoteTextBox
import com.nuvio.tv.core.tvremote.TvRemote
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.screens.settings.PhoneLinkEntryPoint
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

private val LIVING = LinkedTv("tv1", "Living Room", "192.168.1.20", 47820, paired = true, nearby = true)
private val BEDROOM = LinkedTv("tv2", "Bedroom Chromecast", "192.168.1.21", 47820, paired = false, nearby = true)

/** A TV that isn't there. */
class RemoteTestApp : Application(), GeneratedComponentManager<Any> {
    val connection = MutableStateFlow<TvLinkState>(TvLinkState.Connected(LIVING, 1, "Ann", setOf("remote")))
    val shown = MutableStateFlow(RemoteState(everywhere = EverywhereState.NOT_PAIRED))
    val chosen = MutableStateFlow<String?>("tv1")
    val code = MutableStateFlow<PhonePairingPrompt?>(null)
    val pairing = mockk<TvPairing>(relaxed = true) { every { closed } returns Job() }
    val link = mockk<TvLink>(relaxed = true) {
        every { state } returns connection
        every { selectedId } returns chosen
        every { tvs } returns MutableStateFlow(listOf(LIVING, BEDROOM))
        coEvery { startPairing(any()) } returns pairing
    }
    val remote = mockk<TvRemote>(relaxed = true) { every { state } returns shown }
    val host = mockk<PhoneLinkHost>(relaxed = true) {
        every { prompt } returns code
        every { enabled } returns MutableStateFlow(true)
        every { phones } returns MutableStateFlow(listOf(PairedPhone("p", "Pixel 9", true)))
    }
    val sound = mockk<PhoneSoundPlayer>(relaxed = true) {
        every { state } returns MutableStateFlow(ListenState.OFF)
        every { laterMs } returns MutableStateFlow(0)
        coEvery { offered() } returns false
    }
    private val component = mockk<GeneratedComponent>(moreInterfaces = arrayOf(TvRemoteEntryPoint::class, PhoneLinkEntryPoint::class)) {
        every { (this@mockk as TvRemoteEntryPoint).tvLink() } returns link
        every { (this@mockk as TvRemoteEntryPoint).tvRemote() } returns remote
        every { (this@mockk as TvRemoteEntryPoint).phoneSound() } returns sound
        every { (this@mockk as PhoneLinkEntryPoint).phoneLinkHost() } returns host
    }

    override fun generatedComponent(): Any = component
}

/** The remote on a phone, and the code a TV shows for one. MENU_SHOTS saves pictures of them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xhdpi", application = RemoteTestApp::class)
class MobileRemoteTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val touch = TabletPill(byFinger = true)
    private val app get() = RuntimeEnvironment.getApplication() as RemoteTestApp

    @After fun close() { MobileRemote.open = false }

    private fun settle() { repeat(10) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() } }

    private fun show() {
        touch.touch()
        MobileRemote.open = true
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize()) { PhoneRemoteHost() } } }
        settle()
    }

    @Test fun `buttons are held for as long as the finger is`() {
        show()
        compose.picture("remote buttons")
        for (name in listOf("Up", "Down", "Left", "Right", "OK", "Volume Up", "Mute", "Play or Pause", "Power", "Keyboard")) compose.onNodeWithContentDescription(name).assertIsDisplayed()
        compose.onNodeWithContentDescription("Left").performTouchInput { down(center) }
        verify { app.remote.down(KeyEvent.KEYCODE_DPAD_LEFT) }
        verify(exactly = 0) { app.remote.up(any()) }
        compose.onNodeWithContentDescription("Left").performTouchInput { up() }
        verify { app.remote.up(KeyEvent.KEYCODE_DPAD_LEFT) }
        compose.onNodeWithText("Search").performTouchInput { down(center); up() }
        settle()
        coVerify { app.remote.perform("OPEN_SEARCH") }
    }

    @Test fun `the touchpad moves by swipes, taps OK and holds OK`() {
        show()
        compose.onNodeWithContentDescription("Touchpad").performTouchInput { down(center); up() }
        settle()
        compose.picture("remote touchpad")
        val pad = compose.onNodeWithText("Swipe to move", substring = true)
        pad.performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, 20f)) }; up() } // 100 dp
        verify(exactly = 2) { app.remote.tap(KeyEvent.KEYCODE_DPAD_DOWN) }
        pad.performTouchInput { down(center); up() }
        verify(exactly = 1) { app.remote.tap(KeyEvent.KEYCODE_DPAD_CENTER) }
        pad.performTouchInput { down(center); advanceEventTime(1_000) }
        settle()
        pad.performTouchInput { up() }
        verifyOrder { app.remote.down(KeyEvent.KEYCODE_DPAD_CENTER); app.remote.up(KeyEvent.KEYCODE_DPAD_CENTER) }
    }

    @Test fun `a text box on the TV opens one here`() {
        show()
        val box = RemoteTextBox("nuvio1", "exp", secret = false, numbers = false, EditorInfo.IME_ACTION_SEARCH, "", inNuvio = true, 1)
        app.shown.value = app.shown.value.copy(box = box)
        settle()
        compose.picture("remote typing")
        val field = compose.onNode(hasSetTextAction())
        field.performTextReplacement("expanse")
        verify { app.remote.type(box, "expanse") }
        field.performImeAction()
        verify { app.remote.done(box) }
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    fun `held sideways everything still fits`() {
        app.shown.value = RemoteState(nuvioInFront = false, everywhere = EverywhereState.NOT_PAIRED)
        show()
        compose.picture("remote sideways")
        for (name in listOf("Up", "Down", "OK", "Volume Up", "Fast Forward")) compose.onNodeWithContentDescription(name).assertIsDisplayed()
        compose.onNodeWithText("Another app is open", substring = true).assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun `a small phone shows it all`() {
        app.connection.value = TvLinkState.Reconnecting(LIVING)
        show()
        compose.picture("remote small")
        for (name in listOf("Up", "Down", "OK", "Volume Up", "Fast Forward")) compose.onNodeWithContentDescription(name).assertIsDisplayed()
        compose.onNodeWithText("Can't reach the TV", substring = true).assertIsDisplayed()
    }

    @Test fun `a new TV asks for its code, also after a wrong one`() {
        app.chosen.value = null
        app.connection.value = TvLinkState.Off
        coEvery { app.link.finishPairing(any(), "111111") } throws PhoneLinkException(PhoneLinkException.WRONG_CODE)
        show()
        settle()
        compose.picture("remote tvs")
        compose.onNodeWithText("Bedroom Chromecast").performTouchInput { down(center); up() }
        repeat(3) { settle() }
        compose.onNodeWithText("Enter the code on Bedroom Chromecast").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("111 111")
        settle()
        compose.picture("remote code")
        compose.onNodeWithText("The TV now shows a new one", substring = true).assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("222222")
        settle()
        coVerify { app.link.finishPairing(app.pairing, "222222") }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = RemoteTestApp::class)
class PhonePairingCodeTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication() as RemoteTestApp

    @Test fun `the TV shows the code over its page`() {
        asTelevision()
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize()) { PhoneRemoteHost() } } }
        app.code.value = PhonePairingPrompt("Pixel 9", "482913")
        repeat(10) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
        compose.picture("tv code")
        compose.onNodeWithText("Connect Pixel 9?").assertIsDisplayed()
        compose.onNodeWithText("482 913").assertIsDisplayed()
    }
}
