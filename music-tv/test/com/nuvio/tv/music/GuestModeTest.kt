package com.nuvio.tv.music

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.NuTubeQueue
import com.nuvio.tv.youtube.YouTubeProgress
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.toVideoItem
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast

/** Guest Mode: what a friend's phone may do over the page's own address, and the TV's screen for it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GuestModeTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private fun video(id: String, title: String = "Video $id"): YtItem =
        YouTubeMediaItem.fromIds(id, null).apply { this.title = title; author = "Channel" }.toVideoItem()!!

    @Before fun open() {
        mockkObject(DeviceIpAddress, GuestVideos, MusicSecurePreferencesStore.Companion)
        every { MusicSecurePreferencesStore.create(any(), any()) } answers { context.getSharedPreferences(secondArg(), 0) } // There is no key store here
        every { DeviceIpAddress.get(any()) } returns "127.0.0.1"
        every { GuestVideos.find(any(), any()) } returns listOf(video("aaaaaaaaaaa"), video("bbbbbbbbbbb"))
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) {} }
        repeat(100) { if (opening.isActive) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        MusicPartyManager.start(context)
    }

    @After fun close() {
        MusicRuntime.current?.close(context)
        NuTubeQueue.items.value.forEach { NuTubeQueue.removeGuests(it.videoId!!) }
        unmockkAll()
    }

    /** Asks the page's server as a phone would, while the TV's main thread goes on. */
    private fun ask(path: String, body: JSONObject? = null, base: String = MusicPartyManager.state.value.url!!): Pair<Int, String> {
        var answer: Pair<Int, String>? = null
        val phone = thread {
            val http = URL(base + path).openConnection(java.net.Proxy.NO_PROXY) as HttpURLConnection
            if (body != null) {
                http.requestMethod = "POST"
                http.doOutput = true
                http.setRequestProperty("Content-Type", "application/json")
                http.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = http.responseCode
            answer = code to (if (code < 400) http.inputStream else http.errorStream).bufferedReader().readText()
        }
        while (phone.isAlive) { ShadowLooper.idleMainLooper(); Thread.sleep(5) }
        ShadowLooper.idleMainLooper()
        return answer!!
    }

    private fun post(path: String, id: String, guest: String = "g1") =
        JSONObject(ask(path, JSONObject().put("videoId", id).put("kind", "video").put("guestId", guest).put("name", "Sam")).second)

    private fun queued() = NuTubeQueue.items.value.map { it.videoId }

    @Test fun `a guest finds a video, adds it and takes it back`() {
        assertEquals("unknown", post("api/add", "aaaaaaaaaaa").getString("status")) // Only what a search found
        ask("api/search?kind=video&q=cats")
        assertEquals("added", post("api/add", "aaaaaaaaaaa").getString("status"))
        assertEquals("duplicate", post("api/add", "aaaaaaaaaaa").getString("status"))
        assertEquals(listOf("aaaaaaaaaaa"), queued())
        assertEquals("Sam added Video aaaaaaaaaaa", ShadowToast.getTextOfLatestToast())
        val listed = JSONObject(ask("api/state?guestId=g1").second).getJSONArray("videos").getJSONObject(0)
        assertEquals("Sam", listed.getString("addedBy"))
        assertTrue(listed.getBoolean("mine"))
        assertEquals("denied", post("api/remove", "aaaaaaaaaaa", guest = "g2").getString("status"))
        assertEquals("removed", post("api/remove", "aaaaaaaaaaa").getString("status"))
        assertEquals(emptyList<String>(), queued())
    }

    @Test fun `with approval on a video waits for the TV, and locked takes nothing`() {
        ask("api/search?kind=video&q=cats")
        MusicPartyManager.setRequireApproval(true)
        assertEquals("pending", post("api/add", "aaaaaaaaaaa").getString("status"))
        assertEquals("Sam wants to add Video aaaaaaaaaaa", ShadowToast.getTextOfLatestToast())
        assertEquals(emptyList<String>(), queued())
        MusicPartyManager.approvePending(MusicPartyManager.state.value.pending.single().id)
        assertEquals(listOf("aaaaaaaaaaa"), queued())
        MusicPartyManager.setLocked(true)
        assertEquals("locked", post("api/add", "bbbbbbbbbbb").getString("status"))
    }

    @Test fun `nothing answers without the code in the address, or after the end`() {
        val url = MusicPartyManager.state.value.url!!
        assertEquals(403, ask("api/state", base = url.substringBefore("/party/") + "/party/guess/").first)
        assertTrue("What to add" in ask("").second)
        MusicPartyManager.stop()
        assertTrue(runCatching { URL(url).openConnection(java.net.Proxy.NO_PROXY).getInputStream() }.isFailure)
    }

    @Test fun `a guest's video stays out of the watch history, your own doesn't`() {
        NuTubeQueue.addFromGuest(video("aaaaaaaaaaa"))
        NuTubeQueue.remove("aaaaaaaaaaa") // It started playing
        for (id in listOf("aaaaaaaaaaa", "bbbbbbbbbbb")) YouTubeProgress.record(context, YouTubeProgress.ID_PREFIX + id, 60_000, 120_000)
        assertNull(YouTubeProgress.localPercentOrNull(context, "aaaaaaaaaaa"))
        assertEquals(50, YouTubeProgress.localPercentOrNull(context, "bbbbbbbbbbb"))
    }

    @Test fun `a guest's first song waits while something else has sound`() {
        every { GuestVideos.somethingIsOn(any()) } returns true
        assertEquals(QueueAddResult.ADDED, MusicPartyManager.enqueue(Song("s1", "Song", "Artist", null)))
        assertEquals("s1", MusicPlayer.state.value.queue.single().videoId)
        assertFalse(MusicPlayer.state.value.isBuffering || MusicPlayer.state.value.isPlaying)
    }

    @Test fun `links as phones share them`() {
        assertEquals("dQw4w9WgXcQ", GuestVideos.linkedId("https://youtu.be/dQw4w9WgXcQ?si=abc"))
        assertEquals("dQw4w9WgXcQ", GuestVideos.linkedId("Look at this https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=3"))
        assertNull(GuestVideos.linkedId("wonderwalls"))
    }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun screen(picture: String) {
        asTelevision()
        compose.setContent {
            NuvioTheme { MusicTextTheme { CompositionLocalProvider(LocalInputModeManager provides remote) { MusicPartyScreen {} } } }
        }
        settle()
        compose.picture(picture)
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `the screen before it starts`() { MusicPartyManager.stop(); screen("guest mode start") }

    @Test fun `the screen with videos and songs`() {
        every { GuestVideos.somethingIsOn(any()) } returns true
        for (i in 1..3) MusicPartyManager.enqueue(Song("s$i", "Song $i", "Artist $i", null, "3:0$i"))
        MusicPartyManager.recordAddition("s2", "Alex", "g2")
        for (id in listOf("aaaaaaaaaaa", "bbbbbbbbbbb")) {
            NuTubeQueue.addFromGuest(video(id, "A Very Long Video Title From a Friend Who Likes Long Video Titles, Part $id"))
            MusicPartyManager.recordAddition(videoKey(id), "Sam", "g1")
        }
        screen("guest mode")
        compose.onNodeWithText("Play Queue").assertExists()
    }
}
