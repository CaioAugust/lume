package br.com.lume

import org.junit.Assert.*
import org.junit.Test

class NoticeTest {
    @Test fun openingVerbsKeepTheFullPage() {
        for (text in listOf("abra o clima", "Abrir tarefas", "Lume, abra os lembretes", "acesse a lista de compras", "ir para timers"))
            assertTrue(text, opensApp(text))
        for (text in listOf("qual é o clima", "tarefas", "como está o tempo", "quais são as tarefas", "mostre os timers", "abacaxi"))
            assertFalse(text, opensApp(text))
    }
    @Test fun cardsLeaveButNotTooSoon() {
        assertEquals(9000L, noticeHold(null, false))
        assertEquals(9000L, noticeHold("Ok.", false))
        assertEquals(20000L, noticeHold("x".repeat(400), false))
        assertTrue(noticeHold("Agora faz 25 graus em São Paulo, céu limpo.", false) in 9000L..12000L)
        assertEquals(30000L, noticeHold("Ok.", true))
    }
    @Test fun spokenDurations() {
        assertEquals("5 minutos", spokenDuration(300000))
        assertEquals("1 minuto e 30 segundos", spokenDuration(90000))
        assertEquals("1 hora e 15 minutos", spokenDuration(4500000 - 400))
        assertEquals("2 horas", spokenDuration(7200000))
        assertEquals("1 segundo", spokenDuration(1))
        assertEquals("0 segundos", spokenDuration(-5))
    }
    @Test fun answersSayWhatTheCardShows() {
        val at = 1_000_000L
        assertEquals("Pronto, timer de 5 minutos.", createdSpeech(Entry(Kind.TIMER, "Timer", at + 300000), at))
        assertEquals("Adicionei “Comprar pão” às tarefas.", createdSpeech(Entry(Kind.TASK, "Comprar pão"), at))
        assertEquals("Faltam 2 minutos no timer.", listSpeech(Kind.TIMER, listOf(Entry(Kind.TIMER, "Timer", at + 120000)), at))
        assertEquals("Timer pausado, faltam 45 segundos.", listSpeech(Kind.TIMER, listOf(Entry(Kind.TIMER, "Timer", paused = 45000)), at))
        assertEquals("Você tem 1 tarefa: Caminhar.", listSpeech(Kind.TASK, listOf(Entry(Kind.TASK, "Caminhar"))))
        assertEquals("Sua lista de compras tem 2 itens.", listSpeech(Kind.SHOP, listOf(Entry(Kind.SHOP, "Leite"), Entry(Kind.SHOP, "Pão"))))
        assertEquals("Nenhum alarme marcado.", listSpeech(Kind.ALARM, emptyList()))
        val weather = Forecast("São Paulo", 25, 27, 0, false, emptyList())
        assertEquals("Agora faz 25 graus em São Paulo, céu limpo.", weatherSpeech(weather))
    }
    @Test fun pendingSkipsDoneAndSortsBySoonest() {
        val entries = listOf(Entry(Kind.TASK, "Feita", done = true), Entry(Kind.TASK, "Aberta"),
            Entry(Kind.ALARM, "Tarde", 2000), Entry(Kind.ALARM, "Cedo", 1000), Entry(Kind.ALARM, "Sem hora"),
            Entry(Kind.TIMER, "Pausado", paused = 5000), Entry(Kind.TIMER, "Correndo", 9000))
        assertEquals(listOf("Aberta"), pending(Kind.TASK, entries).map { it.title })
        assertEquals(listOf("Cedo", "Tarde"), pending(Kind.ALARM, entries).map { it.title })
        assertEquals(listOf("Correndo", "Pausado"), pending(Kind.TIMER, entries).map { it.title })
    }
}
