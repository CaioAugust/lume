package br.com.lume

import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.*

class VoiceFocusTest {
    private fun block(n: Int, signal: (Double) -> Double): ByteArray {
        val out = ByteArray(FRAME)
        for (i in 0 until FRAME/2) {
            val sample = signal((n*320+i)/16000.0).roundToInt().coerceIn(-32768,32767)
            out[i*2] = sample.toByte()
            out[i*2+1] = (sample shr 8).toByte()
        }
        return out
    }

    @Test fun fanAndHissUnderSoftVoice() {
        for (mode in 1..2) {
            val filter = VoiceFocus(mode)
            val random = Random(9)
            var before = 0.0
            var after = 0.0
            var errors = 0.0
            var reference = 0.0
            var rawErrors = 0.0
            fun syllable(t: Double) = 195*sin(2*PI*365*t)+94*sin(2*PI*730*t)+70*sin(2*PI*1460*t)
            repeat(185) { frame ->
                val mix = block(frame) { t ->
                    140*sin(2*PI*117*t) + 60*sin(2*PI*234*t) + 48*random.nextGaussian() +
                        if (frame >= 160) syllable(t) else 0.0
                }
                if (frame in 100..159) before += energy(mix)
                if (frame > 160) {
                    for (i in 0 until 320) {
                        val sample = ((mix[2*i+1].toInt() shl 8) or (mix[2*i].toInt() and 255))
                        rawErrors += (sample-syllable((frame*320+i)/16000.0)).pow(2)
                    }
                }
                filter.process(mix)
                if (frame in 100..159) after += energy(mix)
                if (frame > 160) {
                    for (i in 0 until 320) {
                        val sample = ((mix[2*i+1].toInt() shl 8) or (mix[2*i].toInt() and 255))
                        val clean = syllable((frame*320+i-160)/16000.0)
                        reference += clean*clean
                        errors += (sample-clean).pow(2)
                    }
                }
            }
            println("mode=$mode noise reduction="+20*log10(before/after)+"dB, SNR="+10*log10(reference/rawErrors)+" to "+10*log10(reference/errors))
            assertTrue(after < before*.45)
            assertTrue(errors < rawErrors*.45)
        }
    }

    @Test fun exactSilenceIsNotNoiseAndFirstSyllableIsPreserved() {
        val filter = VoiceFocus(1)
        repeat(16) {
            val data = ByteArray(FRAME)
            filter.process(data)
            assertTrue(Acoustic.silent(data))
        }
        val data = block(0) { 900*sin(2*PI*400*it) }
        filter.process(data)
        assertTrue(energy(data)>400)
        val end = ByteArray(FRAME)
        filter.process(end)
        assertTrue(energy(end)>400)
        filter.process(end.apply { fill(0) })
        assertTrue(Acoustic.silent(end))
    }
}
