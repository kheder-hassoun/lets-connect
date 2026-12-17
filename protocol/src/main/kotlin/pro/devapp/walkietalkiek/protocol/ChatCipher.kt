package pro.devapp.walkietalkiek.protocol

import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * End-to-end encryption of chat messages (and the audio key offer) on the control connection.
 * See docs/protocol-v1.md, "End-to-end encrypted chat".
 *
 * Each connection both phones make a fresh X25519 key pair and send the public half, signed with
 * their long-term identity key ([ControlMessage.KeyExchange]). The shared secret is hashed with
 * both identities and both public keys into one key per direction and a short [code]. Because the
 * key pairs are thrown away with the connection, past messages stay safe if a phone is later lost.
 *
 * Messages are sealed with ChaCha20-Poly1305. The nonce is a per-direction counter, and a receiver
 * accepts only counters higher than the last one it saw, so nothing can be replayed or reordered.
 */
class ChatCipher private constructor(
    private val sendKey: ByteArray,
    private val receiveKey: ByteArray,
    /** Six bytes of the key schedule, shown as `A3F2 91C0 77DE`. Identical on both phones. */
    val code: String
) {
    private var sendCounter = 0L
    private var lastReceived = -1L
    private val lock = Any()

    /** Seals [message]; the result is what travels. */
    fun seal(message: ControlMessage): ControlMessage.Secure = synchronized(lock) {
        val counter = sendCounter++
        ControlMessage.Secure(counter, run(true, sendKey, counter, FrameCodec.encode(message)))
    }

    /** The inner message, or null if it does not authenticate, repeats an old counter, or is malformed. */
    fun open(secure: ControlMessage.Secure): ControlMessage? = synchronized(lock) {
        if (secure.counter <= lastReceived || secure.counter < 0) return null
        val clear = try {
            run(false, receiveKey, secure.counter, secure.sealed)
        } catch (e: InvalidCipherTextException) {
            return null
        } catch (e: RuntimeException) {
            return null
        }
        val inner = try {
            FrameCodec.read(ByteArrayInputStream(clear))
        } catch (e: Exception) {
            return null
        }
        // Nesting is not allowed: an inner envelope would be a way to smuggle unauthenticated state.
        if (inner is ControlMessage.Secure || inner is ControlMessage.KeyExchange) return null
        lastReceived = secure.counter
        inner
    }

    private fun run(encrypt: Boolean, key: ByteArray, counter: Long, input: ByteArray): ByteArray {
        val cipher = ChaCha20Poly1305()
        cipher.init(encrypt, ParametersWithIV(KeyParameter(key), nonce(counter)))
        cipher.processAADBytes(AAD, 0, AAD.size)
        val out = ByteArray(cipher.getOutputSize(input.size))
        var n = cipher.processBytes(input, 0, input.size, out, 0)
        n += cipher.doFinal(out, n)
        return if (n == out.size) out else out.copyOf(n)
    }

    private fun nonce(counter: Long) = WireWriter(NONCE_SIZE).u32(0).i64(counter).toByteArray()

    /** A fresh key pair for one connection. */
    class Ephemeral private constructor(private val privateKey: X25519PrivateKeyParameters) {
        val publicKey: ByteArray = privateKey.generatePublicKey().encoded

        /** The [ControlMessage.KeyExchange] to send to the peer. */
        fun offer(identity: Identity, peerIdentityKey: ByteArray): ControlMessage.KeyExchange =
            ControlMessage.KeyExchange(publicKey, identity.sign(signedBytes(identity.publicKey, peerIdentityKey, publicKey)))

        /**
         * Completes the exchange with the peer's [ControlMessage.KeyExchange]. Null when the signature
         * is not from [peerIdentityKey] or the key is unusable; the caller then keeps chat disabled.
         */
        fun complete(identity: Identity, peerIdentityKey: ByteArray, theirs: ControlMessage.KeyExchange): ChatCipher? {
            return try {
                if (!Identity.verify(peerIdentityKey, signedBytes(peerIdentityKey, identity.publicKey, theirs.ephemeralKey), theirs.signature)) {
                    return null
                }
                val shared = ByteArray(KEY_SIZE)
                privateKey.generateSecret(X25519PublicKeyParameters(theirs.ephemeralKey, 0), shared, 0)
                if (shared.all { it == 0.toByte() }) return null // a low-order point: no secret at all
                derive(shared, identity.publicKey, peerIdentityKey, publicKey, theirs.ephemeralKey)
            } catch (e: Exception) {
                null
            }
        }

        companion object {
            fun generate(random: SecureRandom = SecureRandom()) = Ephemeral(X25519PrivateKeyParameters(random))
        }
    }

    companion object {
        const val KEY_SIZE = 32
        private const val NONCE_SIZE = 12
        private val CONTEXT = "LCv1-e2e".toByteArray(Charsets.US_ASCII)
        private val AAD = "LCv1-msg".toByteArray(Charsets.US_ASCII)

        /** What each side signs: who is talking to whom, and the key being offered. */
        private fun signedBytes(ownIdentity: ByteArray, peerIdentity: ByteArray, ephemeral: ByteArray): ByteArray =
            WireWriter(CONTEXT.size + 96).bytes(CONTEXT).bytes(ownIdentity).bytes(peerIdentity).bytes(ephemeral).toByteArray()

        private fun derive(shared: ByteArray, ownId: ByteArray, peerId: ByteArray, ownEph: ByteArray, peerEph: ByteArray): ChatCipher {
            // Both phones order everything by identity key, so they hash exactly the same bytes.
            val ownIsLow = Identity.compareKeys(ownId, peerId) < 0
            val lowId = if (ownIsLow) ownId else peerId
            val highId = if (ownIsLow) peerId else ownId
            val lowEph = if (ownIsLow) ownEph else peerEph
            val highEph = if (ownIsLow) peerEph else ownEph
            fun hash(label: String): ByteArray = MessageDigest.getInstance("SHA-256").run {
                update(CONTEXT)
                update(label.toByteArray(Charsets.US_ASCII))
                update(shared)
                update(lowId); update(highId); update(lowEph); update(highEph)
                digest()
            }
            val lowToHigh = hash("key-low-to-high")
            val highToLow = hash("key-high-to-low")
            val code = Identity.toHex(hash("code").copyOf(6)).uppercase().chunked(4).joinToString(" ")
            return if (ownIsLow) ChatCipher(lowToHigh, highToLow, code) else ChatCipher(highToLow, lowToHigh, code)
        }
    }
}
