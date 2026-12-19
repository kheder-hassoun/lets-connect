package pro.devapp.walkietalkiek.engine

import pro.devapp.walkietalkiek.protocol.FloorFailure
import pro.devapp.walkietalkiek.protocol.FloorState
import pro.devapp.walkietalkiek.protocol.Identity
import pro.devapp.walkietalkiek.protocol.ProtocolInfo

/** Audio format shared by capture, codec and playback. */
object AudioFormat {
    const val SAMPLE_RATE = 16_000
    const val FRAME_MS = 20
    const val FRAME_SAMPLES = SAMPLE_RATE * FRAME_MS / 1000 // 320
}

/**
 * Platform audio. Implemented with AudioRecord/AudioTrack on Android and by fakes in tests.
 * Every frame is [AudioFormat.FRAME_SAMPLES] mono 16-bit samples.
 */
interface AudioIo {
    /** Start capturing. [sink] is called on the capture thread once per 20 ms frame. */
    fun startCapture(sink: (ShortArray) -> Unit)
    fun stopCapture()

    /**
     * Start (or keep) playing. The playback thread calls [source] once per frame; a null
     * return means the burst is over and playback should stop on its own.
     * Calling this while already playing replaces the source.
     */
    fun startPlayback(source: () -> ShortArray?)
    fun stopPlayback()
}

/** The one remote device this phase-1 engine talks to. */
data class PeerConfig(
    /** Address to dial (LAN or NetBird IP / hostname). Null = only accept inbound. */
    val host: String?,
    val port: Int = ProtocolInfo.DEFAULT_PORT,
    /** Pinned identity key. Null = trust on first use. */
    val pinnedKey: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean = other is PeerConfig &&
        host == other.host && port == other.port &&
        (pinnedKey?.contentEquals(other.pinnedKey) ?: (other.pinnedKey == null))

    override fun hashCode(): Int = (host.hashCode() * 31 + port) * 31 + (pinnedKey?.contentHashCode() ?: 0)
}

/** A phone that answered a discovery probe. Nothing about it is verified until the first connection. */
class DiscoveredPeer(
    val identityKey: ByteArray,
    val name: String,
    val host: String,
    val port: Int,
    val avatarId: Int
) {
    val keyHex: String = Identity.toHex(identityKey)
    val fingerprint: String = Identity.fingerprint(identityKey)
}

class PeerInfo(
    val identityKey: ByteArray,
    val displayName: String,
    val address: String
) {
    val fingerprint: String = Identity.fingerprint(identityKey)
    val keyHex: String = Identity.toHex(identityKey)

    override fun toString() = "PeerInfo($displayName@$address, $fingerprint)"
}

sealed interface LinkState {
    data object Stopped : LinkState

    /** Listening, with no peer to dial. */
    data class Waiting(val acceptingNewPeers: Boolean) : LinkState

    data class Connecting(val target: String, val attempt: Int) : LinkState

    data class Reconnecting(
        val target: String,
        val attempt: Int,
        val retryInMs: Long,
        val lastError: String?
    ) : LinkState

    /** We asked [peer] to open a session and are waiting for the answer. */
    data class Calling(val peer: PeerInfo) : LinkState

    /** [peer] asks to open a session; waiting for our answer. */
    data class Ringing(val peer: PeerInfo) : LinkState

    /** An open session: push-to-talk and chat work. */
    data class Connected(
        val peer: PeerInfo,
        val rttMs: Long?,
        val floor: FloorState,
        /**
         * The end-to-end encryption code of this connection (`A3F2 91C0 77DE`), identical on both phones.
         * Null until the key exchange finished, or when the other phone cannot do it (an older version);
         * chat messages are not sent or accepted without it.
         */
        val chatCode: String? = null
    ) : LinkState
}

sealed interface LinkEvent {
    data class TextReceived(val messageId: Long, val sentAtEpochMs: Long, val text: String, val from: PeerInfo) : LinkEvent
    /** The connected contact offered its audio passphrase (received end-to-end encrypted). */
    /** [peer] is asking for a session. Answer with `acceptCall` or `declineCall`. */
    data class IncomingCall(val peer: PeerInfo) : LinkEvent

    /** A call or session ended or never started. [peer] is null when nobody could be reached. */
    data class CallEnded(val peer: PeerInfo?, val outcome: CallOutcome, val detail: String = "") : LinkEvent

    data class AudioKeyReceived(val peer: PeerInfo, val passphrase: String) : LinkEvent
    data class TextDelivered(val messageId: Long) : LinkEvent
    data class TextRead(val messageId: Long) : LinkEvent
    data class FloorFailed(val reason: FloorFailure) : LinkEvent
    /** A peer key was pinned (trust on first use). The app should persist it. */
    data class PeerTrusted(val peer: PeerInfo) : LinkEvent
    /**
     * An unknown device proved its identity and tried to connect. We refused it for now; the app can
     * offer to add it as a contact, after which its next attempt succeeds.
     */
    data class ConnectionRequest(val peer: PeerInfo) : LinkEvent
    /** The connected contact told us which built-in avatar it uses. */
    data class PeerAvatar(val peer: PeerInfo, val avatarId: Int) : LinkEvent
    /** The connected contact removed us from its contacts; the app should remove it too. */
    data class RemovedByPeer(val peer: PeerInfo) : LinkEvent
    /** We refused a device (unknown or wrong identity). */
    data class PeerRejected(val address: String, val reason: String) : LinkEvent
    /** The other device refused us, e.g. it is not in pairing mode. */
    data class RejectedByPeer(val address: String, val reason: String) : LinkEvent
    data class Disconnected(val reason: String) : LinkEvent
}

/** Why a call or session ended without the user asking for it. */
enum class CallOutcome {
    /** The other phone refused. */
    DECLINED,

    /** The caller gave up before we answered. */
    MISSED,

    /** Nobody answered in time. */
    NO_ANSWER,

    /** The other phone could not be reached. */
    UNREACHABLE,

    /** The other phone is in a session with someone else. */
    BUSY,

    /** The other phone does not have us as a contact. */
    UNKNOWN_TO_PEER,

    /** The other side ended the session. */
    ENDED_BY_PEER,

    /** The connection dropped during a session. */
    LOST
}

/** State of the optional audio encryption, for the indicator in the app. */
enum class AudioSecurity {
    /** Encryption is off on this phone. */
    OFF,

    /** Encryption is on and nothing wrong has been heard. */
    ON,

    /** Audio arrived that this phone cannot read: the other side has encryption off, or a different key. */
    MISMATCH
}

data class LinkStats(
    val sentAudioPackets: Long = 0,
    val receivedAudioPackets: Long = 0,
    val droppedAudioFrames: Long = 0,
    val jitterTargetFrames: Int = 0
)
