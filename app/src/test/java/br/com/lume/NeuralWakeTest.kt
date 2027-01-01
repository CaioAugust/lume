package br.com.lume

import org.junit.Assert.*
import org.junit.Test

class NeuralWakeTest {
    @Test fun spectrumMatchesTheTraining() {
        // Two tones, and what treino/rede.py gives for them.
        val sound = FloatArray(CallSpectrum.LENGTH) {
            Math.rint(3000 * Math.sin(2 * Math.PI * 440 * it / 16000) + 800 * Math.sin(2 * Math.PI * 2500 * it / 16000)).toFloat()
        }
        val row = FloatArray(CallSpectrum.BANDS)
        CallSpectrum().row(sound, 0, row, 0)
        for ((band, value) in mapOf(0 to 9.7987f, 7 to 21.2869f, 8 to 14.2774f, 20 to 5.7846f, 21 to 7.6582f, 39 to 5.0781f))
            assertEquals("faixa $band", value, row[band], .01f)
    }

    private fun sound(level: Int, seconds: Double) = List((seconds * 50).toInt()) { f ->
        ByteArray(FRAME).also { b -> for (i in 0 until FRAME / 2) {
            val v = if ((f * FRAME / 2 + i) / 20 % 2 == 0) level else -level
            b[i * 2] = v.toByte(); b[i * 2 + 1] = (v shr 8).toByte()
        } }
    }

    @Test fun twoStepsHaveToAgree() {
        fun wakes(vararg scores: Float): Int {
            var n = 0
            val wake = NeuralWake({ _, _ -> scores.getOrElse(n++) { -5f } }, 1)
            return sound(2000, 1.0).count { wake.accept(it) }
        }
        assertEquals(0, wakes(-5f, -5f, 3f, -5f))
        assertEquals(1, wakes(-5f, -5f, 3f, 3f, 3f))
    }

    @Test fun quietRoomSkipsTheModel() {
        var calls = 0
        val wake = NeuralWake({ _, _ -> calls++; -5f }, 1)
        for (frame in sound(20, 20.4)) wake.accept(frame)
        assertTrue("trabalho ${wake.work}%", wake.work < 25)
        // The model sees the sound again as soon as there is some, including the step before.
        calls = 0
        for (frame in sound(3000, .08)) wake.accept(frame)
        assertEquals(2, calls)
    }

    @Test fun sensitivityMovesTheLimit() {
        val shifts = (0..3).map { NeuralWake.shift(it) }
        assertEquals(0f, shifts[1])
        assertTrue(shifts.zipWithNext().all { (a, b) -> a > b })
    }

    @Test fun requestAfterTheCall() {
        assertEquals("que horas são?", stripCall("Ei, Lume, que horas são?"))
        assertEquals("Coloque um timer de cinco minutos", stripCall("Ei Lume Coloque um timer de cinco minutos"))
        assertEquals("abra a música", stripCall("lume abra a música"))
        assertEquals("", stripCall("Ei, Lume!"))
        assertEquals("", stripCall("hey lume"))
        assertEquals("aumente o volume", stripCall("aumente o volume"))
        assertEquals("Lúcia chegou", stripCall("Lúcia chegou"))
    }

    @Test fun geminiTextWinsOverOfflineGuess() {
        assertEquals("que horas são", bestTranscript("que horas são", "e ora solo"))
        // Gemini heard silence: an offline word from noise is dropped unless it is a known request.
        assertEquals("", bestTranscript("", "a casa"))
        assertEquals("que horas são", bestTranscript("", "que horas são"))
        // No answer from Gemini: the offline text is all there is.
        assertEquals("a casa", bestTranscript(null, "a casa"))
        assertNull(bestTranscript(null, ""))
        assertTrue(instantCommand("Que horas são"))
        assertFalse(instantCommand("que horas são em Tóquio"))
    }

    @Test fun gapsAreSkipped() {
        val voice = ByteArray(40 * FRAME) { if (it % 2 == 1) 4 else 0 }
        val holey = voice.copyOf().also { it.fill(0, 10 * FRAME, 14 * FRAME) }
        assertEquals(36 * FRAME, Acoustic.withoutGaps(holey).size)
        assertTrue(Acoustic.silent(ByteArray(FRAME)))
        assertFalse(Acoustic.silent(voice))
    }
}
