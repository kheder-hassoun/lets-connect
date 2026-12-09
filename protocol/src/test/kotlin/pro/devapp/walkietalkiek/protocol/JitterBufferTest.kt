package pro.devapp.walkietalkiek.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JitterBufferTest {

    private fun frame(seq: Int) = byteArrayOf(seq.toByte())

    private fun JitterBuffer.pullSeq(): Any = when (val p = pull()) {
        is JitterBuffer.Pull.Frame -> p.payload[0].toInt()
        else -> p
    }

    @Test
    fun `buffers to target then plays in order`() {
        val jb = JitterBuffer(initialTarget = 3)
        jb.reset(1)
        jb.push(1, 0, false, frame(0))
        jb.push(1, 1, false, frame(1))
        assertEquals(JitterBuffer.Pull.Silence, jb.pull())
        jb.push(1, 2, false, frame(2))
        assertEquals(0, jb.pullSeq())
        assertEquals(1, jb.pullSeq())
        assertEquals(2, jb.pullSeq())
    }

    @Test
    fun `reordered packets play in sequence`() {
        val jb = JitterBuffer(initialTarget = 3)
        jb.reset(1)
        listOf(2, 0, 1).forEach { jb.push(1, it, false, frame(it)) }
        assertEquals(listOf<Any>(0, 1, 2), List(3) { jb.pullSeq() })
    }

    @Test
    fun `a lost frame is concealed`() {
        val jb = JitterBuffer(initialTarget = 2)
        jb.reset(1)
        listOf(0, 2, 3).forEach { jb.push(1, it, false, frame(it)) }
        assertEquals(listOf(0, JitterBuffer.Pull.Conceal, 2, 3), List(4) { jb.pullSeq() })
    }

    @Test
    fun `end marker ends the burst and starts a short burst immediately`() {
        val jb = JitterBuffer(initialTarget = 5)
        jb.reset(1)
        jb.push(1, 0, false, frame(0))
        jb.push(1, 1, true, frame(1))
        assertEquals(listOf(0, 1, JitterBuffer.Pull.End), List(3) { jb.pullSeq() })
    }

    @Test
    fun `late and foreign packets are rejected`() {
        val jb = JitterBuffer(initialTarget = 1)
        jb.reset(1)
        jb.push(1, 5, false, frame(5))
        jb.pull()
        assertTrue(!jb.push(1, 3, false, frame(3)))
        assertTrue(!jb.push(2, 6, false, frame(6)))
        assertTrue(jb.push(1, 6, false, frame(6)))
    }

    @Test
    fun `latency is bounded by dropping the oldest frames`() {
        val jb = JitterBuffer(initialTarget = 2, maxFrames = 5)
        jb.reset(1)
        for (seq in 0 until 20) jb.push(1, seq, false, frame(seq))
        assertEquals(15, jb.pullSeq())
        assertEquals(15L, jb.droppedFrames)
    }

    @Test
    fun `sustained underrun rebuffers and raises the target`() {
        val jb = JitterBuffer(initialTarget = 2, maxConcealedRun = 2)
        jb.reset(1)
        jb.push(1, 0, false, frame(0))
        jb.push(1, 1, false, frame(1))
        jb.pullSeq(); jb.pullSeq()
        assertEquals(JitterBuffer.Pull.Conceal, jb.pull())
        assertEquals(JitterBuffer.Pull.Conceal, jb.pull())
        assertEquals(JitterBuffer.Pull.Silence, jb.pull())
        assertEquals(3, jb.target)
    }
}
