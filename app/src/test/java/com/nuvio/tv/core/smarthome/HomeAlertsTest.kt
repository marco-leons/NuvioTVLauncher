package com.nuvio.tv.core.smarthome

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class HomeAlertsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val door = AlertTopic("door", camera = "rtsp://cam", added = 1)
    private val own = AlertTopic("wash", "http://192.168.1.5:8080", added = 1)
    private fun alert(id: String, topic: AlertTopic = door) = HomeAlert(id, topic.link, "", "Ding", 100)

    @Test
    fun `a topic is a name or a whole address`() {
        assertEquals("https://ntfy.sh/my-door_1", topicFrom("  my-door_1 ")?.link)
        assertEquals("http://192.168.1.5:8080/door", topicFrom("http://192.168.1.5:8080/door/")?.link)
        assertEquals("https://ntfy.sh/door", topicFrom("ntfy.sh/door")?.link)
        listOf("", "my door", "https://", "a,b", "x".repeat(65), "http://bad host/door").forEach { assertNull(it, topicFrom(it)) }
        assertNotNull(topicFrom(newTopic().name))
        assertNotEquals(newTopic().name, newTopic().name)
    }

    @Test
    fun `an alert is kept once, also after the list was cleared`() {
        val book = AlertBook(listOf(door)).plus(door.server, alert("1"))!!
        assertNull(book.plus(door.server, alert("1")))
        assertNull(book.copy(alerts = emptyList()).plus(door.server, alert("1")))
        val many = (2..60).fold(book) { b, i -> b.plus(door.server, alert("$i"))!! }
        assertEquals(30, many.alerts.size)
        assertEquals("60", many.alerts.first().id)
        assertEquals("60", many.last[door.server])
    }

    @Test
    fun `a topic that is taken off takes its alerts along`() {
        val book = AlertBook().with(door).with(own).plus(door.server, alert("1"))!!.plus(own.server, alert("2", own))!!
        assertEquals(listOf(door.copy(camera = null), own), book.with(door.copy(camera = null)).topics)
        val left = book.without(own)
        assertEquals(listOf("1"), left.alerts.map { it.id })
        assertEquals(setOf(door.server), left.last.keys)
    }

    @Test
    fun `what is saved is there again`() {
        assertTrue(HomeAlerts.update(context) { it.with(door) })
        assertFalse(HomeAlerts.update(context) { null })
        assertEquals(listOf(door), HomeAlerts.book(context).value.topics)
        assertTrue(context.getSharedPreferences("launcher_home_alerts", Context.MODE_PRIVATE).getString("book", "")!!.contains("rtsp://cam"))
    }

    @Test
    fun `only new alerts that may disturb pop up`() {
        val line = NtfyLine("1", time = 1_000, event = "message", topic = "door")
        assertTrue(HomeAlertWatch.shows(line, 1_010))
        assertTrue(HomeAlertWatch.shows(line.copy(priority = 5), 1_010))
        assertFalse("low", HomeAlertWatch.shows(line.copy(priority = 2), 1_010))
        assertFalse("the TV was off", HomeAlertWatch.shows(line, 5_000))
    }

    @Test
    fun `listening gives every line, and fails when the server hangs up`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val body = """
                {"id":"a","time":1735000000,"event":"open","topic":"door,wash"}

                {"id":"b","time":1735000001,"expires":1735043201,"event":"message","topic":"door","title":"Front door","message":"Someone rang","priority":4,"tags":["bell"]}
                not json
                {"id":"c","time":1735000002,"event":"message","topic":"wash","message":"Done"}
            """.trimIndent()
            server.enqueue(MockResponse.Builder().body(body).build())
            server.enqueue(MockResponse.Builder().body(body).build())
            server.enqueue(MockResponse.Builder().code(429).build())
            server.enqueue(MockResponse.Builder().body("{}").build())
            val at = server.url("/").toString().trimEnd('/')
            val lines = Ntfy.lines(at, listOf("wash", "door"), "xyz").take(3).toList()
            assertEquals("/door,wash/json?since=xyz", server.takeRequest().target)
            assertEquals(NtfyLine("b", 1735000001, "message", "door", "Front door", "Someone rang", 4), lines[1])
            assertEquals(NtfyLine("c", 1735000002, "message", "wash", "", "Done", 3), lines[2])
            assertThrows(IOException::class.java) { runBlocking { Ntfy.lines(at, listOf("door"), "1").toList() } }
            assertThrows(IOException::class.java) { runBlocking { Ntfy.lines(at, listOf("door"), "1").first() } }
            repeat(2) { server.takeRequest() }
            assertTrue(Ntfy.send(AlertTopic("door", at), "Hello"))
            val sent = server.takeRequest()
            assertEquals("POST /door Hello", "${sent.method} ${sent.target} ${sent.body?.utf8()}")
        }
    }
}
