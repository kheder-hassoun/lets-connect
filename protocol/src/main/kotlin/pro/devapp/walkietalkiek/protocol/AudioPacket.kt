package pro.devapp.walkietalkiek.protocol

/**
 * One UDP audio datagram carrying a single 20 ms Opus frame. See docs/protocol-v1.md §9.
 */
class AudioPacket(
    val audioToken: Int,
    val burstId: Int,
    val seq: Int,
    val flags: Int,
    val payload: ByteArray
) {
    val isFirst: Boolean get() = flags and FLAG_FIRST != 0
    val isLast: Boolean get() = flags and FLAG_LAST != 0
    val isEncrypted: Boolean get() = flags and FLAG_ENCRYPTED != 0

    /** The 17 header bytes: authenticated (but not hidden) when the payload is encrypted. */
    fun header(): ByteArray = encode().copyOf(HEADER_SIZE)

    fun encode(): ByteArray = WireWriter(HEADER_SIZE + payload.size)
        .u16(MAGIC)
        .u8(VERSION)
        .u8(TYPE_OPUS)
        .u32(audioToken)
        .u32(burstId)
        .u32(seq)
        .u8(flags)
        .bytes(payload)
        .toByteArray()

    companion object {
        const val MAGIC = 0x4C43
        const val VERSION = 1
        const val TYPE_OPUS = 1
        const val HEADER_SIZE = 17
        const val FLAG_FIRST = 0x01
        const val FLAG_LAST = 0x02

        /** The payload is `epoch(4) | ChaCha20-Poly1305 ciphertext+tag`. See [AudioCipher]. */
        const val FLAG_ENCRYPTED = 0x04
        const val MAX_DATAGRAM = 1200

        /** Returns null for anything that is not a well-formed v1 Opus datagram. */
        fun decode(bytes: ByteArray, length: Int = bytes.size): AudioPacket? {
            if (length < HEADER_SIZE || length > bytes.size) return null
            return try {
                val r = WireReader(bytes, 0, length)
                if (r.u16() != MAGIC) return null
                if (r.u8() != VERSION) return null
                if (r.u8() != TYPE_OPUS) return null
                AudioPacket(
                    audioToken = r.u32(),
                    burstId = r.u32(),
                    seq = r.u32(),
                    flags = r.u8(),
                    payload = r.rest()
                )
            } catch (e: ProtocolException) {
                null
            }
        }
    }
}
