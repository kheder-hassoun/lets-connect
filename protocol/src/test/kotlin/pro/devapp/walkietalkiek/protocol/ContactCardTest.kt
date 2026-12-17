package pro.devapp.walkietalkiek.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ContactCardTest {
    private val key = Identity.toHex(Identity.generate().publicKey)

    @Test
    fun `card survives a round trip including odd characters`() {
        val card = ContactCard("Ahmad's phone & co ☎", "100.104.194.36", 47100, key)
        assertEquals(card, ContactCard.parse(card.encode()))
    }

    @Test
    fun `fingerprint comes from the key`() {
        val card = ContactCard("A", "10.0.0.1", 47100, key)
        assertEquals(Identity.fingerprint(Identity.fromHex(key)), card.fingerprint)
    }

    @Test
    fun `other qr codes and damaged cards are rejected`() {
        assertNull(ContactCard.parse("https://example.com"))
        assertNull(ContactCard.parse(""))
        assertNull(ContactCard.parse("letsconnect://c?v=2&n=A&h=1.2.3.4&p=47100&k=$key"))
        assertNull(ContactCard.parse("letsconnect://c?v=1&n=A&h=&p=47100&k=$key"))
        assertNull(ContactCard.parse("letsconnect://c?v=1&n=A&h=1.2.3.4&p=0&k=$key"))
        assertNull(ContactCard.parse("letsconnect://c?v=1&n=A&h=1.2.3.4&p=47100&k=${key.dropLast(2)}"))
        assertNull(ContactCard.parse("letsconnect://c?v=1&n=A&h=1.2.3.4&p=47100&k=${"zz" + key.drop(2)}"))
    }

    @Test
    fun `surrounding whitespace is tolerated and the name is optional`() {
        val parsed = ContactCard.parse("  letsconnect://c?v=1&h=1.2.3.4&p=47100&k=$key \n")
        assertNotNull(parsed)
        assertEquals("", parsed!!.name)
    }
}

class ContactRemovedCodecTest {
    @Test
    fun `contact removed survives a round trip`() {
        val bytes = FrameCodec.encode(ControlMessage.ContactRemoved)
        val decoded = FrameCodec.read(java.io.DataInputStream(java.io.ByteArrayInputStream(bytes)))
        assertEquals(ControlMessage.ContactRemoved, decoded)
    }
}

class ProfileCodecTest {
    @Test
    fun `profile avatar survives a round trip`() {
        for (id in listOf(0, 3, 11, 65_535)) {
            val bytes = FrameCodec.encode(ControlMessage.Profile(id))
            val decoded = FrameCodec.read(java.io.DataInputStream(java.io.ByteArrayInputStream(bytes)))
            assertEquals(id, (decoded as ControlMessage.Profile).avatarId)
        }
    }
}

class AvatarsTest {
    @Test
    fun `derived avatar is stable and in range`() {
        val key = Identity.toHex(Identity.generate().publicKey)
        assertEquals(Avatars.forKey(key), Avatars.forKey(key))
        repeat(50) { assertEquals(true, Avatars.isValid(Avatars.forKey(Identity.toHex(Identity.generate().publicKey)))) }
        assertEquals(false, Avatars.isValid(Avatars.COUNT))
        assertEquals(true, Avatars.isValid(12)) // choose-only avatar
        repeat(50) { assertEquals(true, Avatars.forKey(Identity.toHex(Identity.generate().publicKey)) < Avatars.DEFAULT_POOL) }
        assertEquals(false, Avatars.isValid(-1))
    }
}

class DiscoveryCodecTest {
    private val key = ByteArray(32) { it.toByte() }

    @Test
    fun `probe round trips`() {
        val bytes = Discovery.encodeProbe(0x12345678)
        assertEquals(0x12345678, (Discovery.decode(bytes) as Discovery.Probe).nonce)
    }

    @Test
    fun `reply round trips with a non latin name`() {
        val bytes = Discovery.encodeReply(7, 11, 47100, key, "خالد")
        val reply = Discovery.decode(bytes) as Discovery.Reply
        assertEquals(7, reply.nonce)
        assertEquals(11, reply.avatarId)
        assertEquals(47100, reply.tcpPort)
        assertEquals("خالد", reply.name)
        assertEquals(key.toList(), reply.key.toList())
    }

    @Test
    fun `a long name is cut on a character boundary`() {
        val reply = Discovery.decode(Discovery.encodeReply(1, 0, 1, key, "é".repeat(100))) as Discovery.Reply
        assertEquals(true, reply.name.toByteArray(Charsets.UTF_8).size <= Discovery.MAX_NAME_BYTES)
        assertEquals(true, reply.name.all { it == 'é' })
    }

    @Test
    fun `audio and junk are not discovery`() {
        val audio = AudioPacket(1, 2, 3, 0, ByteArray(10)).encode()
        assertEquals(null, Discovery.decode(audio))
        assertEquals(null, Discovery.decode(ByteArray(3)))
        assertEquals(null, Discovery.decode(Discovery.encodeProbe(1).copyOf(5)))
        // a truncated reply must not throw
        assertEquals(null, Discovery.decode(Discovery.encodeReply(1, 0, 1, key, "abc").copyOf(30)))
    }
}
