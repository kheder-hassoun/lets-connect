package pro.devapp.walkietalkiek.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioCipherTest {
    private val key = AudioCipher.deriveKey("correct horse battery")
    private val cipher = AudioCipher(key)
    private val plain = AudioPacket(audioToken = 7, burstId = 3, seq = 42, flags = AudioPacket.FLAG_FIRST, payload = ByteArray(60) { it.toByte() })

    @Test
    fun `round trip restores the packet`() {
        val sealed = cipher.encrypt(plain, epoch = 0x12345678)
        assertTrue(sealed.isEncrypted)
        assertFalse(sealed.payload.contentEquals(plain.payload))
        val opened = cipher.decrypt(AudioPacket.decode(sealed.encode())!!)!!
        assertArrayEquals(plain.payload, opened.payload)
        assertFalse(opened.isEncrypted)
        assertTrue(opened.isFirst)
        assertEquals(42, opened.seq)
    }

    @Test
    fun `wrong key cannot decrypt`() {
        val sealed = cipher.encrypt(plain, 1)
        assertNull(AudioCipher(AudioCipher.deriveKey("another passphrase")).decrypt(sealed))
    }

    @Test
    fun `tampered payload or header is rejected`() {
        val sealed = cipher.encrypt(plain, 1)
        val badPayload = AudioPacket(sealed.audioToken, sealed.burstId, sealed.seq, sealed.flags, sealed.payload.copyOf().also { it[10] = (it[10] + 1).toByte() })
        assertNull(cipher.decrypt(badPayload))
        val badSeq = AudioPacket(sealed.audioToken, sealed.burstId, sealed.seq + 1, sealed.flags, sealed.payload)
        assertNull(cipher.decrypt(badSeq))
    }

    @Test
    fun `plain packets are not accepted as encrypted`() {
        assertNull(cipher.decrypt(plain))
    }

    @Test
    fun `same packet with a different epoch gives different ciphertext`() {
        assertNotEquals(
            cipher.encrypt(plain, 1).payload.toList(),
            cipher.encrypt(plain, 2).payload.toList()
        )
    }

    @Test
    fun `check code matches for equal passphrases only`() {
        assertEquals(AudioCipher.checkCode(key), AudioCipher.checkCode(AudioCipher.deriveKey("  correct horse battery ")))
        assertNotEquals(AudioCipher.checkCode(key), AudioCipher.checkCode(AudioCipher.deriveKey("correct horse batterz")))
        assertEquals(4, AudioCipher.checkCode(key).length)
    }

    @Test
    fun `generated passphrase is long enough and well formed`() {
        val p = AudioCipher.generatePassphrase()
        assertEquals(24, p.length)
        assertTrue(p.matches(Regex("([A-Z2-9]{4}-){4}[A-Z2-9]{4}")))
    }
}
