package pro.devapp.walkietalkiek.protocol

import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import java.security.MessageDigest
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Optional encryption of the audio payload with a pre-shared passphrase. See docs/protocol-v1.md §9.
 *
 * Wire format of an encrypted datagram: the normal 17-byte header with [AudioPacket.FLAG_ENCRYPTED]
 * set, then `epoch (4) | ciphertext | tag (16)`. The header stays readable (receivers need the
 * burst and sequence numbers) but is bound into the tag as associated data, so changing it
 * makes the packet fail authentication.
 *
 * The 96-bit nonce is `epoch | burstId | seq`. The sequence number is unique within a burst and
 * the burst id within a run, but burst ids restart when the app restarts; the random per-burst
 * [epoch] keeps a (key, nonce) pair from ever repeating across runs.
 */
class AudioCipher(private val key: ByteArray) {

    init {
        require(key.size == KEY_SIZE) { "audio key must be $KEY_SIZE bytes" }
    }

    /** Encrypts [packet]'s payload. [epoch] must be random and fixed for one burst. */
    fun encrypt(packet: AudioPacket, epoch: Int): AudioPacket {
        val flags = packet.flags or AudioPacket.FLAG_ENCRYPTED
        val plainHeader = AudioPacket(packet.audioToken, packet.burstId, packet.seq, flags, ByteArray(0))
        val sealed = run(true, nonce(epoch, packet.burstId, packet.seq), plainHeader.header(), packet.payload)
        val payload = WireWriter(4 + sealed.size).u32(epoch).bytes(sealed).toByteArray()
        return AudioPacket(packet.audioToken, packet.burstId, packet.seq, flags, payload)
    }

    /** The decrypted packet (flag cleared), or null when the key is wrong or the packet was altered. */
    fun decrypt(packet: AudioPacket): AudioPacket? {
        if (!packet.isEncrypted || packet.payload.size < 4 + TAG_SIZE) return null
        val r = WireReader(packet.payload, 0, packet.payload.size)
        val epoch = r.u32()
        val sealed = r.rest()
        val clear = try {
            run(false, nonce(epoch, packet.burstId, packet.seq), packet.header(), sealed)
        } catch (e: InvalidCipherTextException) {
            return null
        }
        return AudioPacket(packet.audioToken, packet.burstId, packet.seq, packet.flags and AudioPacket.FLAG_ENCRYPTED.inv(), clear)
    }

    private fun run(encrypt: Boolean, nonce: ByteArray, aad: ByteArray, input: ByteArray): ByteArray {
        val cipher = ChaCha20Poly1305()
        cipher.init(encrypt, ParametersWithIV(KeyParameter(key), nonce))
        cipher.processAADBytes(aad, 0, aad.size)
        val out = ByteArray(cipher.getOutputSize(input.size))
        var n = cipher.processBytes(input, 0, input.size, out, 0)
        n += cipher.doFinal(out, n)
        return if (n == out.size) out else out.copyOf(n)
    }

    private fun nonce(epoch: Int, burstId: Int, seq: Int) =
        WireWriter(NONCE_SIZE).u32(epoch).u32(burstId).u32(seq).toByteArray()

    companion object {
        const val KEY_SIZE = 32
        const val TAG_SIZE = 16
        const val NONCE_SIZE = 12
        const val MIN_PASSPHRASE = 8

        private const val PBKDF2_ITERATIONS = 120_000
        private val SALT = "LetsConnect-audio-v1".toByteArray(Charsets.UTF_8)
        private val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray() // no 0/O/1/I

        /** Stretches a passphrase into the 256-bit key. Slow on purpose (about 0.1-0.3 s on a phone). */
        fun deriveKey(passphrase: String): ByteArray {
            val spec = PBEKeySpec(passphrase.trim().toCharArray(), SALT, PBKDF2_ITERATIONS, KEY_SIZE * 8)
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        }

        /**
         * Four hex characters both owners can read out to confirm they typed the same passphrase.
         * Derived from the key with a different label, so it reveals nothing useful about it.
         */
        fun checkCode(key: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").apply {
                update("LCv1-check".toByteArray(Charsets.US_ASCII))
                update(key)
            }.digest()
            return Identity.toHex(digest.copyOf(2)).uppercase()
        }

        /** A strong random passphrase like `K7QF-2MXD-9RTA-HJ4N-W8PC` (100 bits). */
        fun generatePassphrase(random: java.security.SecureRandom = java.security.SecureRandom()): String =
            (0 until 20).map { ALPHABET[random.nextInt(ALPHABET.size)] }
                .chunked(4).joinToString("-") { it.joinToString("") }
    }
}
