package pro.devapp.walkietalkiek.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pro.devapp.walkietalkiek.protocol.ControlMessage
import pro.devapp.walkietalkiek.protocol.FrameCodec
import pro.devapp.walkietalkiek.protocol.GoodbyeReason
import pro.devapp.walkietalkiek.protocol.HandshakeTranscript
import pro.devapp.walkietalkiek.protocol.Identity
import pro.devapp.walkietalkiek.protocol.ProtocolInfo
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.security.SecureRandom

/** [remote] = the peer ended the handshake (GOODBYE); otherwise we did. */
internal class HandshakeException(
    val reason: GoodbyeReason,
    message: String,
    val remote: Boolean,
    /** Set when we refused an authenticated but unknown peer: who it is, so the app can offer to accept it. */
    val peerKey: ByteArray? = null,
    val peerName: String? = null
) : IOException(message)

internal class Handshake(
    val peerKey: ByteArray,
    val peerName: String,
    val peerUdpPort: Int,
    val peerAudioToken: Int,
    val version: Int,
    val input: DataInputStream,
    val output: OutputStream
)

/**
 * Runs the symmetric HELLO / AUTH / READY exchange (docs/protocol-v1.md §5) on a blocking
 * socket. [isTrusted] decides, after the peer proved its key, whether we accept it.
 * Throws [HandshakeException] or [IOException]; the caller closes the socket.
 */
internal fun performHandshake(
    socket: TcpStream,
    identity: Identity,
    displayName: String,
    udpPort: Int,
    localAudioToken: Int,
    timeoutMs: Int,
    random: SecureRandom,
    isTrusted: (peerKey: ByteArray) -> Boolean
): Handshake {
    socket.setReadTimeout(timeoutMs)
    val input = DataInputStream(BufferedInputStream(socket.input))
    val output = BufferedOutputStream(socket.output)
    val nonce = ByteArray(ProtocolInfo.NONCE_SIZE).also(random::nextBytes)

    fun send(message: ControlMessage) {
        output.write(FrameCodec.encode(message))
        output.flush()
    }

    fun fail(reason: GoodbyeReason, detail: String): Nothing {
        runCatching { send(ControlMessage.Goodbye(reason, detail)) }
        throw HandshakeException(reason, detail, remote = false)
    }

    fun receive(): ControlMessage {
        val message = FrameCodec.read(input)
        if (message is ControlMessage.Goodbye) {
            throw HandshakeException(message.reason, "peer closed: ${message.reason} ${message.detail}", remote = true)
        }
        return message
    }

    send(
        ControlMessage.Hello(
            protocolVersion = ProtocolInfo.VERSION,
            minProtocolVersion = ProtocolInfo.MIN_VERSION,
            identityKey = identity.publicKey,
            displayName = displayName,
            nonce = nonce,
            udpPort = udpPort,
            audioToken = localAudioToken
        )
    )
    val hello = receive() as? ControlMessage.Hello
        ?: fail(GoodbyeReason.PROTOCOL_ERROR, "expected HELLO")
    val version = minOf(ProtocolInfo.VERSION, hello.protocolVersion)
    if (version < ProtocolInfo.MIN_VERSION || version < hello.minProtocolVersion) {
        fail(GoodbyeReason.VERSION_MISMATCH, "local ${ProtocolInfo.VERSION}, peer ${hello.protocolVersion}")
    }
    if (hello.identityKey.contentEquals(identity.publicKey)) {
        fail(GoodbyeReason.PROTOCOL_ERROR, "connected to self")
    }

    val transcript = HandshakeTranscript.build(nonce, hello.nonce, identity.publicKey, hello.identityKey)
    send(ControlMessage.Auth(identity.sign(transcript)))

    val auth = receive() as? ControlMessage.Auth
        ?: fail(GoodbyeReason.PROTOCOL_ERROR, "expected AUTH")
    val peerTranscript = HandshakeTranscript.build(hello.nonce, nonce, hello.identityKey, identity.publicKey)
    if (!Identity.verify(hello.identityKey, peerTranscript, auth.signature)) {
        fail(GoodbyeReason.AUTH_FAILED, "bad signature")
    }
    if (!isTrusted(hello.identityKey)) {
        // The peer proved its key, so the app can show "X wants to connect" and let the user accept.
        runCatching { send(ControlMessage.Goodbye(GoodbyeReason.UNTRUSTED_PEER, "identity ${Identity.fingerprint(hello.identityKey)} is not trusted")) }
        throw HandshakeException(
            GoodbyeReason.UNTRUSTED_PEER,
            "identity ${Identity.fingerprint(hello.identityKey)} is not trusted",
            remote = false,
            peerKey = hello.identityKey,
            peerName = hello.displayName.take(64)
        )
    }
    send(ControlMessage.Ready)
    if (receive() !is ControlMessage.Ready) {
        fail(GoodbyeReason.PROTOCOL_ERROR, "expected READY")
    }
    socket.setReadTimeout(0) // liveness is handled by PING/PONG from here on
    return Handshake(
        peerKey = hello.identityKey,
        peerName = hello.displayName.take(64),
        peerUdpPort = hello.udpPort,
        peerAudioToken = hello.audioToken,
        version = version,
        input = input,
        output = output
    )
}

/**
 * An authenticated control connection: one reader and one writer coroutine.
 * [closed] completes (with the cause, or null) exactly once.
 */
internal class Connection(
    private val socket: TcpStream,
    val handshake: Handshake,
    val dialedByLocal: Boolean,
    val openedAtMs: Long,
    private val ioScope: CoroutineScope,
    /** Token the peer must put on audio it sends to us. */
    val localAudioToken: Int
) {
    val remoteHost: String = socket.remoteHost
    val closed = CompletableDeferred<Throwable?>()

    @Volatile
    var lastReceivedMs: Long = openedAtMs

    private val outbox = Channel<ControlMessage>(capacity = OUTBOX_CAPACITY)

    fun start(clock: () -> Long, onMessage: (Connection, ControlMessage) -> Unit) {
        ioScope.launch {
            try {
                while (true) {
                    val message = FrameCodec.read(handshake.input)
                    lastReceivedMs = clock()
                    onMessage(this@Connection, message)
                    if (message is ControlMessage.Goodbye) break
                }
                finish(null)
            } catch (e: Throwable) {
                finish(e)
            }
        }
        ioScope.launch {
            try {
                for (message in outbox) {
                    handshake.output.write(FrameCodec.encode(message))
                    if (outbox.isEmpty) handshake.output.flush()
                }
                handshake.output.flush()
            } catch (e: Throwable) {
                finish(e)
                return@launch
            }
            finish(null)
        }
    }

    /** Queues a message. Returns false if the connection is closing or hopelessly backed up. */
    fun send(message: ControlMessage): Boolean {
        val result = outbox.trySend(message)
        if (result.isFailure && !result.isClosed) {
            finish(IOException("control outbox overflow"))
        }
        return result.isSuccess
    }

    /** For a connection that was never started: says GOODBYE straight away (best effort) and closes the socket. */
    fun refuse(reason: GoodbyeReason, detail: String = "") {
        runCatching {
            handshake.output.write(FrameCodec.encode(ControlMessage.Goodbye(reason, detail)))
            handshake.output.flush()
        }
        finish(null)
    }

    /** Sends GOODBYE (best effort) and closes. */
    fun close(reason: GoodbyeReason, detail: String = "") {
        outbox.trySend(ControlMessage.Goodbye(reason, detail))
        outbox.close()
        ioScope.launch {
            withTimeoutOrNull(GOODBYE_FLUSH_MS) { closed.await() }
            finish(null)
        }
    }

    private fun finish(cause: Throwable?) {
        outbox.close()
        runCatching { socket.close() }
        closed.complete(cause)
    }

    private companion object {
        const val OUTBOX_CAPACITY = 512
        const val GOODBYE_FLUSH_MS = 1_000L
    }
}
