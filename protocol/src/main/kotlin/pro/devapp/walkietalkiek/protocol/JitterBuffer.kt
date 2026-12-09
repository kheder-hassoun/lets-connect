package pro.devapp.walkietalkiek.protocol

import java.util.TreeMap

/**
 * Receive-side jitter buffer for one talk burst at a time (docs/protocol-v1.md §9).
 * Thread-safe: the network thread pushes, the playback thread pulls one frame per 20 ms.
 */
class JitterBuffer(
    private val minTarget: Int = 2,
    private val maxTarget: Int = 10,
    initialTarget: Int = 3,
    private val maxFrames: Int = 15,
    private val maxConcealedRun: Int = 5,
    private val stableFramesToShrink: Int = 250
) {
    sealed interface Pull {
        class Frame(val payload: ByteArray) : Pull
        /** A frame is missing: run packet-loss concealment. */
        data object Conceal : Pull
        /** Nothing to play yet (buffering). */
        data object Silence : Pull
        /** The burst is over. */
        data object End : Pull
    }

    private val lock = Any()
    private val frames = TreeMap<Int, ByteArray>()
    private var burstId: Int? = null
    private var nextSeq: Int? = null
    private var endSeq: Int? = null
    private var playing = false
    private var concealedRun = 0
    private var stableRun = 0

    var target: Int = initialTarget
        private set

    /** Frames dropped because they arrived after their playout time or overflowed the buffer. */
    var droppedFrames: Long = 0L
        private set

    fun reset(newBurstId: Int?) = synchronized(lock) {
        burstId = newBurstId
        frames.clear()
        nextSeq = null
        endSeq = null
        playing = false
        concealedRun = 0
    }

    /** Returns false if the packet was not accepted (wrong burst, late or duplicate). */
    fun push(burst: Int, seq: Int, isLast: Boolean, payload: ByteArray): Boolean = synchronized(lock) {
        if (burstId != burst || seq < 0) return false
        val expected = nextSeq
        if (expected != null && seq < expected) {
            droppedFrames++
            return false
        }
        if (frames.containsKey(seq)) return false
        if (isLast) endSeq = seq
        frames[seq] = payload
        while (frames.size > maxFrames) {
            frames.pollFirstEntry()
            droppedFrames++
            if (playing) nextSeq = frames.firstKey()
        }
        true
    }

    fun pull(): Pull = synchronized(lock) {
        if (burstId == null) return Pull.Silence
        if (!playing) {
            val endKnown = endSeq != null
            if (frames.isEmpty()) return if (endKnown) Pull.End else Pull.Silence
            if (frames.size < target && !endKnown) return Pull.Silence
            playing = true
            nextSeq = frames.firstKey()
            concealedRun = 0
        }
        val seq = nextSeq ?: return Pull.Silence
        val end = endSeq
        if (end != null && seq > end) return Pull.End

        val payload = frames.remove(seq)
        if (payload != null) {
            nextSeq = seq + 1
            concealedRun = 0
            if (++stableRun >= stableFramesToShrink) {
                stableRun = 0
                target = (target - 1).coerceAtLeast(minTarget)
            }
            return Pull.Frame(payload)
        }
        if (frames.isNotEmpty()) {
            // Gap with later frames already here: conceal and move on.
            nextSeq = seq + 1
            stableRun = 0
            return Pull.Conceal
        }
        if (end != null) return Pull.End
        // Underrun.
        stableRun = 0
        concealedRun++
        if (concealedRun > maxConcealedRun) {
            playing = false
            target = (target + 1).coerceAtMost(maxTarget)
            return Pull.Silence
        }
        nextSeq = seq + 1
        return Pull.Conceal
    }
}
