package pro.devapp.walkietalkiek.protocol

import java.io.ByteArrayOutputStream
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/** Thrown for any malformed input. A connection that sees one must be closed. */
class ProtocolException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Big-endian writer for message payloads (see docs/protocol-v1.md §4). */
class WireWriter(initialCapacity: Int = 64) {
    private val out = ByteArrayOutputStream(initialCapacity)

    fun u8(value: Int) = apply {
        require(value in 0..0xFF) { "u8 out of range: $value" }
        out.write(value)
    }

    fun u16(value: Int) = apply {
        require(value in 0..0xFFFF) { "u16 out of range: $value" }
        out.write(value ushr 8)
        out.write(value and 0xFF)
    }

    /** Writes the low 32 bits of [value] (callers use Int as an unsigned u32 carrier). */
    fun u32(value: Int) = apply {
        out.write(value ushr 24 and 0xFF)
        out.write(value ushr 16 and 0xFF)
        out.write(value ushr 8 and 0xFF)
        out.write(value and 0xFF)
    }

    fun i64(value: Long) = apply {
        for (shift in 56 downTo 0 step 8) out.write((value ushr shift and 0xFF).toInt())
    }

    fun bytes(value: ByteArray, expectedSize: Int? = null) = apply {
        if (expectedSize != null) {
            require(value.size == expectedSize) { "expected $expectedSize bytes, got ${value.size}" }
        }
        out.write(value)
    }

    fun str(value: String) = apply {
        val encoded = value.toByteArray(Charsets.UTF_8)
        require(encoded.size <= 0xFFFF) { "string too long: ${encoded.size} bytes" }
        u16(encoded.size)
        out.write(encoded)
    }

    fun toByteArray(): ByteArray = out.toByteArray()
}

/** Big-endian reader. Every read failure surfaces as [ProtocolException]. */
class WireReader(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset) {
    private val buffer = ByteBuffer.wrap(bytes, offset, length)

    val remaining: Int get() = buffer.remaining()

    fun u8(): Int = guard { buffer.get().toInt() and 0xFF }
    fun u16(): Int = guard { buffer.short.toInt() and 0xFFFF }
    fun u32(): Int = guard { buffer.int }
    fun i64(): Long = guard { buffer.long }

    fun bytes(size: Int): ByteArray = guard {
        if (size < 0 || size > buffer.remaining()) throw BufferUnderflowException()
        ByteArray(size).also { buffer.get(it) }
    }

    fun str(): String = String(bytes(u16()), Charsets.UTF_8)

    fun rest(): ByteArray = bytes(buffer.remaining())

    private inline fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: BufferUnderflowException) {
        throw ProtocolException("truncated payload", e)
    }
}
