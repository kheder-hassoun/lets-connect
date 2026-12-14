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
        assertEquals(false, Avatars.isValid(-1))
    }
}
