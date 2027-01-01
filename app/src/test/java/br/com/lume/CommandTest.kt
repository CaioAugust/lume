package br.com.lume

import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class CommandTest {
    private val base = ZonedDateTime.parse("2026-12-14T06:10:20-03:00[America/Sao_Paulo]")
    @Test fun phrases() {
        for ((phrase, seconds) in listOf("Lumi, coloque um time de três minutos" to 180,
            "Lume, crie um timer de cinco minutos" to 300, "temporizador de uma hora e vinte e cinco minutos" to 5100,
            "timer de meia hora" to 1800, "inicie uma contagem regressiva de dez segundos" to 10)) {
            val item = requireNotNull(command(phrase, base)) { phrase }
            assertEquals(Kind.TIMER, item.kind)
            assertEquals(base.toInstant().toEpochMilli() + seconds * 1000L, item.due)
        }
    }
    @Test fun alarms() {
        for ((phrase, time) in listOf("coloque um alarme para sete e meia da manhã" to "07:30",
            "criar alarme para às oito horas" to "08:00", "me acorde às seis e quinze da tarde" to "18:15",
            "Lumi, me acorda amanhã às 7h30" to "07:30")) {
            val item = requireNotNull(command(phrase, base)) { phrase }
            assertEquals(time, java.time.Instant.ofEpochMilli(item.due).atZone(base.zone).toLocalTime().toString())
        }
        assertTrue(command("alarme todo dia às 7h",base)!!.daily)
    }
    @Test fun listsAndReminder() {
        assertEquals("pão", command("adicione pão na lista de compras")!!.title)
        val item = command("me lembre de regar as plantas amanhã às sete",base)!!
        assertEquals("regar as plantas",item.title)
        assertEquals(15, java.time.Instant.ofEpochMilli(item.due).atZone(base.zone).dayOfMonth)
    }
    @Test fun routeLocal() {
        val cases = mapOf("Lumi, que horas são?" to Target.TIME, "abra o relógio" to Target.CLOCK,
            "mostra a lista de compras" to Target.SHOP, "inicie o cronômetro" to Target.START,
            "clima" to Target.WEATHER, "pare o cronômetro" to Target.PAUSE,
            "bom dia" to Target.EMOTION, "pause o timer" to Target.PAUSE_TIMER, "fique feliz" to Target.EMOTION,
            "fique triste" to Target.EMOTION, "fique apaixonado" to Target.EMOTION,
            "alarme às trinta" to Target.HELP, "timer três" to Target.HELP, "luz" to Target.UNKNOWN)
        cases.forEach { (text, expected) -> assertEquals(text, expected, route(text, base).target) }
    }
    @Test fun cloudOnlyOnPurpose() {
        assertEquals(Target.SEARCH, route("Lume, pesquise os horários do museu").target)
        assertEquals(Target.AI, route("Gemini, explique o eclipse").target)
        assertEquals(Target.UNKNOWN, route("quem inventou o avião?").target)
        assertEquals(Target.HELP, route("não crie um timer de três minutos").target)
        fun decide(text: String, pending: Request? = null, online: Boolean = true) = settle(route(text), text, pending, online)
        for (text in listOf("você está bem?", "Ei, Lume, tudo bem com você?", "como você está?", "oi", "organização da viagem",
            "Quem inventou o avião?", "me conta uma piada", "estou cansado hoje", "estou cheio de tarefas e sem ânimo", "não crie um timer de três minutos",
            "o que eu faço para o jantar", "gosto muito de você")) {
            val request = decide(text)
            assertEquals(text, Target.AI, request.target)
            assertNull(text, request.prompt)
        }
        for ((text, target) in mapOf("timer de cinco minutos" to Target.CREATE, "me acorde às sete" to Target.CREATE, "que horas são" to Target.TIME,
            "minhas tarefas" to Target.TASKS, "vai chover hoje" to Target.WEATHER, "aumente o volume" to Target.VOLUME, "crie um timer" to Target.HELP,
            "bom dia" to Target.EMOTION, "pause o timer" to Target.PAUSE_TIMER, "abra os ajustes" to Target.SETTINGS)) assertEquals(text, target, decide(text).target)
        // A question of the Lume's is answered, or left behind by another subject.
        val timer = decide("crie um timer")
        assertEquals(Target.CREATE, decide("dois minutos", timer).target)
        assertEquals(Target.HELP, decide("uns minutos", timer).target)
        assertEquals(Target.AI, decide("você está bem?", timer).target)
        assertEquals(Target.HELP, decide("cancela", timer).target)
        assertEquals(Target.HELP, decide("não crie um timer de três minutos", online = false).target)
    }

    @Test fun checklistsAndIncompleteRequestsStayLocal() {
        val full = route("Ei, Lume, monte um checklist de viagem com passaporte, carregador e roupas", base)
        assertEquals(ChecklistCommand.Create("viagem", listOf("passaporte", "carregador", "roupas")), full.checklist)
        val unnamed = route("faça um check list com passaporte e carregador", base)
        assertEquals(LocalFollowUp.ChecklistName, unnamed.followUp)
        assertEquals(LocalFollowUp.ChecklistName, route("crie um checklist pra mim", base).followUp)
        assertEquals(ChecklistCommand.Create("Viagem", listOf("passaporte", "carregador")), resumeLocalRequest(unnamed, "Viagem", base).checklist)
        assertEquals(ChecklistCommand.Open("viagem"), route("abra o checklist da viagem", base).checklist)
        assertEquals(ChecklistCommand.Add("Viagem", listOf("protetor solar")), route("adicione protetor solar ao checklist Viagem", base).checklist)
        assertEquals(ChecklistCommand.Mark("Viagem", "carregador", true), route("marque carregador no checklist Viagem", base).checklist)
        assertEquals(Target.UNKNOWN, route("como criar um checklist de viagem?", base).target)
        assertEquals(Target.SEARCH, route("pesquise um checklist de viagem", base).target)
        val timer = route("coloque um temporizador", base)
        assertEquals(Target.HELP, timer.target)
        assertEquals(base.toInstant().toEpochMilli() + 300_000, resumeLocalRequest(timer, "cinco minutos", base).item?.due)
        assertNull(resumeLocalRequest(timer, "cancela", base).followUp)
        val alarm = route("programe um alarme", base)
        assertEquals(Kind.ALARM, resumeLocalRequest(alarm, "às oito da manhã", base).item?.kind)
        val reminder = route("pode me lembrar de regar as plantas amanhã?", base)
        val saved = resumeLocalRequest(reminder, "às sete", base).item!!
        assertEquals("regar as plantas", saved.title)
        assertEquals(15, java.time.Instant.ofEpochMilli(saved.due).atZone(base.zone).dayOfMonth)
        val title = route("me lembre amanhã às oito", base)
        assertEquals("buscar a encomenda", resumeLocalRequest(title, "buscar a encomenda", base).item?.title)
    }
}
