package pro.devapp.walkietalkiek.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentityTest {

    @Test
    fun `signature verifies with the right key only`() {
        val alice = Identity.generate()
        val bob = Identity.generate()
        val message = "hello".toByteArray()
        val signature = alice.sign(message)

        assertTrue(Identity.verify(alice.publicKey, message, signature))
        assertFalse(Identity.verify(bob.publicKey, message, signature))
        assertFalse(Identity.verify(alice.publicKey, "hellO".toByteArray(), signature))
        assertFalse(Identity.verify(alice.publicKey, message, ByteArray(10)))
    }

    @Test
    fun `identity survives export and import`() {
        val original = Identity.generate()
        val restored = Identity.fromSeed(original.exportSeed())
        assertArrayEquals(original.publicKey, restored.publicKey)
    }

    @Test
    fun `fingerprint is five groups of four hex chars`() {
        val fingerprint = Identity.fingerprint(Identity.generate().publicKey)
        assertTrue(fingerprint, Regex("^([0-9a-f]{4} ){4}[0-9a-f]{4}$").matches(fingerprint))
    }

    @Test
    fun `key comparison is unsigned and antisymmetric`() {
        val low = byteArrayOf(0x01, 0x7F)
        val high = byteArrayOf(0x01, 0x80.toByte())
        assertTrue(Identity.compareKeys(low, high) < 0)
        assertTrue(Identity.compareKeys(high, low) > 0)
        assertEquals(0, Identity.compareKeys(low, low.copyOf()))
    }

    @Test
    fun `hex round-trips`() {
        val bytes = byteArrayOf(0, 1, -1, 127, -128)
        assertArrayEquals(bytes, Identity.fromHex(Identity.toHex(bytes)))
    }
}
