package br.com.lume

/** What was asked about Lume Agents. */
sealed interface AgentOrder {
    /** [who]: the id of the agent that was named, or null for them to choose. */
    data class Ask(val text: String, val who: String? = null) : AgentOrder
    data object Open : AgentOrder
    data object Stop : AgentOrder
    data object Status : AgentOrder
}

private const val AGENT_NAME = """(agente da casa|agente de pesquisas?|agente (?:do |de )?resumo|agentes?|agents?|ajente|pesquisador|a gente)"""
/** "Peça ao agente para…". The comma and the "para" are optional because the transcription often drops them. */
private val order = Regex("""^(?:(?:pec[ao]|pessa|pede|pedir|mand[ae]|fal[ae]|diga|diz|chame|chama|use|usa|pessoa(?= ao? agente)) )(?:(?:ao|a|pro|para o|pra o|com o|o) )?(?:(?:meu|lume) )?$AGENT_NAME(?:[,:]? (?:para|pra|que) |[,:] | )(.+)$""")
private val called = Regex("""^(?:o )?(agente|agent|ajente|pesquisador)[,:]? ((?:pesquis|procur|busqu|busc|planej|compar|organiz|cri[ae]|mont|fac?[ac]|vej|descubr|prepar|resum|list|encontr|ach|calcul|escolh|sugir|coloqu|coloc|anot|me ).+)$""")
private val opens = Regex("""^(?:(?:abr[ae]|abrir|mostr[ae]|ver|veja|ir para|acesse) )?(?:os |o |a )?(?:meus |lume )?(?:agentes?|agents?|app (?:de |dos )?agentes?|aplicativo (?:de |dos )?agentes?|atividades? dos? agentes?)$""")
private val stops = Regex("""^(?:pare|para|parar|cancel[ae]|cancelar|interromp[ae])(?: de)? (?:o |a |os )?(?:agentes?|pesquisador|(?:tarefa|pesquisa) do agente)$""")
private val asks = Regex("""^(?:(?:como (?:esta|ta|vai|anda)|cade|e) (?:o |a )?(?:agente|pesquisador|(?:tarefa|pesquisa) do agente)|(?:o )?(?:agente|pesquisador) (?:ja )?(?:terminou|acabou)|o que (?:e que )?o agente (?:esta|ta) fazendo)$""")
private val summary = Regex("""^(?:(?:fac?[ac]|faz|me d[ae]|mostr[ae]|quero|qual e) )?(?:o |um )?(?:meu )?resumo d[eo] (?:meu )?(?:dia|hoje)$""")

fun agentCommand(text: String): AgentOrder? {
    val s = text.simple()
    if (summary.matches(s)) return AgentOrder.Ask("Resumo do meu dia", "resumo")
    if (stops.matches(s)) return AgentOrder.Stop
    if (asks.matches(s)) return AgentOrder.Status
    if (opens.matches(s)) return AgentOrder.Open
    val match = order.matchEntire(s) ?: called.matchEntire(s) ?: return null
    val name = match.groupValues[1]
    // "Fala a gente se vê amanhã": "a gente" is the agent only in a request to someone.
    if (name == "a gente" && !Regex("""^(?:pec[ao]|pessa|pede|mand[ae]) .*a gente,? (?:para|pra) """).containsMatchIn(s)) return null
    // The request keeps its accents and capitals. Without them the text has the same length.
    val request = (if (s.length <= text.length && text.take(s.length).simple().length == s.length) text.substring(match.groups[2]!!.range.first) else match.groupValues[2])
        .trim(' ', ',', ':')
    if (request.length < 3) return null
    return AgentOrder.Ask(request.replaceFirstChar { it.uppercase() }, when {
        "pesquisa" in name || name == "pesquisador" -> "pesquisador"
        "casa" in name -> "casa"
        "resumo" in name -> "resumo"
        else -> null
    })
}
