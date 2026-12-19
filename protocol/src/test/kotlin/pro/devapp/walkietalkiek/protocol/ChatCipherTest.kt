package pro.devapp.walkietalkiek.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatCipherTest {
    private val alice = Identity.generate()
    private val bob = Identity.generate()

    private fun pair(): Pair<ChatCipher, ChatCipher> {
        val ea = ChatCipher.Ephemeral.generate()
        val eb = ChatCipher.Ephemeral.generate()
        val offerA = ea.offer(alice, bob.publicKey)
        val offerB = eb.offer(bob, alice.publicKey)
        val a = ea.complete(alice, bob.publicKey, offerB)
        val b = eb.complete(bob, alice.publicKey, offerA)
        assertNotNull(a); assertNotNull(b)
        return a!! to b!!
    }

    @Test
    fun `both phones get the same code and can read each other`() {
        val (a, b) = pair()
        assertEquals(a.code, b.code)
        assertTrue(Regex("[0-9A-F]{4} [0-9A-F]{4} [0-9A-F]{4}").matches(a.code))
        val sealed = a.seal(ControlMessage.Text(7, 99, "مرحبا hello"))
        val open = b.open(sealed) as ControlMessage.Text
        assertEquals("مرحبا hello", open.text)
        assertEquals(7L, open.messageId)
        val back = a.open(b.seal(ControlMessage.AudioKeyShare("K7QF-2MXD-9RTA")))
        assertEquals("K7QF-2MXD-9RTA", (back as ControlMessage.AudioKeyShare).passphrase)
    }

    @Test
    fun `each connection has its own code`() {
        assertNotEquals(pair().first.code, pair().first.code)
    }

    @Test
    fun `the ciphertext does not contain the text`() {
        val (a, _) = pair()
        val sealed = a.seal(ControlMessage.Text(1, 1, "top secret words"))
        assertTrue(!String(sealed.sealed, Charsets.ISO_8859_1).contains("secret"))
    }

    @Test
    fun `a changed message is rejected`() {
        val (a, b) = pair()
        val sealed = a.seal(ControlMessage.Text(1, 1, "hi"))
        val tampered = sealed.sealed.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        assertNull(b.open(ControlMessage.Secure(sealed.counter, tampered)))
        // The real one still works afterwards: a bad packet does not burn the counter.
        assertNotNull(b.open(sealed))
    }

    @Test
    fun `replays and reordering are rejected`() {
        val (a, b) = pair()
        val m1 = a.seal(ControlMessage.Text(1, 1, "one"))
        val m2 = a.seal(ControlMessage.Text(2, 1, "two"))
        assertNotNull(b.open(m2))
        assertNull(b.open(m1))
        assertNull(b.open(m2))
    }

    @Test
    fun `a message cannot be bounced back to its sender`() {
        val (a, _) = pair()
        assertNull(a.open(a.seal(ControlMessage.Text(1, 1, "x"))))
    }

    @Test
    fun `a key offer signed by someone else is refused`() {
        val mallory = Identity.generate()
        val ea = ChatCipher.Ephemeral.generate()
        val em = ChatCipher.Ephemeral.generate()
        val forged = em.offer(mallory, alice.publicKey) // claims to be Bob but signed by Mallory
        assertNull(ea.complete(alice, bob.publicKey, forged))
    }

    @Test
    fun `an offer made for another conversation is refused`() {
        val carol = Identity.generate()
        val ea = ChatCipher.Ephemeral.generate()
        val eb = ChatCipher.Ephemeral.generate()
        val forBob = eb.offer(bob, carol.publicKey) // Bob meant it for Carol
        assertNull(ea.complete(alice, bob.publicKey, forBob))
    }

    @Test
    fun `a junk key does not crash`() {
        val ea = ChatCipher.Ephemeral.generate()
        assertNull(ea.complete(alice, bob.publicKey, ControlMessage.KeyExchange(ByteArray(32), ByteArray(64))))
    }

    @Test
    fun `nested envelopes and garbage are ignored`() {
        val (a, b) = pair()
        val inner = a.seal(ControlMessage.Text(1, 1, "x"))
        assertNull(b.open(a.seal(inner)))
        assertNull(b.open(ControlMessage.Secure(5, ByteArray(3))))
        assertNull(b.open(ControlMessage.Secure(-1, ByteArray(40))))
    }

    @Test
    fun `the new messages survive the wire format`() {
        val offer = ChatCipher.Ephemeral.generate().offer(alice, bob.publicKey)
        val bytes = FrameCodec.encode(offer)
        val back = FrameCodec.read(bytes.inputStream()) as ControlMessage.KeyExchange
        assertTrue(offer.ephemeralKey.contentEquals(back.ephemeralKey))
        assertTrue(offer.signature.contentEquals(back.signature))
        val secure = ControlMessage.Secure(42, byteArrayOf(1, 2, 3))
        val s2 = FrameCodec.read(FrameCodec.encode(secure).inputStream()) as ControlMessage.Secure
        assertEquals(42L, s2.counter)
        assertTrue(s2.sealed.contentEquals(byteArrayOf(1, 2, 3)))
    }
}

class SessionMessagesTest {
    @Test
    fun `session messages round trip`() {
        listOf(
            ControlMessage.SessionRequest, ControlMessage.SessionAccept, ControlMessage.SessionDecline,
            ControlMessage.SessionCancel, ControlMessage.SessionEnd
        ).forEach { m ->
            val back = FrameCodec.read(FrameCodec.encode(m).inputStream())
            assertEquals(m, back)
        }
    }
}
