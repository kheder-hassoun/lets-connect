package pro.devapp.walkietalkiek.protocol

object ProtocolInfo {
    const val VERSION = 1
    const val MIN_VERSION = 1
    const val DEFAULT_PORT = 47100
    const val KEY_SIZE = 32
    const val NONCE_SIZE = 32
    const val SIGNATURE_SIZE = 64
}

enum class GoodbyeReason(val code: Int) {
    NORMAL(0),
    VERSION_MISMATCH(1),
    AUTH_FAILED(2),
    UNTRUSTED_PEER(3),
    DUPLICATE_CONNECTION(4),
    PROTOCOL_ERROR(5),
    SHUTDOWN(6),
    UNKNOWN(-1);

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

enum class FloorDenyReason(val code: Int) {
    BUSY(1),
    COLLISION_LOST(2),
    NOT_CONNECTED(3),
    UNKNOWN(-1);

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/** Messages carried on the TCP control channel. See docs/protocol-v1.md §4. */
sealed class ControlMessage(val type: Int) {

    class Hello(
        val protocolVersion: Int,
        val minProtocolVersion: Int,
        val identityKey: ByteArray,
        val displayName: String,
        val nonce: ByteArray,
        val udpPort: Int,
        val audioToken: Int,
        val capabilities: Long = 0L
    ) : ControlMessage(TYPE_HELLO)

    class Auth(val signature: ByteArray) : ControlMessage(TYPE_AUTH)

    /** Sent after the sender has verified and trusted the peer. Ends the handshake. */
    data object Ready : ControlMessage(TYPE_READY)

    data class Goodbye(val reason: GoodbyeReason, val detail: String = "") : ControlMessage(TYPE_GOODBYE)

    data class Ping(val id: Int, val sentAtNanos: Long) : ControlMessage(TYPE_PING)
    data class Pong(val id: Int, val echoedNanos: Long) : ControlMessage(TYPE_PONG)

    data class FloorRequest(val burstId: Int) : ControlMessage(TYPE_FLOOR_REQUEST)
    data class FloorGrant(val burstId: Int) : ControlMessage(TYPE_FLOOR_GRANT)
    data class FloorDeny(val burstId: Int, val reason: FloorDenyReason) : ControlMessage(TYPE_FLOOR_DENY)
    data class FloorRelease(val burstId: Int) : ControlMessage(TYPE_FLOOR_RELEASE)

    data class Text(val messageId: Long, val sentAtEpochMs: Long, val text: String) : ControlMessage(TYPE_TEXT)
    data class TextAck(val messageId: Long) : ControlMessage(TYPE_TEXT_ACK)

    /** The user has seen the message (the chat was open). Older peers ignore this type. */
    data class TextRead(val messageId: Long) : ControlMessage(TYPE_TEXT_READ)

    /**
     * Tells the other phone which built-in avatar the sender uses. Sent right after connecting and
     * whenever the choice changes. The avatars are drawn by the app, so only the number travels.
     */
    class Profile(val avatarId: Int) : ControlMessage(TYPE_PROFILE)

    /**
     * The sender removed the receiver from its contacts. The receiver drops the sender too, so it
     * stops dialling. Only ever sent over an authenticated session. Older peers ignore it.
     */
    data object ContactRemoved : ControlMessage(TYPE_CONTACT_REMOVED)

    /**
     * Start of the end-to-end encrypted chat: the sender's one-off X25519 public key, signed with its
     * identity key (see [ChatCipher]). Sent right after READY. Older peers ignore it.
     */
    class KeyExchange(val ephemeralKey: ByteArray, val signature: ByteArray) : ControlMessage(TYPE_KEY_EXCHANGE)

    /** An encrypted control message: a counter and the sealed frame of the real message. */
    class Secure(val counter: Long, val sealed: ByteArray) : ControlMessage(TYPE_SECURE)

    /**
     * The sender's audio passphrase, offered so the receiver can use the same one. Only ever sent
     * inside [Secure]; a plain one is ignored.
     */
    data class AudioKeyShare(val passphrase: String) : ControlMessage(TYPE_AUDIO_KEY)

    /** The caller asks to open a session. The receiver rings and answers with accept or decline. */
    data object SessionRequest : ControlMessage(TYPE_SESSION_REQUEST)

    /** The receiver agreed: the session is open and push-to-talk and chat work. */
    data object SessionAccept : ControlMessage(TYPE_SESSION_ACCEPT)

    /** The receiver refused the request. */
    data object SessionDecline : ControlMessage(TYPE_SESSION_DECLINE)

    /** The caller withdrew a request that was not answered yet. */
    data object SessionCancel : ControlMessage(TYPE_SESSION_CANCEL)

    /** Either side closes an open session. The contact stays. */
    data object SessionEnd : ControlMessage(TYPE_SESSION_END)

    /** A type this build does not know. Receivers ignore it. */
    class Unknown(type: Int, val payload: ByteArray) : ControlMessage(type)

    companion object {
        const val TYPE_HELLO = 0x01
        const val TYPE_AUTH = 0x02
        const val TYPE_GOODBYE = 0x03
        const val TYPE_READY = 0x04
        const val TYPE_PING = 0x10
        const val TYPE_PONG = 0x11
        const val TYPE_FLOOR_REQUEST = 0x20
        const val TYPE_FLOOR_GRANT = 0x21
        const val TYPE_FLOOR_DENY = 0x22
        const val TYPE_FLOOR_RELEASE = 0x23
        const val TYPE_TEXT = 0x30
        const val TYPE_TEXT_ACK = 0x31
        const val TYPE_TEXT_READ = 0x32
        const val TYPE_CONTACT_REMOVED = 0x33
        const val TYPE_PROFILE = 0x40
        const val TYPE_SESSION_REQUEST = 0x60
        const val TYPE_SESSION_ACCEPT = 0x61
        const val TYPE_SESSION_DECLINE = 0x62
        const val TYPE_SESSION_CANCEL = 0x63
        const val TYPE_SESSION_END = 0x64
        const val TYPE_KEY_EXCHANGE = 0x50
        const val TYPE_SECURE = 0x51
        const val TYPE_AUDIO_KEY = 0x52
    }
}
