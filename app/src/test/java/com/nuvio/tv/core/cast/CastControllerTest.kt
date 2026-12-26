package com.nuvio.tv.core.cast

import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.R
import com.nuvio.tv.core.party.PartyMedia
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CastControllerTest {
    @get:Rule val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private class Screen(name: String, host: String, kind: CastDevice.Kind = CastDevice.Kind.GOOGLE_CAST) : CastRoute {
        val device = CastDevice(name, name, kind, host)
        override val devices = MutableStateFlow(listOf(device))
        override val connected = MutableStateFlow<CastDevice?>(null)
        override val playback = MutableStateFlow(CastPlayback())
        val done = mutableListOf<String>()
        var refuse: CastFailure? = null
        override fun search(on: Boolean) = Unit
        override fun connect(device: CastDevice) { done += "connect" }
        override suspend fun load(request: CastRequest, positionMs: Long) { refuse?.let { throw it }; done += "load ${request.title} $positionMs" }
        override fun play() { done += "play" }
        override fun pause() { done += "pause" }
        override fun seek(positionMs: Long) { done += "seek $positionMs" }
        override fun setVolume(volume: Float) = Unit
        override fun disconnect() { done += "disconnect"; connected.value = null }
        fun at(phase: CastPlayback.Phase, position: Long, duration: Long = 100_000) { playback.value = CastPlayback(phase, position, duration) }
    }

    private val screen = Screen("Bedroom", "10.0.0.5")
    private val places = mutableListOf<Long>()
    private val state get() = CastController.state.value

    private fun video(title: String, position: Long = 5_000, next: (suspend () -> CastRequest?)? = null) = CastRequest(
        PlayTarget.Video(PartyMedia("movie", title, "movie"), positionMs = position), title, positionMs = position,
        media = { error("not asked here") }, onProgress = { at, _ -> places += at }, next = next, reopen = "player/$title"
    )

    @Before fun ready() { CastController.forgetForTest(); CastController.add(screen) }
    @After fun done() { CastController.forgetForTest() }

    private fun start(request: CastRequest) {
        CastController.cast(request, screen.device)
        assertTrue(state.connecting)
        screen.connected.value = screen.device
    }

    @Test fun `it connects first, then plays from the same spot`() {
        start(video("Film"))
        assertEquals(listOf("connect", "load Film 5000"), screen.done)
        assertTrue(state.casting)
        CastController.cast(video("Other", 0), screen.device)
        assertEquals("load Other 0", screen.done.last())
    }

    @Test fun `the place is kept now and then, on pause and at the end`() {
        start(video("Film"))
        screen.at(CastPlayback.Phase.PLAYING, 6_000)
        screen.at(CastPlayback.Phase.PLAYING, 10_000)
        screen.at(CastPlayback.Phase.PLAYING, 30_000)
        screen.at(CastPlayback.Phase.PAUSED, 31_000)
        screen.at(CastPlayback.Phase.ENDED, 99_000)
        assertEquals(listOf(30_000L, 31_000L, 100_000L), places)
        assertEquals("disconnect", screen.done.last())
        assertNull(state.request)
    }

    @Test fun `what comes next plays when one ends`() {
        start(video("One", next = { video("Two", 0) }))
        screen.at(CastPlayback.Phase.PLAYING, 6_000)
        screen.at(CastPlayback.Phase.ENDED, 99_000)
        assertEquals("load Two 0", screen.done.last())
        assertEquals("Two", state.request?.title)
    }

    @Test fun `taking it back gives the phone its page at the screen's spot`() {
        start(video("Film"))
        screen.at(CastPlayback.Phase.PLAYING, 42_000)
        CastController.takeBack()
        val back = CastController.takenBack.value!!
        assertEquals("player/Film", back.reopen)
        assertEquals(42_000L, (back.target as PlayTarget.Video).positionMs)
        assertNull(state.device)
    }

    @Test fun `a refused stream says why and can be taken back`() {
        screen.refuse = CastFailure(R.string.cast_error_phone_only)
        start(video("Film"))
        assertEquals(R.string.cast_error_phone_only, state.error)
        assertEquals(CastPlayback.Phase.FAILED, state.playback.phase)
        CastController.takeBack()
        assertEquals(5_000L, (CastController.takenBack.value!!.target as PlayTarget.Video).positionMs)
    }

    @Test fun `a screen that can't be reached lets go`() {
        CastController.cast(video("Film"), screen.device)
        screen.at(CastPlayback.Phase.FAILED, 0)
        assertNull(state.device)
        assertEquals(R.string.cast_error_connection, state.error)
    }

    @Test fun `a TV with Nuvio is listed once`() {
        CastController.add(Screen("Living Room", "10.0.0.5", CastDevice.Kind.NUVIO_TV))
        assertEquals(listOf("Living Room"), state.devices.map { it.name })
    }

    @Test fun `the messages to a TV carry everything`() {
        val request = video("Film")
        assertEquals(request.target, PlayMessages.target(PlayMessages.start(request.target)))
        assertEquals("Film", PlayMessages.request(PlayMessages.now(request))?.title)
        val playing = CastPlayback(CastPlayback.Phase.PLAYING, 1, 2, 0.5f)
        assertEquals(playing, PlayMessages.playback(PlayMessages.state(playing)))
        assertNull(PlayMessages.target(PlayMessages.state(playing)))
    }
}
