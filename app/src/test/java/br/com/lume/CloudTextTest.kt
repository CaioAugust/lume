package br.com.lume

import org.junit.Assert.*
import org.junit.Test

class CloudTextTest {
    private class Live(private val text: String?, private val after: Long, override val open: Boolean = true) : StreamingTranscript {
        private val start = System.nanoTime()
        private fun past() = (System.nanoTime() - start) / 1_000_000
        override fun feed(bytes: ByteArray, from: Int) = Unit
        override fun end() = Unit
        override fun close() = Unit
        override fun await(timeoutMs: Long): String? {
            if (!open) return null
            Thread.sleep((after - past()).coerceIn(0, timeoutMs))
            return text.takeIf { past() >= after }
        }
    }
    private fun timed(block: () -> CloudText): Pair<CloudText, Long> {
        val start = System.nanoTime()
        return block() to (System.nanoTime() - start) / 1_000_000
    }

    @Test fun theFinalTextWinsWhenItComesInTime() {
        val (heard, took) = timed { cloudText(Live("Qual é o clima?", 200), { "Qual é" }) { error("not needed") } }
        assertEquals("Qual é o clima?", heard.text); assertTrue("$took ms", took < 450)
    }
    @Test fun aWholeRequestDoesNotWaitForTheFinalText() {
        val (heard, took) = timed { cloudText(Live(null, 9000), { "Qual o clima" }) { error("not needed") } }
        assertEquals("Qual o clima", heard.text); assertTrue("$took ms", took < 550)
    }
    @Test fun aFallenConnectionSendsTheRecordingAtOnce() {
        val (heard, took) = timed { cloudText(Live(null, 0, open = false), { "" }) { Thread.sleep(300); "Toque Tim Maia" } }
        assertEquals("Toque Tim Maia", heard.text); assertEquals("reserva", heard.source); assertTrue("$took ms", took < 650)
    }
    @Test fun whatGeminiAlreadySaidIsNeverThrownAway() {
        val (heard, took) = timed { cloudText(Live(null, 9000), { "Quem foi Santos Dumont" }) { throw ServiceError("offline") } }
        assertEquals("Quem foi Santos Dumont", heard.text); assertTrue("$took ms", took < 1900)
    }
    @Test fun withoutAnyAnswerTheDeviceTries() {
        val (heard, took) = timed { cloudText(Live(null, 0, open = false), { "" }) { throw ServiceError("offline") } }
        assertNull(heard.text); assertTrue("$took ms", took < 400)
        assertEquals("", cloudText(Live(null, 0, open = false), { "" }) { "" }.text)
    }
    @Test fun wholeRequests() {
        for (said in listOf("Qual o clima?", "Como está o tempo", "Que horas são", "Pause a música", "Me fala o clima", "Qual o clima lá fora?"))
            assertTrue(said, wholeCommand(said))
        for (said in listOf("", "Qual o clima em", "Crie um timer de", "Quem foi Santos Dumont", "Toque", "Lembre de comprar pão"))
            assertFalse(said, wholeCommand(said))
    }
}
