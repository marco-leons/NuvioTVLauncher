package com.nuvio.tv.launcher

import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * A file the app downloads from someone else's release instead of carrying it in the APK, checked by size and SHA-256
 * before use. With [stored] it is packed inside a bigger file: [stored] bytes from [offset], read with one range request.
 */
class PinnedDownload(val name: String, private val source: String, val size: Long, private val sha256: String, private val offset: Long = 0, private val stored: Long? = null) {

    /** It is in [folder] and the right size (its SHA-256 was checked when it was saved). */
    fun isIn(folder: File): Boolean = File(folder, name).length() == size

    /** Saves it in [folder]. Blocking. [onBytes] hears how much is done. Null when it worked, otherwise a short reason. */
    fun fetch(folder: File, onBytes: (Long) -> Unit): String? {
        folder.mkdirs()
        val target = File(folder, name)
        val partial = File(target.path + ".part")
        var connection: HttpURLConnection? = null
        return try {
            var location = URL(source)
            var redirects = 0
            // GitHub answers with a redirect to its file host; follow it by hand, asking for the same range.
            while (true) {
                val current = (location.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    if (stored != null) setRequestProperty("Range", "bytes=$offset-${offset + stored - 1}")
                }
                connection = current
                if (current.responseCode !in 300..399) break
                if (++redirects > 5) return "too many redirects"
                location = URL(location, current.getHeaderField("Location") ?: return "missing redirect location")
                current.disconnect()
            }
            val response = checkNotNull(connection)
            val raw = when (response.responseCode) {
                206 -> response.inputStream
                200 -> response.inputStream.also { skipFully(it, offset) } // the whole file, or a host that ignores ranges
                else -> return "HTTP ${response.responseCode}"
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            (if (stored == null) raw else InflaterInputStream(BoundedStream(raw, stored), Inflater(true), 64 * 1024)).use { input ->
                FileOutputStream(partial).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        written += n
                        if (written > size) return "$name did not match"
                        onBytes(written)
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (written != size || sha != sha256) return "$name did not match"
            if (!partial.renameTo(target)) return "could not save $name"
            null
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (failure: Exception) {
            failure.message ?: failure.javaClass.simpleName
        } finally {
            partial.delete()
            connection?.disconnect()
        }
    }

    private fun skipFully(input: InputStream, count: Long) {
        var left = count
        while (left > 0) {
            val skipped = input.skip(left)
            if (skipped <= 0) { if (input.read() < 0) throw EOFException(); left-- } else left -= skipped
        }
    }

    /** Stops reading after [limit] bytes, so a whole-file answer is not read to the end. */
    private class BoundedStream(private val input: InputStream, private var limit: Long) : FilterInputStream(input) {
        override fun read(): Int = if (limit <= 0) -1 else input.read().also { if (it >= 0) limit-- }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (limit <= 0) return -1
            val n = input.read(b, off, minOf(len.toLong(), limit).toInt())
            if (n > 0) limit -= n
            return n
        }
    }
}
