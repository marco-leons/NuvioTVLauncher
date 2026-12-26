package com.nuvio.tv.core.tvremote

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/**
 * The little of protocol buffers that Google's TV remote speaks ([AndroidTvRemote]): numbers and nested fields. A
 * message on the wire is its length and then its fields.
 */
internal class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun number(field: Int, value: Int) = apply { tag(field, 0); varint(value.toLong()) }
    fun bytes(field: Int, value: ByteArray) = apply { tag(field, 2); varint(value.size.toLong()); out.write(value) }
    fun text(field: Int, value: String) = bytes(field, value.encodeToByteArray())
    fun message(field: Int, fields: ProtoWriter.() -> Unit) = bytes(field, ProtoWriter().apply(fields).toByteArray())

    fun toByteArray(): ByteArray = out.toByteArray()

    /** The message with its length in front, ready to send. */
    fun framed(): ByteArray {
        val content = toByteArray()
        return ProtoWriter().apply { varint(content.size.toLong()); out.write(content) }.toByteArray()
    }

    private fun tag(field: Int, type: Int) = varint((field.toLong() shl 3) or type.toLong())

    private fun varint(value: Long) {
        var rest = value
        while (rest and 0x7FL.inv() != 0L) {
            out.write(((rest and 0x7F) or 0x80).toInt())
            rest = rest ushr 7
        }
        out.write(rest.toInt())
    }
}

/** A message that came in: its fields by number, the last one where a field comes more than once. */
internal class ProtoMessage(content: ByteArray) {
    private val numbers = HashMap<Int, Long>()
    private val blocks = HashMap<Int, ByteArray>()

    init {
        val input = content.inputStream()
        while (input.available() > 0) {
            val tag = input.varint()
            val field = (tag ushr 3).toInt()
            when ((tag and 7).toInt()) {
                0 -> numbers[field] = input.varint()
                1 -> input.exactly(8)
                2 -> blocks[field] = input.exactly(input.varint().toInt())
                5 -> input.exactly(4)
                else -> throw IOException("Not a message")
            }
        }
    }

    operator fun contains(field: Int) = field in numbers || field in blocks
    fun number(field: Int): Int = numbers[field]?.toInt() ?: 0
    fun text(field: Int): String = blocks[field]?.decodeToString().orEmpty()
    fun message(field: Int): ProtoMessage? = blocks[field]?.let(::ProtoMessage)

    companion object {
        private const val LARGEST = 1024 * 1024

        /** The next message on [input]; blocking. */
        fun read(input: InputStream): ProtoMessage {
            val size = input.varint()
            if (size !in 0..LARGEST) throw IOException("A message of $size bytes")
            return ProtoMessage(input.exactly(size.toInt()))
        }

        private fun InputStream.varint(): Long {
            var value = 0L
            for (shift in 0 until 64 step 7) {
                val next = read()
                if (next < 0) throw EOFException()
                value = value or ((next and 0x7F).toLong() shl shift)
                if (next and 0x80 == 0) return value
            }
            throw IOException("Not a number")
        }

        private fun InputStream.exactly(size: Int): ByteArray {
            if (size !in 0..LARGEST) throw IOException("A field of $size bytes")
            val bytes = ByteArray(size)
            var done = 0
            while (done < size) {
                val read = read(bytes, done, size - done)
                if (read < 0) throw EOFException()
                done += read
            }
            return bytes
        }
    }
}
