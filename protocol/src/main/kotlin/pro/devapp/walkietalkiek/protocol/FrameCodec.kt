package pro.devapp.walkietalkiek.protocol

import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_AUTH
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_FLOOR_DENY
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_FLOOR_GRANT
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_FLOOR_RELEASE
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_FLOOR_REQUEST
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_GOODBYE
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_HELLO
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_PING
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_PONG
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_READY
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_TEXT
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_TEXT_ACK
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_CONTACT_REMOVED
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_PROFILE
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_TEXT_READ
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_AUDIO_KEY
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_KEY_EXCHANGE
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_SECURE
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_SESSION_REQUEST
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_SESSION_ACCEPT
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_SESSION_DECLINE
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_SESSION_CANCEL
import pro.devapp.walkietalkiek.protocol.ControlMessage.Companion.TYPE_SESSION_END
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/**
 * Control-channel framing: `u32 length | u8 type | payload`, where length = 1 + payload size.
 */
object FrameCodec {
    const val MAX_FRAME_LENGTH = 64 * 1024

    fun encode(message: ControlMessage): ByteArray {
        val payload = encodePayload(message)
        val length = 1 + payload.size
        require(length <= MAX_FRAME_LENGTH) { "frame too large: $length" }
        return WireWriter(4 + length)
            .u32(length)
            .u8(message.type)
            .bytes(payload)
            .toByteArray()
    }

    /**
     * Reads exactly one frame. Throws [EOFException] on a clean end of stream and
     * [ProtocolException] on malformed data (the caller must then close the connection).
     */
    fun read(input: InputStream): ControlMessage {
        val data = input as? DataInputStream ?: DataInputStream(input)
        val length = data.readInt()
        if (length < 1 || length > MAX_FRAME_LENGTH) {
            throw ProtocolException("invalid frame length $length")
        }
        val frame = ByteArray(length)
        data.readFully(frame)
        return decode(frame[0].toInt() and 0xFF, frame, 1, length - 1)
    }

    fun decode(type: Int, bytes: ByteArray, offset: Int, length: Int): ControlMessage {
        val r = WireReader(bytes, offset, length)
        return when (type) {
            TYPE_HELLO -> ControlMessage.Hello(
                protocolVersion = r.u16(),
                minProtocolVersion = r.u16(),
                identityKey = r.bytes(ProtocolInfo.KEY_SIZE),
                displayName = r.str(),
                nonce = r.bytes(ProtocolInfo.NONCE_SIZE),
                udpPort = r.u16(),
                audioToken = r.u32(),
                capabilities = r.i64()
            )
            TYPE_AUTH -> ControlMessage.Auth(r.bytes(ProtocolInfo.SIGNATURE_SIZE))
            TYPE_GOODBYE -> ControlMessage.Goodbye(GoodbyeReason.of(r.u16()), r.str())
            TYPE_READY -> ControlMessage.Ready
            TYPE_PING -> ControlMessage.Ping(r.u32(), r.i64())
            TYPE_PONG -> ControlMessage.Pong(r.u32(), r.i64())
            TYPE_FLOOR_REQUEST -> ControlMessage.FloorRequest(r.u32())
            TYPE_FLOOR_GRANT -> ControlMessage.FloorGrant(r.u32())
            TYPE_FLOOR_DENY -> ControlMessage.FloorDeny(r.u32(), FloorDenyReason.of(r.u16()))
            TYPE_FLOOR_RELEASE -> ControlMessage.FloorRelease(r.u32())
            TYPE_TEXT -> ControlMessage.Text(r.i64(), r.i64(), r.str())
            TYPE_TEXT_ACK -> ControlMessage.TextAck(r.i64())
            TYPE_TEXT_READ -> ControlMessage.TextRead(r.i64())
            TYPE_CONTACT_REMOVED -> ControlMessage.ContactRemoved
            TYPE_PROFILE -> ControlMessage.Profile(r.u16())
            TYPE_KEY_EXCHANGE -> ControlMessage.KeyExchange(r.bytes(ChatCipher.KEY_SIZE), r.bytes(ProtocolInfo.SIGNATURE_SIZE))
            TYPE_SECURE -> ControlMessage.Secure(r.i64(), r.rest())
            TYPE_AUDIO_KEY -> ControlMessage.AudioKeyShare(r.str())
            TYPE_SESSION_REQUEST -> ControlMessage.SessionRequest
            TYPE_SESSION_ACCEPT -> ControlMessage.SessionAccept
            TYPE_SESSION_DECLINE -> ControlMessage.SessionDecline
            TYPE_SESSION_CANCEL -> ControlMessage.SessionCancel
            TYPE_SESSION_END -> ControlMessage.SessionEnd
            else -> ControlMessage.Unknown(type, r.rest())
        }
        // Trailing bytes are intentionally ignored: later revisions may append fields.
    }

    private fun encodePayload(m: ControlMessage): ByteArray {
        val w = WireWriter()
        when (m) {
            is ControlMessage.Hello -> w
                .u16(m.protocolVersion)
                .u16(m.minProtocolVersion)
                .bytes(m.identityKey, ProtocolInfo.KEY_SIZE)
                .str(m.displayName)
                .bytes(m.nonce, ProtocolInfo.NONCE_SIZE)
                .u16(m.udpPort)
                .u32(m.audioToken)
                .i64(m.capabilities)
            is ControlMessage.Auth -> w.bytes(m.signature, ProtocolInfo.SIGNATURE_SIZE)
            is ControlMessage.Goodbye -> w.u16(m.reason.code.coerceAtLeast(0)).str(m.detail)
            ControlMessage.Ready -> Unit
            ControlMessage.ContactRemoved -> Unit
            ControlMessage.SessionRequest, ControlMessage.SessionAccept, ControlMessage.SessionDecline,
            ControlMessage.SessionCancel, ControlMessage.SessionEnd -> Unit
            is ControlMessage.Profile -> w.u16(m.avatarId)
            is ControlMessage.Ping -> w.u32(m.id).i64(m.sentAtNanos)
            is ControlMessage.Pong -> w.u32(m.id).i64(m.echoedNanos)
            is ControlMessage.FloorRequest -> w.u32(m.burstId)
            is ControlMessage.FloorGrant -> w.u32(m.burstId)
            is ControlMessage.FloorDeny -> w.u32(m.burstId).u16(m.reason.code.coerceAtLeast(0))
            is ControlMessage.FloorRelease -> w.u32(m.burstId)
            is ControlMessage.Text -> w.i64(m.messageId).i64(m.sentAtEpochMs).str(m.text)
            is ControlMessage.TextAck -> w.i64(m.messageId)
            is ControlMessage.TextRead -> w.i64(m.messageId)
            is ControlMessage.KeyExchange -> w.bytes(m.ephemeralKey, ChatCipher.KEY_SIZE).bytes(m.signature, ProtocolInfo.SIGNATURE_SIZE)
            is ControlMessage.Secure -> w.i64(m.counter).bytes(m.sealed)
            is ControlMessage.AudioKeyShare -> w.str(m.passphrase)
            is ControlMessage.Unknown -> w.bytes(m.payload)
        }
        return w.toByteArray()
    }
}
