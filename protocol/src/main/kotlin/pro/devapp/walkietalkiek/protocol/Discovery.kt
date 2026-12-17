package pro.devapp.walkietalkiek.protocol

/**
 * Friend discovery: one tiny UDP datagram asks "who is there?", and every phone that is
 * discoverable answers with its name, avatar and identity key. See docs/protocol-v1.md.
 *
 * Both datagrams travel on the audio UDP port, told apart from audio by their own magic number.
 * Nothing here is trusted: a reply only suggests a contact. The identity key in it is checked
 * by the normal handshake the first time the two phones connect, so a forged reply can at most
 * produce a contact that never connects.
 */
object Discovery {
    const val MAGIC = 0x4C44
    const val VERSION = 1
    const val TYPE_PROBE = 1
    const val TYPE_REPLY = 2

    /** Longest name carried; longer ones are cut. Keeps a reply far below one datagram. */
    const val MAX_NAME_BYTES = 64

    sealed interface Message
    class Probe(val nonce: Int) : Message
    class Reply(
        val nonce: Int,
        val avatarId: Int,
        val tcpPort: Int,
        val key: ByteArray,
        val name: String
    ) : Message

    fun encodeProbe(nonce: Int): ByteArray =
        WireWriter(8).u16(MAGIC).u8(VERSION).u8(TYPE_PROBE).u32(nonce).toByteArray()

    fun encodeReply(nonce: Int, avatarId: Int, tcpPort: Int, key: ByteArray, name: String): ByteArray {
        val nameBytes = cut(name).toByteArray(Charsets.UTF_8)
        return WireWriter(48 + nameBytes.size)
            .u16(MAGIC).u8(VERSION).u8(TYPE_REPLY)
            .u32(nonce)
            .u16(avatarId)
            .u16(tcpPort)
            .bytes(key, ProtocolInfo.KEY_SIZE)
            .u16(nameBytes.size)
            .bytes(nameBytes)
            .toByteArray()
    }

    /** Returns null for anything that is not a well-formed discovery datagram (audio, junk, other versions). */
    fun decode(bytes: ByteArray, length: Int = bytes.size): Message? {
        if (length < 8 || length > bytes.size) return null
        return try {
            val r = WireReader(bytes, 0, length)
            if (r.u16() != MAGIC || r.u8() != VERSION) return null
            when (r.u8()) {
                TYPE_PROBE -> Probe(r.u32())
                TYPE_REPLY -> {
                    val nonce = r.u32()
                    val avatar = r.u16()
                    val port = r.u16()
                    val key = r.bytes(ProtocolInfo.KEY_SIZE)
                    val nameLength = r.u16()
                    if (nameLength > MAX_NAME_BYTES) return null
                    Reply(nonce, avatar, port, key, String(r.bytes(nameLength), Charsets.UTF_8))
                }
                else -> null
            }
        } catch (e: ProtocolException) {
            null
        }
    }

    /** Cuts [name] to [MAX_NAME_BYTES] without splitting a character. */
    private fun cut(name: String): String {
        var out = name
        while (out.toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES) out = out.dropLast(1)
        return out
    }
}
