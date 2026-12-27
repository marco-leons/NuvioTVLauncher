package com.nuvio.tv.core.letterboxd

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.server.WebPageDirection
import com.nuvio.tv.core.util.withAppLocale
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLDecoder

/** Takes a file from Letterboxd's Export Your Data from a browser on the same network, while Add From a File is open. */
class LetterboxdUploadServer(
    private val context: Context,
    /** How many lists were in the file; 0 when it is another file. */
    private val onFile: (name: String, bytes: ByteArray) -> Int,
    private val logo: () -> ByteArray?,
    port: Int
) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response {
        val get = session.method == Method.GET
        return when {
            get && session.uri == "/" -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", letterboxdPage(context))
            get && session.uri == "/logo.png" -> logo()?.let { newFixedLengthResponse(Response.Status.OK, "image/png", ByteArrayInputStream(it), it.size.toLong()) } ?: notFound()
            // The header is one a page on another site can't send, so only this page can send a file.
            session.method == Method.POST && session.uri == "/api/letterboxd" && session.headers["x-nuvio-file"] != null -> upload(session)
            else -> notFound()
        }
    }

    private fun upload(session: IHTTPSession): Response {
        val name = runCatching { URLDecoder.decode(session.headers["x-nuvio-file"].orEmpty(), "UTF-8") }.getOrDefault("").substringAfterLast('/')
        val length = session.headers["content-length"]?.toIntOrNull()?.takeIf { it in 1..LETTERBOXD_FILE_MAX } ?: return answer(0)
        val bytes = ByteArray(length)
        var at = 0
        while (at < length) {
            val read = session.inputStream.read(bytes, at, length - at)
            if (read <= 0) return answer(0)
            at += read
        }
        return answer(runCatching { onFile(name, bytes) }.getOrDefault(0))
    }

    /** What was sent may not have been read to its end, so the connection closes: the rest would be taken for the next request. */
    private fun Response.hangUp() = apply { closeConnection(true) }
    private fun answer(lists: Int): Response {
        val body = JSONObject().put("lists", lists).toString()
        return if (lists > 0) newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", body)
        else newFixedLengthResponse(Response.Status.BAD_REQUEST, "application/json; charset=utf-8", body).hangUp()
    }
    private fun notFound(): Response = newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found").hangUp()

    companion object {
        fun start(context: Context, onFile: (String, ByteArray) -> Int, logo: () -> ByteArray?): LetterboxdUploadServer? {
            for (port in 8120 until 8126) {
                val server = LetterboxdUploadServer(context, onFile, logo, port)
                if (runCatching { server.start(SOCKET_READ_TIMEOUT, false) }.isSuccess) return server
            }
            return null
        }
    }
}

/** The page a phone or computer opens to send the file. */
internal fun letterboxdPage(base: Context): String {
    val context = base.withAppLocale()
    fun text(id: Int) = context.getString(id).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    fun script(id: Int) = JSONObject.quote(context.getString(id)).replace("<", "\\u003c")
    val appName = text(R.string.app_name)
    return """
<!DOCTYPE html>
<html ${WebPageDirection.htmlAttributes(base)}>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>$appName - Letterboxd</title>
<style>
  * { margin: 0; padding: 0; box-sizing: border-box; }
  body { font-family: Inter, -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background: #0d0d0f; color: #fff; line-height: 1.5; }
  .page { max-width: 600px; margin: 0 auto; padding: 2rem 1.25rem; }
  .logo { display: block; height: 40px; margin: 0 auto 1.5rem; }
  h2 { font-size: 1.2rem; }
  p { color: #b3b3b8; font-size: 0.95rem; margin-top: 0.5rem; }
  .btn { display: block; text-align: center; background: #fff; color: #111; border-radius: 100px; padding: 0.9rem 1.2rem; font-weight: 600; margin-top: 1.25rem; cursor: pointer; }
  .file { position: absolute; opacity: 0; width: 1px; height: 1px; }
  .file:focus-visible + .btn { outline: 3px solid #42a5f5; outline-offset: 2px; }
  #status { min-height: 1.5rem; margin-top: 1rem; text-align: center; color: #87efac; }
  #status.bad { color: #ff8a94; }
</style>
</head>
<body>
<div class="page">
  <img src="/logo.png" alt="$appName" class="logo">
  <h2>${text(R.string.letterboxd_from_file)}</h2>
  <p>${text(R.string.letterboxd_web_how)}</p>
  <input id="file" class="file" type="file" accept=".zip,.csv,application/zip,text/csv">
  <label class="btn" for="file">${text(R.string.letterboxd_web_choose)}</label>
  <div id="status" role="status"></div>
</div>
<script>
const file = document.getElementById('file'), status = document.getElementById('status');
function show(text, bad) { status.textContent = text; status.className = bad ? 'bad' : ''; }
file.addEventListener('change', async () => {
  const f = file.files[0];
  if (!f) return;
  if (f.size > $LETTERBOXD_FILE_MAX) { show(${script(R.string.letterboxd_web_wrong)}, true); return; }
  show(${script(R.string.web_subtitle_font_uploading)}, false);
  try {
    const answer = await fetch('/api/letterboxd', { method: 'POST', headers: { 'X-Nuvio-File': encodeURIComponent(f.name) }, body: f });
    show(answer.ok ? ${script(R.string.letterboxd_web_done)} : ${script(R.string.letterboxd_web_wrong)}, !answer.ok);
  } catch (e) { show(${script(R.string.web_subtitle_font_connection_error)}, true); }
  file.value = '';
});
</script>
</body>
</html>
""".trimIndent()
}
