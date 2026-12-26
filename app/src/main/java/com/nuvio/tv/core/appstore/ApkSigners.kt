package com.nuvio.tv.core.appstore

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Who signed an APK that is still on a server: GitHub says nothing about that, and an update may only be offered when it
 * is the maker of the installed app. Reads just the few parts of the file it needs. Android checks the signature itself
 * when the app is installed; this only says beforehand whether that can work.
 */
internal object ApkSigners {
    private const val END_OF_ZIP = 0x06054b50
    private const val END_SIZE = 22
    private const val MAX_COMMENT = 65_535
    private const val MAGIC = "APK Sig Block 42"
    private const val FOOTER_SIZE = 24
    private const val MAX_BLOCK = 8L * 1024 * 1024
    /** Versions 2, 3 and 3.1. A maker who changed keys has the old one in one and the new one in another, and both count. */
    private val SIGNATURES = setOf(0x7109871aL, 0xf05368c0L, 0x1b93ad61L)

    /**
     * The SHA-256 of the certificates of the APK of [size] bytes; empty when it has no signature this can read. [read]
     * gives a number of bytes from a place in the file.
     */
    fun read(size: Long, read: (from: Long, count: Int) -> ByteArray): Set<String> {
        if (size < END_SIZE) return emptySet()
        // Nearly every APK ends right after its list of files, so the short read is enough.
        val directory = directory(read(size - END_SIZE, END_SIZE)) ?: run {
            val tail = minOf(size, (END_SIZE + MAX_COMMENT).toLong()).toInt()
            directory(read(size - tail, tail))
        } ?: return emptySet()
        if (directory < FOOTER_SIZE + 8 || directory > size) return emptySet()
        val footer = read(directory - FOOTER_SIZE, FOOTER_SIZE).little()
        val length = footer.long
        val magic = ByteArray(MAGIC.length).also(footer::get).decodeToString()
        if (magic != MAGIC || length !in FOOTER_SIZE.toLong()..minOf(MAX_BLOCK, directory - 8)) return emptySet()
        return certificates(read(directory - length, (length - FOOTER_SIZE).toInt()).little())
    }

    private fun ByteArray.little(): ByteBuffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)

    /** Where the ZIP's list of files starts, from the end of the file. */
    private fun directory(tail: ByteArray): Long? {
        val bytes = tail.little()
        for (at in tail.size - END_SIZE downTo 0) {
            if (bytes.getInt(at) == END_OF_ZIP && bytes.getShort(at + 20).toInt() and 0xffff == tail.size - END_SIZE - at) return bytes.getInt(at + 16).toLong() and 0xffffffffL
        }
        return null
    }

    private fun certificates(pairs: ByteBuffer): Set<String> {
        val found = mutableSetOf<String>()
        while (pairs.remaining() >= 12) {
            val length = pairs.long
            if (length < 4 || length > pairs.remaining()) break
            val pair = pairs.part(length.toInt())
            if (pair.int.toLong() and 0xffffffffL !in SIGNATURES) continue
            val signers = pair.lengthPrefixed()
            while (signers.hasRemaining()) {
                val signed = signers.lengthPrefixed().lengthPrefixed()
                signed.lengthPrefixed() // the digests
                val certificate = signed.lengthPrefixed().lengthPrefixed()
                found += ByteArray(certificate.remaining()).also(certificate::get).sha256()
            }
        }
        return found
    }

    private fun ByteBuffer.lengthPrefixed(): ByteBuffer {
        val length = int
        require(length in 0..remaining()) { "Not a signature" }
        return part(length)
    }

    private fun ByteBuffer.part(length: Int): ByteBuffer {
        val part = slice().order(ByteOrder.LITTLE_ENDIAN).also { it.limit(length) }
        position(position() + length)
        return part
    }
}
