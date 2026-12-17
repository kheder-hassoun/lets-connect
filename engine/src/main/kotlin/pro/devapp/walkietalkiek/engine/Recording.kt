package pro.devapp.walkietalkiek.engine

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * One finished push-to-talk burst, as the engine saw it.
 *
 * [frames] are the Opus frames in order (20 ms each; an empty array is a frame that was lost and
 * is concealed when played). It is null when recording is off or the audio could not be read.
 */
class RecordedBurst(
    val outgoing: Boolean,
    /** Hex of the other device's identity key. */
    val peerKey: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val frames: List<ByteArray>?
) {
    val durationMs: Long get() = (endedAtMs - startedAtMs).coerceAtLeast(frames?.let { it.size.toLong() * AudioFormat.FRAME_MS } ?: 0L)
}

/**
 * The on-disk form of a recorded burst: `"LCR1"`, then per frame `u16 length | bytes`.
 * Opus at the call bitrate is about 2.5 KB per second of speech.
 */
object RecordingFormat {
    private val MAGIC = byteArrayOf('L'.code.toByte(), 'C'.code.toByte(), 'R'.code.toByte(), '1'.code.toByte())
    const val MAX_FRAME_BYTES = 1000

    fun write(out: OutputStream, frames: List<ByteArray>) {
        val data = DataOutputStream(out)
        data.write(MAGIC)
        for (frame in frames) {
            require(frame.size <= MAX_FRAME_BYTES) { "frame too large" }
            data.writeShort(frame.size)
            data.write(frame)
        }
        data.flush()
    }

    /** Frames of a recording, or null if the file is not one (or is damaged before the first frame). */
    fun read(input: InputStream): List<ByteArray>? {
        val data = DataInputStream(input)
        val magic = ByteArray(MAGIC.size)
        try {
            data.readFully(magic)
        } catch (_: java.io.EOFException) {
            return null
        }
        if (!magic.contentEquals(MAGIC)) return null
        val frames = ArrayList<ByteArray>()
        while (true) {
            val size = try {
                data.readUnsignedShort()
            } catch (_: java.io.EOFException) {
                break
            }
            if (size > MAX_FRAME_BYTES) break
            val frame = ByteArray(size)
            try {
                data.readFully(frame)
            } catch (_: java.io.EOFException) {
                break // a cut-off last frame is dropped, the rest still plays
            }
            frames += frame
        }
        return frames
    }
}
