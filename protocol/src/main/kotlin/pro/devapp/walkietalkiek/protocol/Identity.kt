package pro.devapp.walkietalkiek.protocol

import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * A device's long-term Ed25519 identity. The 32-byte public key is the device id.
 * Uses BouncyCastle's lightweight API so it runs on Android API 24+.
 */
class Identity private constructor(private val privateKey: Ed25519PrivateKeyParameters) {

    val publicKey: ByteArray = privateKey.generatePublicKey().encoded

    /** 32-byte private seed, for persisting the identity. Keep it secret. */
    fun exportSeed(): ByteArray = privateKey.encoded

    fun sign(message: ByteArray): ByteArray = Ed25519Signer().run {
        init(true, privateKey)
        update(message, 0, message.size)
        generateSignature()
    }

    companion object {
        fun generate(random: SecureRandom = SecureRandom()): Identity =
            Identity(Ed25519PrivateKeyParameters(random))

        fun fromSeed(seed: ByteArray): Identity {
            require(seed.size == Ed25519PrivateKeyParameters.KEY_SIZE) { "seed must be 32 bytes" }
            return Identity(Ed25519PrivateKeyParameters(seed, 0))
        }

        fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
            if (publicKey.size != ProtocolInfo.KEY_SIZE || signature.size != ProtocolInfo.SIGNATURE_SIZE) {
                return false
            }
            return try {
                Ed25519Signer().run {
                    init(false, Ed25519PublicKeyParameters(publicKey, 0))
                    update(message, 0, message.size)
                    verifySignature(signature)
                }
            } catch (e: IllegalArgumentException) {
                false
            }
        }

        /** Human-comparable fingerprint, e.g. `3f2a 91c0 77de 0b1e 55aa`. */
        fun fingerprint(publicKey: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(publicKey)
            return digest.take(10)
                .joinToString("") { "%02x".format(it) }
                .chunked(4)
                .joinToString(" ")
        }

        /** Lexicographic unsigned comparison used for every tie-break in the protocol. */
        fun compareKeys(a: ByteArray, b: ByteArray): Int {
            for (i in 0 until minOf(a.size, b.size)) {
                val diff = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
                if (diff != 0) return diff
            }
            return a.size - b.size
        }

        fun toHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

        fun fromHex(hex: String): ByteArray {
            require(hex.length % 2 == 0) { "odd hex length" }
            return ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }
    }
}

/** Builds the transcript each side signs during the handshake (docs/protocol-v1.md §5). */
object HandshakeTranscript {
    private val CONTEXT = "LCv1-auth".toByteArray(Charsets.US_ASCII)

    fun build(
        ownNonce: ByteArray,
        peerNonce: ByteArray,
        ownKey: ByteArray,
        peerKey: ByteArray
    ): ByteArray = WireWriter(CONTEXT.size + 128)
        .bytes(CONTEXT)
        .bytes(ownNonce)
        .bytes(peerNonce)
        .bytes(ownKey)
        .bytes(peerKey)
        .toByteArray()
}
