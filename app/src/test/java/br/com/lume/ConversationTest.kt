package br.com.lume

import org.junit.Assert.*
import org.junit.Test

class ConversationTest {
    @Test fun goodbyesEndTheConversation() {
        for (text in listOf("Obrigado", "obrigada, Lume", "Valeu!", "muito obrigado", "ok obrigado", "Tchau", "Lume, só isso",
            "é só isso", "Nada", "pode parar", "Até logo.", "não, obrigada"))
            assertTrue(text, endsConversation(text))
        for (text in listOf("obrigado por me lembrar do remédio amanhã", "qual a previsão para amanhã", "para quanto está o dólar",
            "nada mais justo que um timer de 5 minutos", "lume", "", "até que horas abre o mercado"))
            assertFalse(text, endsConversation(text))
    }
    @Test fun timing() {
        assertEquals(1200L + 45 * 20, readingTime(20))
        assertEquals(7000L, readingTime(2000))
        assertTrue(FOLLOW_UPS in 4..12)
    }
}

class StreamingTest {
    @Test fun firstSentenceCanStartWhileTheRestArrives() {
        val head = "A capital da França é Paris."
        assertNull(firstPhrase("A capital da França é Pa"))
        assertEquals(head, firstPhrase(head+" A segunda frase ainda não term"))
        assertEquals("Claro! O trem já chegou.",firstPhrase("Claro! O trem já chegou. Agora"))
    }
    @Test fun abbreviationsDecimalsAndNetworkBoundaries() {
        assertNull(firstPhrase("O valor do ingresso é 1."))
        assertNull(firstPhrase("A professora é a Dra. Ana"))
        assertNull(firstPhrase("A previsão é de 25,5 graus"))
        assertEquals("A previsão é de 25,5 graus.",firstPhrase("A previsão é de 25,5 graus. Amanhã"))
    }
    @Test fun longOpeningHasAWordBoundary() {
        val paragraph = (1..80).joinToString(" ") { "item$it" }
        val head = requireNotNull(firstPhrase(paragraph))
        assertTrue(head.length in 80..150)
        assertTrue(paragraph.startsWith("$head "))
    }
    @Test fun eventsHandleCommentsMultilineAndEndOfStream() {
        val events = mutableListOf<String>()
        readEvents(": hello\r\nevent: delta\r\ndata: abc\r\ndata: def\r\n\r\ndata: [DONE]\n\ndata: too late".reader().buffered(),events::add)
        assertEquals(listOf("abc\ndef"),events)
        readEvents("data: último".reader().buffered(),events::add)
        assertEquals("último",events.last())
    }
    @Test fun dimmingLeavesSystemUntouched() {
        assertEquals(0,ambientShade(0))
        assertEquals(0,ambientShade(100))
        assertTrue(listOf(5,10,20,40,0).map(::ambientShade).zipWithNext().all { (x,y) -> x > y })
    }
}
