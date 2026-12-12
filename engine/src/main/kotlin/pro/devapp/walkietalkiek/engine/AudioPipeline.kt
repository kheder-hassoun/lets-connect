package pro.devapp.walkietalkiek.engine

import pro.devapp.walkietalkiek.protocol.AudioCipher
import pro.devapp.walkietalkiek.protocol.AudioPacket
import pro.devapp.walkietalkiek.protocol.JitterBuffer
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong

internal class AudioTarget(val host: String, val port: Int, val token: Int)

/**
 * Encodes captured PCM and sends it as UDP datagrams. Frames captured before the floor
 * is granted are held (up to 1 s) and flushed on grant, so the first syllable survives.
 * [onPcm] runs on the capture thread; everything else on the engine thread.
 */
internal class AudioTransmitter(
    private val cipher: () -> AudioCipher? = { null },
    private val send: (ByteArray, String, Int) -> Unit
) {
    private val random = SecureRandom()
    private var burstCipher: AudioCipher? = null
    private var epoch = 0

    private val lock = Any()
    private val encoder = OpusFrameEncoder()
    private val pending = ArrayDeque<ByteArray>()
    private var target: AudioTarget? = null
    private var burstId = 0
    private var active = false
    private var live = false
    private var seq = 0

    val sentPackets = AtomicLong()

    fun begin(burstId: Int, target: AudioTarget) = synchronized(lock) {
        this.burstId = burstId
        this.target = target
        active = true
        live = false
        seq = 0
        pending.clear()
        encoder.reset()
        // One cipher and one fresh random epoch for the whole burst (toggling mid-burst applies to the next one).
        burstCipher = cipher()
        epoch = random.nextInt()
    }

    fun goLive(burstId: Int) = synchronized(lock) {
        if (!active || this.burstId != burstId) return
        live = true
        while (pending.isNotEmpty()) sendFrame(pending.removeFirst(), 0)
    }

    fun onPcm(pcm: ShortArray) = synchronized(lock) {
        if (!active) return
        val encoded = encoder.encode(pcm)
        if (live) {
            sendFrame(encoded, 0)
        } else {
            pending.addLast(encoded)
            if (pending.size > MAX_PENDING_FRAMES) pending.removeFirst()
        }
    }

    fun end(burstId: Int, wasLive: Boolean) = synchronized(lock) {
        if (this.burstId != burstId) return
        if (wasLive && live) {
            // A silent closing frame with the end marker, sent a few times to survive loss.
            val marker = encoder.encode(ShortArray(AudioFormat.FRAME_SAMPLES))
            val packet = packet(marker, AudioPacket.FLAG_LAST)
            seq++
            repeat(END_MARKER_COPIES) { transmit(packet) }
        }
        active = false
        live = false
        pending.clear()
    }

    fun stop() = synchronized(lock) {
        active = false
        live = false
        pending.clear()
        target = null
    }

    private fun sendFrame(payload: ByteArray, extraFlags: Int) {
        val flags = extraFlags or (if (seq == 0) AudioPacket.FLAG_FIRST else 0)
        transmit(packet(payload, flags))
        seq++
    }

    private fun packet(payload: ByteArray, flags: Int): ByteArray {
        val t = target ?: return ByteArray(0)
        val plain = AudioPacket(t.token, burstId, seq, flags, payload)
        return (burstCipher?.encrypt(plain, epoch) ?: plain).encode()
    }

    private fun transmit(bytes: ByteArray) {
        val t = target ?: return
        if (bytes.isEmpty()) return
        runCatching { send(bytes, t.host, t.port) }
        sentPackets.incrementAndGet()
    }

    private companion object {
        const val MAX_PENDING_FRAMES = 50 // 1 s
        const val END_MARKER_COPIES = 3
    }
}

/**
 * Feeds received datagrams through the jitter buffer into [AudioIo] playback.
 * [onPacket] runs on the UDP thread, [nextFrame] on the playback thread.
 */
internal class AudioReceiver(
    private val audioIo: AudioIo,
    private val clock: () -> Long,
    private val cipher: () -> AudioCipher? = { null },
    /** Called (on the UDP thread) for every packet this phone cannot read. */
    private val onUnreadable: () -> Unit = {}
) {
    private val noiseRandom = java.util.Random()
    private var noiseLast = 0f
    val jitter = JitterBuffer()
    val receivedPackets = AtomicLong()

    @Volatile private var burstId: Int? = null
    @Volatile private var decoder = OpusFrameDecoder()
    @Volatile private var drainDeadlineMs: Long? = null

    @Volatile
    var lastAudioMs: Long = 0L
        private set

    val currentBurst: Int? get() = burstId

    fun begin(burstId: Int) {
        jitter.reset(burstId)
        decoder = OpusFrameDecoder()
        drainDeadlineMs = null
        lastAudioMs = clock()
        this.burstId = burstId
        audioIo.startPlayback(::nextFrame)
    }

    /** The talker released: play out what is buffered, then stop. */
    fun finish() {
        if (burstId != null) drainDeadlineMs = clock() + DRAIN_MS
    }

    fun stop() {
        burstId = null
        jitter.reset(null)
        audioIo.stopPlayback()
    }

    fun onPacket(received: AudioPacket) {
        val burst = burstId ?: return
        if (received.burstId != burst) return
        val local = cipher()
        val packet = when {
            local == null && !received.isEncrypted -> received
            local != null && received.isEncrypted -> local.decrypt(received) ?: unreadable(received)
            // One side encrypts and the other does not: nothing usable, play static.
            else -> unreadable(received)
        }
        if (jitter.push(packet.burstId, packet.seq, packet.isLast, packet.payload)) {
            receivedPackets.incrementAndGet()
            lastAudioMs = clock()
        }
    }

    /** Replaces the payload by a marker that [nextFrame] plays as static, so a mismatch is audible, not silent. */
    private fun unreadable(received: AudioPacket): AudioPacket {
        onUnreadable()
        return AudioPacket(received.audioToken, received.burstId, received.seq, received.flags and AudioPacket.FLAG_ENCRYPTED.inv(), NOISE_MARKER)
    }

    private fun noiseFrame(): ShortArray {
        val frame = ShortArray(AudioFormat.FRAME_SAMPLES)
        for (i in frame.indices) {
            // Lightly smoothed white noise: a "radio static" hiss rather than harsh clicks.
            noiseLast = noiseLast * 0.55f + (noiseRandom.nextFloat() * 2f - 1f) * 7000f * 0.45f
            frame[i] = noiseLast.toInt().toShort()
        }
        return frame
    }

    private fun nextFrame(): ShortArray? {
        if (burstId == null) return null
        val d = decoder
        return when (val pull = jitter.pull()) {
            is JitterBuffer.Pull.Frame ->
                if (pull.payload.contentEquals(NOISE_MARKER)) noiseFrame()
                else runCatching { d.decode(pull.payload) }.getOrElse { ShortArray(AudioFormat.FRAME_SAMPLES) }
            JitterBuffer.Pull.Conceal -> runCatching { d.conceal() }
                .getOrElse { ShortArray(AudioFormat.FRAME_SAMPLES) }
            JitterBuffer.Pull.End -> null
            JitterBuffer.Pull.Silence -> {
                val deadline = drainDeadlineMs
                if (deadline != null && clock() >= deadline) null else SILENCE
            }
        }
    }

    private companion object {
        const val DRAIN_MS = 400L
        val NOISE_MARKER = byteArrayOf(0x4E, 0x4F, 0x49, 0x53, 0x45, 0x21) // "NOISE!"
        val SILENCE = ShortArray(AudioFormat.FRAME_SAMPLES)
    }
}
