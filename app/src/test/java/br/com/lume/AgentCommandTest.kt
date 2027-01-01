package br.com.lume

import org.junit.Assert.*
import org.junit.Test

class AgentCommandTest {
    private fun order(text: String) = route(text).takeIf { it.target == Target.AGENT }?.agent
    private fun request(text: String) = (order(text) as? AgentOrder.Ask)?.let { it.text to it.who }

    @Test fun requestsForTheAgent() {
        assertEquals("Planejar o jantar de sexta" to null, request("Ei, Lume, peça ao agente para planejar o jantar de sexta"))
        assertEquals("Planejar o jantar de sexta" to null, request("peça pro agente planejar o jantar de sexta."))
        assertEquals("Criar um lembrete amanhã às 10" to null, request("Peça ao agente para criar um lembrete amanhã às 10"))
        assertEquals("Comparar três air fryers até R$ 500" to "pesquisador", request("peça ao pesquisador para comparar três air fryers até R$ 500"))
        assertEquals("Organizar as compras da semana" to "casa", request("mande o agente da casa organizar as compras da semana"))
        assertEquals("Pesquise uma viagem para Ubatuba" to null, request("agente, pesquise uma viagem para Ubatuba"))
        // What the transcription sometimes hears.
        assertEquals("Planejar o jantar" to null, request("pessoa ao agente para planejar o jantar"))
        assertEquals("Planejar o jantar" to null, request("peça a gente para planejar o jantar"))
        assertEquals("Resumo do meu dia" to "resumo", request("resumo do dia"))
        assertEquals("Resumo do meu dia" to "resumo", request("Lume, me dá o resumo do meu dia"))
    }
    @Test fun aboutTheAgents() {
        for (text in listOf("abra os agentes", "agentes", "abrir o lume agent", "mostre a atividade dos agentes")) assertEquals(text, AgentOrder.Open, order(text))
        for (text in listOf("pare o agente", "cancele a pesquisa do agente")) assertEquals(text, AgentOrder.Stop, order(text))
        for (text in listOf("como está o agente", "o agente já terminou?", "o que o agente está fazendo")) assertEquals(text, AgentOrder.Status, order(text))
    }
    @Test fun othersStayWithLume() {
        for (text in listOf("a gente vai sair amanhã", "fale para a gente uma piada", "quem foi o agente secreto mais famoso", "agente secreto", "que horas são",
            "crie um lembrete para falar com o agente amanhã às 10", "toque Agente Laranja", "pessoas a gente vê todo dia", "qual o clima", "resumo do jogo do Flamengo"))
            assertNull(text, order(text))
    }
    @Test fun answersToAQuestion() {
        val permission = listOf("Sim", "Não")
        assertEquals("Sim", spokenOption("pode sim", permission))
        assertEquals("Não", spokenOption("Não.", permission))
        assertNull(spokenOption("qual o clima", permission))
        val people = listOf("2", "4", "Mais de 4")
        assertEquals("2", spokenOption("duas pessoas", people))
        assertEquals("4", spokenOption("para quatro", people))
        assertEquals("Mais de 4", spokenOption("mais de quatro", people))
        assertEquals("Claude", spokenOption("sim", listOf("Claude", "Parar")))
        assertNull(spokenOption("sim", listOf("Claude", "ChatGPT", "Parar")))
        assertEquals("Parar", spokenOption("não", listOf("Claude", "ChatGPT", "Parar")))
    }
}
