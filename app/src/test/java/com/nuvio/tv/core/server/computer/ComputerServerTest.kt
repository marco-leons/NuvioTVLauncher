package com.nuvio.tv.core.server.computer

import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.R
import com.nuvio.tv.core.server.ThemeUploadServer
import com.nuvio.tv.settings.sharing.SharingStrings
import fi.iki.elonen.NanoHTTPD
import java.net.HttpURLConnection
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ComputerServerTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val on = mutableMapOf("a" to false)
    private val switches = object : ComputerSwitches {
        override suspend fun groups() = listOf(ComputerGroup("Playback", listOf(ComputerSection("Player", on.map { ComputerSwitch(it.key, "Skip \"Intros\"", it.value) }))))
        override suspend fun set(id: String, on: Boolean) = (id in this@ComputerServerTest.on).also { if (it) this@ComputerServerTest.on[id] = on }
    }
    private val server = ComputerServer.start(context, switches) { byteArrayOf(1) }!!
    private var sent: String? = null

    init {
        val page = object : NanoHTTPD(0) {
            override fun serve(session: IHTTPSession): Response {
                if (session.method == Method.POST) HashMap<String, String>().also { session.parseBody(it); sent = session.uri + " " + it["postData"] }
                return newFixedLengthResponse(Response.Status.OK, "text/html", "<body><img src=\"/logo.png\"><script>fetch('/api/x'); fetch(`/api/y`); a('/apis')</script></body>")
            }
        }
        server.pages = listOf(
            ComputerPage("one", R.string.computer_addons, R.string.computer_addons_sub, page, "?t=5"),
            ComputerPage("themes", R.string.computer_themes, R.string.computer_themes_sub, ThemeUploadServer.start(context, { true }, { null }, listen = false)!!)
        )
    }

    @After
    fun stop() = server.stop()

    private class Answer(val code: Int, val text: String, val connection: HttpURLConnection)

    private fun ask(path: String, cookie: String? = null, form: String? = null): Answer {
        val c = URL("http://127.0.0.1:${server.listeningPort}$path").openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        cookie?.let { c.setRequestProperty("Cookie", it) }
        if (form != null) {
            c.doOutput = true
            c.outputStream.use { it.write(form.toByteArray()) }
        }
        val code = c.responseCode
        return Answer(code, (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty(), c)
    }

    private fun enter(): String = ask("/enter", form = "code=${server.lock.code.value}").connection.getHeaderField("Set-Cookie").substringBefore(';')

    @Test
    fun `nothing is given or changed without the code`() {
        assertTrue(ask("/").text.contains("name=\"code\""))
        for (path in listOf("/api/settings", "/one/", "/one/api/x", "/themes/", "/anything")) assertEquals(path, 403, ask(path).code)
        assertEquals(403, ask("/api/settings", form = "id=a&on=true").code)
        assertEquals(403, ask("/api/settings", cookie = "nuvio_settings=guess").code)
        assertEquals(403, ask("/one/api/x", form = "x").code)
        assertNull(sent)
        assertFalse(on.getValue("a"))
    }

    @Test
    fun `the code lets in, also with a space in it and from the QR code`() {
        val code = server.lock.code.value!!
        val answer = ask("/enter", form = "code=${code.take(3)}+${code.drop(3)}")
        assertEquals(303, answer.code)
        val cookie = answer.connection.getHeaderField("Set-Cookie")
        assertTrue(cookie, cookie.contains("HttpOnly") && cookie.contains("SameSite=Strict"))
        assertTrue(ask("/", cookie.substringBefore(';')).text.contains("href=\"/one/?t=5\""))
        assertEquals(303, ask("/?code=$code").code)
        assertTrue(server.lock.entered.value)
        assertTrue(server.address("10.0.0.2", code).endsWith("/?code=$code"))
    }

    @Test
    fun `wrong codes change the code, and in the end nobody new gets in`() {
        val lock = ComputerLock()
        val key = lock.enter(lock.code.value!!)
        val codes = HashSet<String?>()
        repeat(ComputerLock.TRIES * ComputerLock.CODES) { codes += lock.code.value; assertNull(lock.enter("no")) }
        assertEquals(ComputerLock.CODES, codes.size)
        assertNull(lock.code.value)
        assertNull(lock.enter(codes.last()!!))
        assertTrue("who was in stays in", lock.lets(key))
        assertFalse(lock.lets(null))
    }

    @Test
    fun `a switch is shown and changed`() {
        val cookie = enter()
        assertTrue(ask("/api/settings", cookie).text.contains("\"id\":\"a\""))
        assertEquals(200, ask("/api/settings", cookie, "id=a&on=true").code)
        assertTrue(on.getValue("a"))
        assertEquals(409, ask("/api/settings", cookie, "id=b&on=true").code)
        assertEquals(400, ask("/api/settings", cookie, "id=a&on=maybe").code)
        assertEquals(400, ask("/api/settings", cookie, "id=a&on=" + "x".repeat(9000)).code)
    }

    @Test
    fun `a phone page works under its own address`() {
        val cookie = enter()
        assertEquals("/one/?t=5", ask("/one", cookie).connection.getHeaderField("Location"))
        val page = ask("/one/", cookie).text
        assertTrue(page, page.contains("src=\"/one/logo.png\"") && page.contains("fetch('/one/api/x')") && page.contains("fetch(`/one/api/y`)") && page.contains("a('/apis')"))
        assertTrue(page.contains("href=\"/\""))
        ask("/one/api/x", cookie, "hello=1")
        assertTrue(sent, sent!!.startsWith("/api/x"))
        assertEquals(404, ask("/none/", cookie).code)
        val themes = ask("/themes/", cookie)
        assertEquals(200, themes.code)
        assertTrue(themes.text.contains("'/themes/api/theme'") || themes.text.contains("\"/themes/api/theme\""))
    }

    @Test
    fun `the settings shown have a name, and those with a known default exist`() {
        val ids = ComputerSettings.FIELDS.map { it.id }.toSet()
        assertTrue(ids.size > 200)
        assertEquals(emptyList<String>(), SettingDefaults.ids.filter { it !in ids })
        assertEquals(emptyList<String>(), ComputerSettings.FIELDS.filter { SharingStrings.label(it) == R.string.sharing_unknown_setting }.map { it.id })
        assertTrue(ComputerSettings.FIELDS.none { it.ownerManaged })
    }
}
