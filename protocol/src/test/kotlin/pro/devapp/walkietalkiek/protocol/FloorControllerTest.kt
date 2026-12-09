package pro.devapp.walkietalkiek.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloorControllerTest {

    private val lowKey = ByteArray(32) { 0x01 }
    private val highKey = ByteArray(32) { 0x7F }

    /** Two controllers with an in-memory, in-order message pipe per direction. */
    private inner class Pair {
        var burstCounter = 100
        val low = FloorController(lowKey, highKey, nextBurstId = { ++burstCounter })
        val high = FloorController(highKey, lowKey, nextBurstId = { ++burstCounter })
        val toHigh = ArrayDeque<ControlMessage>()
        val toLow = ArrayDeque<ControlMessage>()
        val lowEffects = mutableListOf<FloorEffect>()
        val highEffects = mutableListOf<FloorEffect>()

        fun applyLow(effects: List<FloorEffect>) = record(effects, lowEffects, toHigh)
        fun applyHigh(effects: List<FloorEffect>) = record(effects, highEffects, toLow)

        private fun record(
            effects: List<FloorEffect>,
            log: MutableList<FloorEffect>,
            outbox: ArrayDeque<ControlMessage>
        ) {
            log += effects
            effects.filterIsInstance<FloorEffect.Send>().forEach { outbox.addLast(it.message) }
        }

        /** Delivers everything in flight, interleaving directions, until both queues drain. */
        fun deliverAll(now: Long = 0) {
            while (toHigh.isNotEmpty() || toLow.isNotEmpty()) {
                toHigh.removeFirstOrNull()?.let { applyHigh(high.onMessage(it, now)) }
                toLow.removeFirstOrNull()?.let { applyLow(low.onMessage(it, now)) }
            }
        }
    }

    @Test
    fun `press then grant then release`() {
        val p = Pair()
        p.applyLow(p.low.onPress(0))
        assertTrue(p.low.state is FloorState.Requesting)
        p.deliverAll()
        assertTrue(p.low.state is FloorState.Talking)
        assertTrue(p.high.state is FloorState.Listening)
        assertTrue(p.lowEffects.any { it is FloorEffect.GoLive })
        assertTrue(p.highEffects.any { it is FloorEffect.BeginPlayback })

        p.applyLow(p.low.onRelease())
        p.deliverAll()
        assertEquals(FloorState.Idle, p.low.state)
        assertEquals(FloorState.Idle, p.high.state)
        assertTrue(p.highEffects.last() is FloorEffect.EndPlayback)
        assertTrue(p.lowEffects.any { it is FloorEffect.EndCapture && it.wasLive })
    }

    @Test
    fun `listener cannot press while the other side talks`() {
        val p = Pair()
        p.applyLow(p.low.onPress(0))
        p.deliverAll()
        assertEquals(listOf(FloorEffect.Failed(FloorFailure.BUSY)), p.high.onPress(10))
    }

    @Test
    fun `simultaneous presses resolve to exactly one talker`() {
        val p = Pair()
        // Both press before either request is delivered.
        p.applyLow(p.low.onPress(0))
        p.applyHigh(p.high.onPress(0))
        p.deliverAll()

        assertTrue("low key wins", p.low.state is FloorState.Talking)
        assertTrue(p.high.state is FloorState.Listening)
        assertEquals(
            (p.low.state as FloorState.Talking).burstId,
            (p.high.state as FloorState.Listening).burstId
        )
        val highFailures = p.highEffects.filterIsInstance<FloorEffect.Failed>()
        assertEquals(listOf(FloorEffect.Failed(FloorFailure.COLLISION_LOST)), highFailures)
        assertTrue(p.lowEffects.none { it is FloorEffect.Failed })
    }

    @Test
    fun `collision resolves the same way whichever message lands first`() {
        val p = Pair()
        p.applyLow(p.low.onPress(0))
        p.applyHigh(p.high.onPress(0))
        // Deliver all of low's traffic to high first, then the reverse.
        while (p.toHigh.isNotEmpty() || p.toLow.isNotEmpty()) {
            while (p.toHigh.isNotEmpty()) p.applyHigh(p.high.onMessage(p.toHigh.removeFirst(), 0))
            while (p.toLow.isNotEmpty()) p.applyLow(p.low.onMessage(p.toLow.removeFirst(), 0))
        }
        assertTrue(p.low.state is FloorState.Talking)
        assertTrue(p.high.state is FloorState.Listening)
        assertEquals(1, p.highEffects.count { it is FloorEffect.Failed })
    }

    @Test
    fun `request times out without an answer`() {
        val p = Pair()
        p.applyLow(p.low.onPress(0))
        assertTrue(p.low.onTick(1_999).isEmpty())
        val effects = p.low.onTick(2_000)
        assertEquals(FloorState.Idle, p.low.state)
        assertTrue(effects.contains(FloorEffect.Failed(FloorFailure.TIMEOUT)))
    }

    @Test
    fun `listener drops a stale floor after audio stops`() {
        val p = Pair()
        p.applyLow(p.low.onPress(0))
        p.deliverAll(now = 0)
        val burst = (p.high.state as FloorState.Listening).burstId
        p.high.onRemoteAudio(burst, 5_000)
        assertTrue(p.high.onTick(12_000).isEmpty())
        assertEquals(listOf(FloorEffect.EndPlayback), p.high.onTick(13_000))
    }

    @Test
    fun `talker is cut off at max talk time`() {
        val p = Pair()
        p.low.maxTalkMs = 10_000
        p.applyLow(p.low.onPress(0))
        p.deliverAll(now = 0)
        val effects = p.low.onTick(10_000)
        assertTrue(effects.contains(FloorEffect.Failed(FloorFailure.MAX_TALK_TIME)))
        assertTrue(effects.any { it is FloorEffect.Send && it.message is ControlMessage.FloorRelease })
    }

    @Test
    fun `releasing while still requesting leaves both sides idle`() {
        val p = Pair()
        p.applyLow(p.low.onPress(0))
        p.applyLow(p.low.onRelease())
        p.deliverAll()
        assertEquals(FloorState.Idle, p.low.state)
        assertEquals(FloorState.Idle, p.high.state)
    }

    @Test
    fun `disconnect resets everything`() {
        val p = Pair()
        p.applyLow(p.low.onPress(0))
        p.deliverAll()
        assertTrue(p.low.onDisconnected().contains(FloorEffect.Failed(FloorFailure.NOT_CONNECTED)))
        assertEquals(listOf(FloorEffect.EndPlayback), p.high.onDisconnected())
        assertEquals(FloorState.Idle, p.low.state)
        assertEquals(FloorState.Idle, p.high.state)
    }
}
