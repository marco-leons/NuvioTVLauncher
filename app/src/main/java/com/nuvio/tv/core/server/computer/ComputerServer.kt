package com.nuvio.tv.core.server.computer

import android.content.Context
import androidx.annotation.StringRes
import com.nuvio.tv.R
import com.nuvio.tv.core.server.WebPageDirection
import com.nuvio.tv.core.util.withAppLocale
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response.Status
import java.io.ByteArrayInputStream
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

/** One of the phone pages, shown at /[path]/ by [ComputerServer]. [server] has no port of its own. [query] is what its link ends with. */
class ComputerPage(val path: String, @param:StringRes val title: Int, @param:StringRes val about: Int, val server: NanoHTTPD, val query: String = "")

/** The settings the page reads and changes. */
internal interface ComputerSwitches {
    suspend fun groups(): List<ComputerGroup>
    suspend fun set(id: String, on: Boolean): Boolean
}

/**
 * Settings on Your Computer: one address for a browser at home with the on/off settings and every phone page. It runs
 * only while its pop-up is open on the TV, and answers nothing but its own code question until the code is typed.
 */
internal class ComputerServer(
    context: Context,
    private val switches: ComputerSwitches,
    private val logo: () -> ByteArray?,
    val lock: ComputerLock = ComputerLock(),
    port: Int
) : NanoHTTPD(port) {
    private val app = context.applicationContext
    private val words = app.withAppLocale()

    /** They come up one by one, as each has read what it shows. */
    @Volatile var pages: List<ComputerPage> = emptyList()

    /** [ip] is the TV's. Without [code] it is the one to type over. */
    fun address(ip: String, code: String? = null) = "http://$ip:$listeningPort" + if (code != null) "/?code=$code" else ""

    override fun serve(session: IHTTPSession): Response {
        val post = session.method == Method.POST
        if (session.method == Method.GET && session.uri == "/logo.png") return logo()?.let { newFixedLengthResponse(Status.OK, "image/png", ByteArrayInputStream(it), it.size.toLong()) } ?: missing()
        // A page of another site may send forms here, but not as ours.
        val origin = session.headers["origin"]
        if (post && origin != null && origin.substringAfter("://") != session.headers["host"]) return refused(Status.FORBIDDEN)
        if (session.uri == "/enter" && post) return enter(form(session)?.get("code").orEmpty())
        val asked = session.parameters["code"]?.firstOrNull()
        if (session.uri == "/" && !post && asked != null) return enter(asked)
        if (!lock.lets(session.cookies.read(COOKIE))) {
            return if (session.uri == "/" && !post) html(Status.OK, codePage(wrong = false)) else refused(Status.FORBIDDEN)
        }
        return when {
            session.uri == "/" && !post -> html(Status.OK, mainPage())
            session.uri == "/api/settings" -> if (post) change(session) else json(Json.encodeToString(runBlocking { switches.groups() }))
            else -> mounted(session)
        }
    }

    private fun enter(code: String): Response {
        val key = lock.enter(code) ?: return html(Status.FORBIDDEN, codePage(wrong = true))
        return newFixedLengthResponse(Status.REDIRECT_SEE_OTHER, MIME_PLAINTEXT, "").apply {
            addHeader("Location", "/")
            addHeader("Set-Cookie", "$COOKIE=$key; Path=/; HttpOnly; SameSite=Strict")
        }
    }

    private fun change(session: IHTTPSession): Response {
        val asked = form(session) ?: return refused(Status.BAD_REQUEST)
        val on = asked["on"]?.toBooleanStrictOrNull()
        val id = asked["id"]
        if (on == null || id == null) return refused(Status.BAD_REQUEST)
        val done = runCatching { runBlocking { switches.set(id, on) } }.getOrDefault(false)
        return if (done) json("{}") else refused(Status.CONFLICT)
    }

    /** The phone page under the address asked for, which thinks it is at the top as it is on its own port. */
    private fun mounted(session: IHTTPSession): Response {
        val path = session.uri.removePrefix("/").substringBefore('/')
        val page = pages.firstOrNull { it.path == path } ?: return missing()
        val rest = session.uri.removePrefix("/$path")
        // Without the / at its end the browser would look for its files one step too high.
        if (rest.isEmpty()) return newFixedLengthResponse(Status.REDIRECT_SEE_OTHER, MIME_PLAINTEXT, "").apply { addHeader("Location", "/$path/${page.query}") }
        val answer = page.server.serve(object : IHTTPSession by session {
            override fun getUri(): String = rest
        })
        if (rest != "/" || answer.status != Status.OK) return answer
        val text = answer.data.use { it.readBytes().decodeToString() }
        return html(Status.OK, moved(text, path).replace("</body>", backLink() + "</body>"))
    }

    private fun backLink() = "<a href=\"/\" style=\"position:absolute;top:12px;inset-inline-start:12px;z-index:99;padding:8px 14px;border-radius:100px;" +
        "background:#fff;color:#000;font:600 14px sans-serif;text-decoration:none\">${escape(words.getString(R.string.computer_back))}</a>"

    private fun codePage(wrong: Boolean) = page("computer/code.html", mapOf(
        "title" to words.getString(R.string.computer_title),
        "sub" to words.getString(R.string.computer_code_sub),
        "message" to if (wrong) words.getString(R.string.computer_code_wrong) else "",
        "label" to words.getString(R.string.computer_code),
        "enter" to words.getString(R.string.computer_enter)
    ))

    private fun mainPage() = page("computer/settings.html", mapOf(
        "title" to words.getString(R.string.computer_title),
        "sub" to words.getString(R.string.computer_page_sub),
        "search" to words.getString(R.string.computer_search),
        "none" to words.getString(R.string.computer_search_none),
        "failed" to words.getString(R.string.computer_failed),
        "gone" to words.getString(R.string.computer_gone)
    )).replace("{{pages}}", pages.joinToString("") {
        "<a href=\"/${it.path}/${it.query}\"><b>${escape(words.getString(it.title))}</b><span>${escape(words.getString(it.about))}</span></a>"
    })

    private fun page(asset: String, texts: Map<String, String>): String {
        val html = app.assets.open(asset).bufferedReader().use { it.readText() }.replace("{{html}}", WebPageDirection.htmlAttributes(app))
        return texts.entries.fold(html) { page, (key, text) -> page.replace("{{$key}}", escape(text)) }
    }

    /** What a small form sent, or null when it is too big to be one. Reads it to its end: the rest would be taken for the next request. */
    private fun form(session: IHTTPSession): Map<String, String>? {
        if ((session.headers["content-length"]?.toLongOrNull() ?: Long.MAX_VALUE) > MAX_BODY) return null
        session.parseBody(HashMap())
        return session.parameters.mapValues { it.value.firstOrNull().orEmpty() }
    }

    private fun json(body: String) = newFixedLengthResponse(Status.OK, "application/json; charset=utf-8", body).private()
    private fun html(status: Status, body: String) = newFixedLengthResponse(status, "text/html; charset=utf-8", body).private()
    /** What was sent may not have been read, so the connection closes. */
    private fun refused(status: Status) = newFixedLengthResponse(status, MIME_PLAINTEXT, "").apply { closeConnection(true) }
    private fun missing() = refused(Status.NOT_FOUND)
    private fun Response.private() = apply {
        addHeader("Cache-Control", "no-store")
        addHeader("Referrer-Policy", "no-referrer")
        addHeader("X-Frame-Options", "DENY")
    }

    companion object {
        private const val COOKIE = "nuvio_settings"
        private const val MAX_BODY = 4 * 1024

        /** Starts it on a free port, or null when there is none. */
        fun start(context: Context, switches: ComputerSwitches, logo: () -> ByteArray?): ComputerServer? = (8140 until 8150).firstNotNullOfOrNull { port ->
            runCatching { ComputerServer(context, switches, logo, port = port).also { it.start(SOCKET_READ_TIMEOUT, true) } }.getOrNull()
        }

        /** [html] with its own addresses, which all start at the top, under /[path]. */
        internal fun moved(html: String, path: String): String = html.replace(OWN_ADDRESS) { "${it.groupValues[1]}/$path/${it.groupValues[2]}" }

        private val OWN_ADDRESS = Regex("([\"'`])/(api/|logo\\.png)")
        internal fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
    }
}
