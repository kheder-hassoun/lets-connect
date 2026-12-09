package pro.devapp.walkietalkiek.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.EOFException

class FrameCodecTest {

    private fun roundTrip(message: ControlMessage): ControlMessage =
        FrameCodec.read(ByteArrayInputStream(FrameCodec.encode(message)))

    @Test
    fun `all simple messages round-trip`() {
        val messages = listOf(
            ControlMessage.Goodbye(GoodbyeReason.UNTRUSTED_PEER, "nope"),
            ControlMessage.Ready,
            ControlMessage.Ping(-5, 123456789L),
            ControlMessage.Pong(7, Long.MIN_VALUE),
            ControlMessage.FloorRequest(Int.MAX_VALUE),
            ControlMessage.FloorGrant(-1),
            ControlMessage.FloorDeny(42, FloorDenyReason.COLLISION_LOST),
            ControlMessage.FloorRelease(0),
            ControlMessage.Text(99L, 1_700_000_000_000L, "مرحبا 👋"),
            ControlMessage.TextAck(99L)
        )
        messages.forEach { assertEquals(it, roundTrip(it)) }
    }

    @Test
    fun `hello and auth round-trip`() {
        val hello = ControlMessage.Hello(
            protocolVersion = 1,
            minProtocolVersion = 1,
            identityKey = ByteArray(32) { it.toByte() },
            displayName = "Kheder's phone",
            nonce = ByteArray(32) { (255 - it).toByte() },
            udpPort = 47100,
            audioToken = 0xDEADBEEF.toInt(),
            capabilities = 3L
        )
        val decoded = roundTrip(hello) as ControlMessage.Hello
        assertEquals(1, decoded.protocolVersion)
        assertArrayEquals(hello.identityKey, decoded.identityKey)
        assertEquals("Kheder's phone", decoded.displayName)
        assertArrayEquals(hello.nonce, decoded.nonce)
        assertEquals(47100, decoded.udpPort)
        assertEquals(0xDEADBEEF.toInt(), decoded.audioToken)
        assertEquals(3L, decoded.capabilities)

        val auth = ControlMessage.Auth(ByteArray(64) { 9 })
        assertArrayEquals(auth.signature, (roundTrip(auth) as ControlMessage.Auth).signature)
    }

    @Test
    fun `several frames read back in order from one stream`() {
        val bytes = FrameCodec.encode(ControlMessage.Ping(1, 1)) +
            FrameCodec.encode(ControlMessage.FloorGrant(2)) +
            FrameCodec.encode(ControlMessage.TextAck(3))
        val input = ByteArrayInputStream(bytes)
        assertEquals(ControlMessage.Ping(1, 1), FrameCodec.read(input))
        assertEquals(ControlMessage.FloorGrant(2), FrameCodec.read(input))
        assertEquals(ControlMessage.TextAck(3), FrameCodec.read(input))
        try {
            FrameCodec.read(input)
            fail("expected EOF")
        } catch (expected: EOFException) {
        }
    }

    @Test
    fun `unknown type is preserved, not rejected`() {
        val bytes = WireWriter().u32(4).u8(0x7F).u8(1).u8(2).u8(3).toByteArray()
        val decoded = FrameCodec.read(ByteArrayInputStream(bytes))
        assertTrue(decoded is ControlMessage.Unknown)
        assertEquals(0x7F, decoded.type)
        assertArrayEquals(byteArrayOf(1, 2, 3), (decoded as ControlMessage.Unknown).payload)
    }

    @Test
    fun `trailing bytes from a newer revision are ignored`() {
        val bytes = WireWriter().u32(1 + 4 + 2).u8(ControlMessage.TYPE_FLOOR_GRANT).u32(5).u16(0xABCD).toByteArray()
        assertEquals(ControlMessage.FloorGrant(5), FrameCodec.read(ByteArrayInputStream(bytes)))
    }

    @Test(expected = ProtocolException::class)
    fun `oversized length is fatal`() {
        FrameCodec.read(ByteArrayInputStream(WireWriter().u32(FrameCodec.MAX_FRAME_LENGTH + 1).toByteArray()))
    }

    @Test(expected = ProtocolException::class)
    fun `zero length is fatal`() {
        FrameCodec.read(ByteArrayInputStream(WireWriter().u32(0).toByteArray()))
    }

    @Test(expected = ProtocolException::class)
    fun `truncated payload is fatal`() {
        val bytes = WireWriter().u32(3).u8(ControlMessage.TYPE_PING).u8(0).u8(0).toByteArray()
        FrameCodec.read(ByteArrayInputStream(bytes))
    }

    @Test
    fun `audio packet round-trips and rejects garbage`() {
        val packet = AudioPacket(0x01020304, -7, 12, AudioPacket.FLAG_LAST, byteArrayOf(5, 6, 7))
        val decoded = AudioPacket.decode(packet.encode())!!
        assertEquals(0x01020304, decoded.audioToken)
        assertEquals(-7, decoded.burstId)
        assertEquals(12, decoded.seq)
        assertTrue(decoded.isLast)
        assertArrayEquals(byteArrayOf(5, 6, 7), decoded.payload)

        assertNull(AudioPacket.decode(ByteArray(10)))
        val badMagic = packet.encode().also { it[0] = 0 }
        assertNull(AudioPacket.decode(badMagic))
    }
}
