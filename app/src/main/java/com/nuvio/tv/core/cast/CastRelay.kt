package com.nuvio.tv.core.cast

import android.content.Context
import android.util.Log
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.ui.screens.player.PlayerPlaybackNetworking
import com.nuvio.vpn.android.VpnHttpClient
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.io.SequenceInputStream
import java.net.URI
import java.security.MessageDigest
import java.util.UUID
import okhttp3.Call
import okhttp3.Request

/**
 * Hands the stream being cast to the Cast device. The phone fetches it, because many streams need headers a Cast
 * device can't send, or live on the phone itself, and HLS and DASH need permission headers (CORS) that providers
 * leave out. Every address carries a random token, and only addresses found in what is being cast are fetched.
 */
class CastRelay internal constructor(
    private val media: CastMedia,
    private val host: String,
    private val http: Call.Factory,
    workFolder: File,
) : NanoHTTPD(0) {
    private val token = UUID.randomUUID().toString().replace("-", "")
    private val feed = if (media.rawTs) CastTsFeed(media, File(workFolder, token)) else null

    /** The addresses given out, by the short name each has here; the longest unused go first. */
    private val addresses = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > MAX_ADDRESSES
    }

    /** What the Cast device is told to play. */
    val address: String get() = if (feed != null) "$root/ts/${feed.playlistName}" else relayed(media.url)

    /** The subtitles, as the kind a Cast device reads. */
    val subtitleAddress: String? get() = media.subtitle?.let { "$root/sub/subtitles.vtt" }

    private val root: String get() = "http://$host:$listeningPort/$token"

    /** Starts the relay; [stop] ends it and what it was reading. */
    fun open(): CastRelay = apply {
        start(READ_TIMEOUT_MS, true)
        feed?.start()
    }

    override fun stop() {
        super.stop()
        feed?.stop()
    }

    private fun remember(address: String): String {
        val name = MessageDigest.getInstance("SHA-256").digest(address.toByteArray()).take(10).joinToString("") { "%02x".format(it) }
        synchronized(addresses) { addresses[name] = address }
        return name
    }

    private fun relayed(address: String): String = "$root/f/${remember(address)}"
    private fun relayedFolder(address: String): String = "$root/d/${remember(address)}/"

    override fun serve(session: IHTTPSession): Response {
        val parts = session.uri.trimStart('/').split('/', limit = 4)
        if (parts.size < 3 || parts[0] != token) return refuse(Response.Status.NOT_FOUND)
        if (session.method == Method.OPTIONS) return newFixedLengthResponse(Response.Status.NO_CONTENT, MIME_PLAINTEXT, "").open()
        if (session.method != Method.GET && session.method != Method.HEAD) return refuse(Response.Status.METHOD_NOT_ALLOWED)
        return try {
            when (parts[1]) {
                "f" -> known(parts[2])?.let { fetch(it, session) }
                "d" -> known(parts[2])?.let { fetch(it + rest(parts.getOrElse(3) { "" }, session.queryParameterString), session) }
                "sub" -> media.subtitle?.let(::subtitles)
                "ts" -> feed?.file(parts[2])?.let { serveFile(it, if (it.name.endsWith(".m3u8")) CastTypes.HLS else CastTypes.TS, session) }
                else -> null
            } ?: refuse(Response.Status.NOT_FOUND)
        } catch (e: Exception) {
            Log.w(TAG, "could not fetch a part: ${e.javaClass.simpleName}")
            refuse(Response.Status.lookup(502) ?: Response.Status.INTERNAL_ERROR)
        }
    }

    private fun subtitles(subtitle: CastSubtitle): Response {
        val request = Request.Builder().url(subtitle.url).apply { subtitle.headers.forEach { (name, value) -> header(name, value) } }.build()
        val bytes = http.newCall(request).execute().use { answer ->
            if (!answer.isSuccessful) return refuse(Response.Status.NOT_FOUND)
            CastSubtitles.toWebVtt(checkNotNull(answer.body).bytes(), subtitle.delayMs).toByteArray()
        }
        return newFixedLengthResponse(Response.Status.OK, CastSubtitles.TYPE, ByteArrayInputStream(bytes), bytes.size.toLong()).open()
    }

    private fun known(name: String): String? = synchronized(addresses) { addresses[name] }

    private fun rest(path: String, query: String?): String =
        URI(null, null, path, null).rawPath + if (query.isNullOrEmpty()) "" else "?$query"

    private fun fetch(address: String, session: IHTTPSession): Response {
        localFile(address)?.let { return serveFile(it, media.mimeType, session) }
        val range = session.headers["range"]
        val request = Request.Builder().url(address).apply {
            media.headers.forEach { (name, value) -> if (!name.equals("Range", true) && !name.equals("Host", true)) header(name, value) }
            if (media.headers.keys.none { it.equals("User-Agent", true) }) header("User-Agent", USER_AGENT)
            // Asked for as it is: a length and a range count the bytes that are really sent.
            header("Accept-Encoding", "identity")
            if (range != null) header("Range", range)
            if (session.method == Method.HEAD) head()
        }.build()
        val answer = http.newCall(request).execute()
        var handedOver = false
        try {
            val body = checkNotNull(answer.body)
            if (!answer.isSuccessful) return refuse(Response.Status.lookup(answer.code) ?: Response.Status.NOT_FOUND)
            val from = answer.request.url.toString() // After redirects: what a playlist's own addresses count from
            val type = answer.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
            val source = body.byteStream()
            val start = if (session.method == Method.HEAD || (range != null && !range.startsWith("bytes=0-"))) ByteArray(0) else source.peekStart()
            val head = start.toString(Charsets.UTF_8).trimStart('\uFEFF').trimStart()
            val playlist = when {
                head.startsWith("#EXTM3U") -> CastTypes.HLS
                "<MPD" in head || (address == media.url && media.mimeType == CastTypes.DASH && head.startsWith("<?xml")) -> CastTypes.DASH
                else -> null
            }
            if (playlist != null) {
                val whole = start + source.readBytes()
                val bytes = if (playlist == CastTypes.HLS) CastPlaylists.hls(whole.toString(Charsets.UTF_8), from, ::relayed).toByteArray()
                else CastPlaylists.dash(whole, from, ::relayed, ::relayedFolder)
                return newFixedLengthResponse(Response.Status.OK, playlist, ByteArrayInputStream(bytes), bytes.size.toLong())
                    .open().apply { addHeader("Cache-Control", "no-store") }
            }
            val length = answer.header("Content-Length")?.toLongOrNull()
            // Some servers call every file a plain download; the Cast device wants to know what it is.
            val told = if (address == media.url && (type.isEmpty() || type == "application/octet-stream" || type == "application/force-download")) media.mimeType
                else type.ifEmpty { "application/octet-stream" }
            val stream = object : FilterInputStream(SequenceInputStream(ByteArrayInputStream(start), source)) {
                override fun close() = answer.close()
            }
            val status = Response.Status.lookup(answer.code) ?: Response.Status.OK
            val response = if (length != null) newFixedLengthResponse(status, told, stream, length) else newChunkedResponse(status, told, stream)
            handedOver = true
            return response.open().apply {
                answer.header("Content-Range")?.let { addHeader("Content-Range", it) }
                addHeader("Accept-Ranges", if (answer.code == 206 || answer.header("Accept-Ranges") == "bytes") "bytes" else "none")
            }
        } finally {
            if (!handedOver) answer.close()
        }
    }

    /** The first bytes, enough to tell a playlist from a video. */
    private fun InputStream.peekStart(): ByteArray {
        val bytes = ByteArray(PEEK_BYTES)
        var filled = 0
        while (filled < bytes.size) {
            val read = read(bytes, filled, bytes.size - filled)
            if (read < 0) break
            filled += read
        }
        return bytes.copyOf(filled)
    }

    /** A download or recording on this phone. Only the one being cast: an address inside a playlist never opens a file. */
    private fun localFile(address: String): File? {
        if (address != media.url) return null
        val path = when {
            address.startsWith("file:") -> runCatching { URI(address).path }.getOrNull()
            address.startsWith("/") -> address
            else -> null
        } ?: return null
        return File(path).takeIf { it.isFile }
    }

    private fun serveFile(file: File, type: String, session: IHTTPSession): Response {
        val size = file.length()
        val asked = session.headers["range"]?.let { Regex("""bytes=(\d*)-(\d*)""").find(it) }?.destructured
        val (from, to) = asked?.let { (a, b) ->
            if (a.isEmpty()) (size - (b.toLongOrNull() ?: 0L)).coerceAtLeast(0L) to size - 1
            else a.toLong() to (b.toLongOrNull() ?: (size - 1)).coerceAtMost(size - 1)
        } ?: (0L to size - 1)
        if (asked != null && (from >= size || from > to)) {
            return refuse(Response.Status.RANGE_NOT_SATISFIABLE).apply { addHeader("Content-Range", "bytes */$size") }
        }
        val reader = RandomAccessFile(file, "r").apply { seek(from) }
        val stream = object : InputStream() {
            override fun read() = reader.read()
            override fun read(b: ByteArray, off: Int, len: Int) = reader.read(b, off, len)
            override fun close() = reader.close()
        }
        val status = if (asked != null) Response.Status.PARTIAL_CONTENT else Response.Status.OK
        return newFixedLengthResponse(status, type, stream, to - from + 1).open().apply {
            addHeader("Accept-Ranges", "bytes")
            if (asked != null) addHeader("Content-Range", "bytes $from-$to/$size")
            if (file.name.endsWith(".m3u8")) addHeader("Cache-Control", "no-store")
        }
    }

    private fun refuse(status: Response.IStatus): Response = newFixedLengthResponse(status, MIME_PLAINTEXT, "").open()

    /** Lets the player page on the Cast device, which comes from another address, read the answer. */
    private fun Response.open(): Response = apply {
        addHeader("Access-Control-Allow-Origin", "*")
        addHeader("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
        addHeader("Access-Control-Allow-Headers", "Content-Type, Accept-Encoding, Range")
        addHeader("Access-Control-Expose-Headers", "Content-Length, Content-Range, Accept-Ranges")
    }

    /** Video isn't compressed again on the way, which would also drop its length. */
    override fun useGzipWhenAccepted(r: Response?) = false

    companion object {
        private const val TAG = "CastRelay"
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_ADDRESSES = 20_000
        private const val PEEK_BYTES = 512
        internal const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"

        /** What fetches streams, the same way the player does. */
        internal fun http(): Call.Factory = VpnHttpClient.wrap(PlayerPlaybackNetworking.createHttpClient())

        /** A relay for [media], already running; null when the phone has no address on the network. */
        fun start(context: Context, media: CastMedia): CastRelay? {
            val host = DeviceIpAddress.get(context) ?: return null
            return CastRelay(media, host, http(), File(context.cacheDir, "cast")).open()
        }
    }
}
