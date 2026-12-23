package com.nuvio.tv.core.media

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Binder
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import com.nuvio.tv.launcher.LauncherNowPlayingSettings
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Home's card, its pin and the resume setting, with another app's audio before a video. */
@Suppress("UNCHECKED_CAST")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NowPlayingAfterVideoTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private val sessions = shadowOf(app.getSystemService(MediaSessionManager::class.java))
    private val spotify = Session("spotify", "Song")
    private val youtube = Session("youtube", "Video")

    /** The other end of a media session: counts what it's told to do. */
    class Remote {
        private val binder = Binder()
        var plays = 0
        @Suppress("unused") fun asBinder(): IBinder = binder
        @Suppress("unused", "UNUSED_PARAMETER") fun play(caller: String) { plays++ }
    }

    private inner class Session(name: String, title: String) {
        val remote = Remote()
        val controller: MediaController
        var state = PlaybackState.STATE_PLAYING
            set(value) {
                field = value
                shadowOf(controller).setPlaybackState(PlaybackState.Builder().setState(value, 0L, 1f).build())
            }

        init {
            val binder = Class.forName("android.media.session.ISessionController")
            val token = ReflectionHelpers.callConstructor(
                MediaSession.Token::class.java,
                ClassParameter.from(Int::class.javaPrimitiveType, 0),
                ClassParameter(binder as Class<Any>, ReflectionHelpers.createDelegatingProxy(binder, remote))
            )
            controller = MediaController(app, token)
            shadowOf(controller).setPackageName(name)
            shadowOf(controller).setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).build())
            state = PlaybackState.STATE_PLAYING
        }
    }

    @Before
    fun start() {
        NowPlayingPin.clock = SystemClock::elapsedRealtime
        NowPlaying.start(app, ComponentName(app, "listener"))
        idle()
        NowPlaying.onAppVisible(true)
        page(watching = false)
    }

    @After
    fun stop() {
        LauncherNowPlayingSettings.setResumeAfterVideo(app, true)
        LauncherNowPlayingSettings.setPinHours(app, 4)
        NowPlayingPin.set(app, null)
        NowPlayingPin.clock = System::currentTimeMillis
        NowPlaying.stop()
        idle(Duration.ofHours(2))
    }

    private fun idle(time: Duration = Duration.ZERO) = shadowOf(Looper.getMainLooper()).idleFor(time)

    private fun active(vararg list: Session) {
        sessions.clearControllers()
        list.forEach { sessions.addController(it.controller) }
        idle()
    }

    private fun page(watching: Boolean) {
        NowPlaying.onPage(watching, choosing = false)
        NowPlaying.onOwnPlayer(watching)
        idle()
    }

    private fun playPinned() {
        active(spotify)
        NowPlaying.togglePin(NowPlaying.card.value!!)
        idle()
    }

    private fun filmInNuvio() {
        page(watching = true)
        spotify.state = PlaybackState.STATE_PAUSED
        active(spotify)
        assertNull(NowPlaying.card.value)
        idle(Duration.ofHours(2))
        page(watching = false)
    }

    @Test
    fun `off - the song is back on Home, paused, and stays there`() {
        LauncherNowPlayingSettings.setResumeAfterVideo(app, false)
        playPinned()
        filmInNuvio()
        idle(Duration.ofMinutes(90))
        assertEquals("Song" to false, NowPlaying.card.value?.let { it.title to it.isPlaying })
        assertEquals(0, spotify.remote.plays)
        NowPlaying.playPause()
        assertEquals(1, spotify.remote.plays)
    }

    @Test
    fun `on - the song plays again after a film in Nuvio`() {
        playPinned()
        filmInNuvio()
        assertEquals(0, spotify.remote.plays)
        idle(Duration.ofSeconds(2))
        assertEquals(1, spotify.remote.plays)
    }

    @Test
    fun `on - after a video in another app, whose paused video does not take the card`() {
        playPinned()
        NowPlaying.onAppVisible(false)
        spotify.state = PlaybackState.STATE_PAUSED
        active(youtube, spotify)
        idle(Duration.ofHours(1))
        NowPlaying.onAppVisible(true)
        youtube.state = PlaybackState.STATE_PAUSED
        active(youtube, spotify)
        assertEquals("Song", NowPlaying.card.value?.title)
        idle(Duration.ofSeconds(2))
        assertEquals(1, spotify.remote.plays)
        assertEquals(0, youtube.remote.plays)
    }

    @Test
    fun `on - standby during the film leaves the song paused on Home`() {
        playPinned()
        page(watching = true)
        spotify.state = PlaybackState.STATE_PAUSED
        active(spotify)
        NowPlaying.onScreenOff()
        page(watching = false)
        idle(Duration.ofSeconds(10))
        assertEquals(0, spotify.remote.plays)
        assertEquals("Song", NowPlaying.card.value?.title)
    }

    @Test
    fun `on - the sleep timer during the film leaves the song paused on Home`() {
        playPinned()
        page(watching = true)
        spotify.state = PlaybackState.STATE_PAUSED
        active(spotify)
        SleepTimer.set(app, 15)
        SleepTimer.onAlarm(app)
        page(watching = false)
        idle(Duration.ofSeconds(10))
        assertEquals(0, spotify.remote.plays)
        assertEquals("Song", NowPlaying.card.value?.title)
    }

    @Test
    fun `not pinned - it neither plays nor comes back`() {
        active(spotify)
        filmInNuvio()
        idle(Duration.ofSeconds(10))
        assertEquals(0, spotify.remote.plays)
        assertNull(NowPlaying.card.value)
    }

    @Test
    fun `a pin that ran out during the film`() {
        LauncherNowPlayingSettings.setPinHours(app, 1)
        playPinned()
        filmInNuvio()
        idle(Duration.ofSeconds(10))
        assertEquals(0, spotify.remote.plays)
        assertNull(NowPlayingPin.key.value)
    }

    @Test
    fun `closing the card takes the pin off`() {
        playPinned()
        assertEquals(NowPlaying.card.value?.key, NowPlayingPin.key.value)
        NowPlaying.stopPlaying(app)
        assertNull(NowPlayingPin.key.value)
    }

    @Test
    fun `an app closed during the film keeps its song on Home`() {
        playPinned()
        page(watching = true)
        active(Session("idle", "").also { it.state = PlaybackState.STATE_NONE })
        page(watching = false)
        assertEquals("Song" to false, NowPlaying.card.value?.let { it.title to it.isPlaying })
    }
}
