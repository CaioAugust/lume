package br.com.lume

private val opening = Regex("""^(?:lume,? )?(?:abrir|abra|abre|ir para|va para|acesse|acessa|acessar|entre em|entrar em)\b""")
/** "Abra as tarefas" asks for the app; "quais são as tarefas" only for the answer. */
fun opensApp(text: String) = opening.containsMatchIn(text.trim().simple())

fun spokenDuration(ms: Long): String {
    val sec = (ms.coerceAtLeast(0) + 999) / 1000
    val (h, m, s) = Triple(sec / 3600, sec / 60 % 60, sec % 60)
    fun unit(n: Long, one: String, many: String) = if (n == 1L) "1 $one" else "$n $many"
    val parts = listOfNotNull(
        unit(h, "hora", "horas").takeIf { h > 0 },
        unit(m, "minuto", "minutos").takeIf { m > 0 },
        unit(s, "segundo", "segundos").takeIf { s > 0 && h == 0L })
    return if (parts.isEmpty()) "0 segundos" else parts.joinToString(" e ")
}

private fun Long.spokenAt() = day().let { if (it.contains('/')) "em $it" else it.lowercase(pt) } + " às " + fmt("HH:mm")

fun createdSpeech(item: Entry, since: Long) = when (item.kind) {
    Kind.TIMER -> "Pronto, timer de ${spokenDuration(item.due - since)}."
    Kind.ALARM -> "Alarme marcado para ${item.due.spokenAt().removePrefix("em ")}" + if (item.daily) ", todos os dias." else "."
    Kind.REMINDER -> "Vou te lembrar ${item.due.spokenAt()}: ${item.title}."
    Kind.TASK -> "Adicionei “${item.title}” às tarefas."
    Kind.SHOP -> "Adicionei “${item.title}” à lista de compras."
}

/** What a card lists for a kind, soonest first; done items are left for the full page. */
fun pending(kind: Kind, entries: List<Entry>) = entries.filter { it.kind == kind && !it.done }.let { list ->
    when (kind) {
        Kind.TIMER -> list.sortedBy { if (it.paused > 0) Long.MAX_VALUE else it.due }
        Kind.ALARM, Kind.REMINDER -> list.filter { it.due > 0 }.sortedBy { it.due }
        else -> list
    }
}

fun listSpeech(kind: Kind, items: List<Entry>, at: Long = now()): String {
    val n = items.size
    val first = items.firstOrNull()
    return when (kind) {
        Kind.TASK -> when (n) { 0 -> "Nenhuma tarefa pendente."; 1 -> "Você tem 1 tarefa: ${first!!.title}."; else -> "Você tem $n tarefas pendentes." }
        Kind.SHOP -> when (n) { 0 -> "Sua lista de compras está vazia."; 1 -> "Na lista de compras: ${first!!.title}."; else -> "Sua lista de compras tem $n itens." }
        Kind.TIMER -> when {
            first == null -> "Nenhum timer ativo."
            n > 1 -> "Você tem $n timers."
            first.paused > 0 -> "Timer pausado, faltam ${spokenDuration(first.paused)}."
            else -> "Faltam ${spokenDuration(first.due - at)} no timer."
        }
        Kind.ALARM -> if (first == null) "Nenhum alarme marcado." else "Próximo alarme ${first.due.spokenAt()}."
        Kind.REMINDER -> if (first == null) "Nenhum lembrete marcado." else "Próximo lembrete ${first.due.spokenAt()}: ${first.title}."
    }
}

fun weatherSpeech(f: Forecast) = "Agora faz ${f.current} graus em ${f.city}, ${condition(f.code).lowercase(pt)}."

/** How long a reply shown without voice stays before the Lume listens again: time to read it. */
fun readingTime(characters: Int) = (1200L + characters * 45L).coerceAtMost(7000L)

/** How long Conversa stays with nobody talking, from the last word or touch, before it goes home. A long answer
 *  that was not read aloud needs longer. */
fun chatRest(characters: Int) = maxOf(45_000L, characters * 60L)

/** Automatic turns in a row before the Lume waits for "Lume" again: a TV must not keep it talking. */
const val FOLLOW_UPS = 8

private val thanks = Regex("""^((nao|ok|beleza|certo|ta|ta bom|tudo bem|perfeito|show) )?(muito )?(obrigad[oa]|brigad[oa]|valeu)( (lume|mesmo|viu|por tudo))*$""")
private val farewells = setOf("tchau", "ate logo", "ate mais", "ate amanha", "ate depois", "so isso", "e so isso", "era so isso",
    "nada", "nada nao", "pode parar", "para", "parar", "chega", "deixa pra la", "esquece", "nao precisa", "tudo certo",
    "encerrar", "encerrar conversa", "sair", "fim")

/** "Obrigado", "tchau", "só isso": the user is done, so the Lume stops listening after replying. */
fun endsConversation(text: String): Boolean {
    val s = text.simple().replace(Regex("[,.!?;:]"), " ").replace(Regex("\\s+"), " ").trim()
        .removePrefix("lume ").removeSuffix(" lume").trim()
    return s.isNotEmpty() && (thanks.matches(s) || s in farewells)
}
