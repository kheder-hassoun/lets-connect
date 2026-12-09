package pro.devapp.walkietalkiek.engine

import io.github.jaredmdobson.concentus.OpusApplication
import io.github.jaredmdobson.concentus.OpusDecoder
import io.github.jaredmdobson.concentus.OpusEncoder
import io.github.jaredmdobson.concentus.OpusSignal

/** Opus 16 kHz mono, one 20 ms frame per call. Not thread-safe: one instance per thread. */
class OpusFrameEncoder(bitrate: Int = 20_000) {
    private val encoder = OpusEncoder(AudioFormat.SAMPLE_RATE, 1, OpusApplication.OPUS_APPLICATION_VOIP).apply {
        this.bitrate = bitrate
        complexity = 5
        useVBR = true
        signalType = OpusSignal.OPUS_SIGNAL_VOICE
    }
    private val out = ByteArray(MAX_PACKET)

    fun encode(pcm: ShortArray): ByteArray {
        require(pcm.size == AudioFormat.FRAME_SAMPLES) { "expected ${AudioFormat.FRAME_SAMPLES} samples" }
        val size = encoder.encode(pcm, 0, AudioFormat.FRAME_SAMPLES, out, 0, out.size)
        return out.copyOf(size)
    }

    fun reset() = encoder.resetState()

    companion object {
        private const val MAX_PACKET = 1000
    }
}

class OpusFrameDecoder {
    private val decoder = OpusDecoder(AudioFormat.SAMPLE_RATE, 1)

    fun decode(packet: ByteArray): ShortArray {
        val pcm = ShortArray(AudioFormat.FRAME_SAMPLES)
        decoder.decode(packet, 0, packet.size, pcm, 0, AudioFormat.FRAME_SAMPLES, false)
        return pcm
    }

    /** Packet-loss concealment for one missing frame. */
    fun conceal(): ShortArray {
        val pcm = ShortArray(AudioFormat.FRAME_SAMPLES)
        decoder.decode(null, 0, 0, pcm, 0, AudioFormat.FRAME_SAMPLES, false)
        return pcm
    }
}
