package pro.devapp.walkietalkiek.link

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VoicePlayerWavTest {
    private fun raw(name: String) = File("src/main/res/raw/$name").readBytes()

    @Test
    fun `the bundled beeps decode to 16 kHz mono`() {
        val permit = VoicePlayer.decodeWav(raw("talk_permit.wav"))
        val roger = VoicePlayer.decodeWav(raw("roger.wav"))
        assertNotNull(permit); assertNotNull(roger)
        // 44.1 kHz and 22.05 kHz sources, now at 16 kHz: lengths shrink by the rate ratio.
        assertTrue(permit!!.size in 15_000..20_000)
        assertTrue(roger!!.size in 2_000..4_500)
        assertTrue(permit.any { it.toInt() != 0 })
    }

    @Test
    fun `junk is not a tone`() {
        assertNull(VoicePlayer.decodeWav(ByteArray(10)))
        assertNull(VoicePlayer.decodeWav(ByteArray(100)))
    }
}
