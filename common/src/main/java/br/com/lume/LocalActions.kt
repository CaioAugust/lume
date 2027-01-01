package br.com.lume

import java.time.ZonedDateTime

sealed interface LocalFollowUp {
    data class EntryDetails(val kind: Kind, val title: String = "", val time: String = "") : LocalFollowUp
    data object ChecklistName : LocalFollowUp
    data class ConfirmChecklist(val title: String) : LocalFollowUp
    data class ChecklistDestination(val operation: ChecklistCommand) : LocalFollowUp
    data class ChecklistItems(val id: String) : LocalFollowUp
}

private val createVerb = """(?:crie|cria|criar|faça|faca|faz|fazer|monte|monta|montar|prepare|prepara|organize|salve|anote|adicione|inicie|inicia|iniciar|comece|marque|marca|coloque|coloca|colocar|bote|programe|programa|agende|agendar|defina|configure|quero)"""
private val actionPrefix = """(?:$createVerb (?:para mim |pra mim )?)?(?:um |uma |o |a )?"""
private val checklistWord = """(?:check[ -]?lists?|listas? de verifica[cç][aã]o)"""
private val checkHead = Regex("""^(?:me )?$actionPrefix$checklistWord(?:\s*[:,-]\s*|\s+|$)(.*)$""", RegexOption.IGNORE_CASE)
private val checkOpen = Regex("""^(?:(?:abra|abre|abrir|acesse|acessa|mostre|mostra|ver|quais sao|quais são|quero ver) (?:os |as |o |a )?(?:meus? |minhas? )?|(?:os |as )?(?:meus |minhas ))$checklistWord(?: (.*))?$""", RegexOption.IGNORE_CASE)
private val editItem = Regex("""^(adicione|adiciona|inclua|coloque|marque|marca|conclua|desmarque|desmarca) (.+?)(?: (?:no|na|ao|à|em|do|da) (?:meu |minha |o |a )?$checklistWord(?: (.*))?)?$""", RegexOption.IGNORE_CASE)
private val titled = Regex("""^(?:chamad[oa]|com o nome(?: de)?|com nome(?: de)?|intitulad[oa]|sobre|para|pra|de|da|do)\s+""", RegexOption.IGNORE_CASE)
private val itemsStart = Regex("""(?:^|\s+)(?:com(?: os itens)?\s*[:,-]?\s+|contendo\s+)|\s*:\s*""", RegexOption.IGNORE_CASE)
private val checklistLabel = Regex("""\s*(?:como|por) (?:feito|feita|concluído|concluída|concluido|concluida)$""", RegexOption.IGNORE_CASE)
val cancelsLocal = Regex("""^(?:nao(?:,? obrigad[oa])?|cancel[ae]r?|esquece|deixa pra la|nao precisa|tchau|(?:por enquanto )?so isso|pare|obrigad[oa])$""")
private val confirmsLocal = Regex("""^(?:sim|isso|pode|pode criar|crie|confirma|confirmo|isso mesmo)$""")
private val saysTime = Regex("""\d|\b(?:segundos?|minutos?|horas?|meia|meio|manha|tarde|noite|madrugada|um|uma|dois|duas|tres|quatro|cinco|seis|sete|oito|nove|dez|quinze|vinte|trinta|quarenta|cinquenta)\b""")

/**
 * Who answers. Whatever the Lume does by itself stays here and everything else goes to the Gemini, without asking first.
 * [pending] is the question the Lume had just made: an answer completes it, and another subject leaves it behind.
 * Without a key, a half-understood command is still worth repeating.
 */
fun settle(routed: Request, raw: String, pending: Request? = null, online: Boolean = true, base: ZonedDateTime = ZonedDateTime.now()): Request {
    if (pending != null && (routed.target in setOf(Target.UNKNOWN, Target.EMOTION) || cancelsLocal.matches(clean(raw).simple()))) {
        val next = resumeLocalRequest(pending, raw, base)
        if (!missed(pending, next, raw)) return next
    }
    return when {
        routed.target == Target.UNKNOWN -> Request(Target.AI, value = raw)
        routed.target == Target.HELP && routed.prompt == null && online -> Request(Target.AI, value = raw)
        else -> routed
    }
}

/** True when what was said is not an answer to the question: a time without any time, or neither yes nor no. */
private fun missed(pending: Request, next: Request, raw: String) = when (val asked = pending.followUp) {
    is LocalFollowUp.EntryDetails -> asked.kind in setOf(Kind.TIMER, Kind.ALARM) && next.followUp != null && !saysTime.containsMatchIn(clean(raw).simple())
    is LocalFollowUp.ConfirmChecklist -> next == pending
    else -> false
}

fun itemNames(raw: String): List<String> =
    raw.split(Regex("""[,;\n]+|\s+e\s+""", RegexOption.IGNORE_CASE))
        .map { it.trim().trim('"', '“', '”').take(100) }.filter(String::isNotBlank).distinctBy(String::simple).take(40)

private fun name(raw: String) = raw.trim().replace(titled, "").trim(' ', '"', '“', '”', '.', ',').take(100)

private fun checklist(command: ChecklistCommand) = Request(Target.CHECKLIST, checklist = command)

fun checklistRequest(text: String, active: String? = null): Request? {
    checkOpen.matchEntire(text)?.let { return checklist(ChecklistCommand.Open(name(it.groupValues[1]))) }
    editItem.matchEntire(text)?.let {
        val explicit = it.groups[3] != null || Regex("""\s(?:no|na|ao|à|em|do|da) (?:meu |minha )?$checklistWord$""", RegexOption.IGNORE_CASE).containsMatchIn(text)
        if (explicit || active != null) {
            val subject = name(it.groupValues[3]).ifBlank { active.orEmpty() }
            val item = it.groupValues[2].replace(checklistLabel, "").trim().take(100)
            return when (it.groupValues[1].simple()) {
                "marque", "marca", "conclua" -> checklist(ChecklistCommand.Mark(subject, item, true))
                "desmarque", "desmarca" -> checklist(ChecklistCommand.Mark(subject, item, false))
                else -> checklist(ChecklistCommand.Add(subject, itemNames(it.groupValues[2])))
            }
        }
    }
    val match = checkHead.matchEntire(text) ?: return null
    val explicit = Regex("""^(?:me )?$createVerb\b""").containsMatchIn(text.simple())
    val details = match.groupValues[1]
    if (!explicit && details.isBlank()) return checklist(ChecklistCommand.Open(""))
    val separator = itemsStart.find(details)
    val title = name(if (separator == null) details else details.substring(0, separator.range.first))
    val items = separator?.let { itemNames(details.substring(it.range.last + 1)) }.orEmpty()
    if (title.isBlank()) return Request(Target.HELP, prompt = "Qual é o nome do checklist?",
        followUp = LocalFollowUp.ChecklistName).let { request ->
        // Retain dictated items while asking for the title.
        if (items.isEmpty()) request else request.copy(checklist = ChecklistCommand.Create("", items))
    }
    if (!explicit && items.isEmpty()) {
        return Request(Target.HELP, prompt = "Quer abrir ou criar o checklist “$title”? Diga “abrir” ou “criar”.",
            followUp = LocalFollowUp.ConfirmChecklist(title))
    }
    return checklist(ChecklistCommand.Create(title, items))
}

private val incomplete = Regex("""^$actionPrefix(timer|taimer|temporizador|contagem regressiva|alarme|despertador|lembrete|tarefa|compras?)(?: (.*))?$""")
private val personalReminder = Regex("""^(?:me lembr(?:a|e|ar)|me avis(?:a|e|ar)|lembre-me)(?: (.*))?$""")
private val timeStart = """(?:\d|uma?\b|dois\b|duas\b|tres\b|quatro\b|cinco\b|seis\b|sete\b|oito\b|nove\b|dez\w*\b|onze\b|doze\b|treze\b|catorze\b|quatorze\b|quinze\b|vinte\b|meia\b|meio\b)"""
private val reminderTime = Regex("""(?:^| )(?:amanha\b|hoje\b|daqui\b|(?:as|em) (?=$timeStart))""")
private val labelPrefix = Regex("""^(?:de|para|pra|sobre) """, RegexOption.IGNORE_CASE)
private val timePrefix = Regex("""^(?:de|para|pra|por|em) """, RegexOption.IGNORE_CASE)
private val localManagement = Regex("""^(?:cancele|cancela|exclua|apague|apaga|remova|mude|altere|edite|conclua|marque|adicione|inclua|registre|salve|programe|agende|desmarque|montar|monte|prepare|fazer|faca|faz|criar|cria|crie)\b.*\b(timers?|temporizadores?|alarmes?|despertadores?|lembretes?|tarefas?|check[ -]?lists?|listas? de (?:compras|tarefas|verificacao))\b""")

fun localAction(text: String, base: ZonedDateTime): Request? {
    checklistRequest(text)?.let { return it }
    val words = text.simple()
    val listTopic = Regex("""^(?:me )?$createVerb (?:para mim |pra mim )?(?:uma |a )?lista(?: (.+))?$""")
        .matchEntire(words)
    if (listTopic != null) {
        return when (val topic = name(text.substring(listTopic.groups[1]?.range?.first ?: text.length))) {
            "" -> Request(Target.HELP, prompt = "Qual é o nome do checklist?", followUp = LocalFollowUp.ChecklistName)
            "compras" -> Request(Target.SHOP)
            "tarefas" -> Request(Target.TASKS)
            else -> Request(Target.HELP, prompt = "Quer criar o checklist “$topic” na Agenda?",
                followUp = LocalFollowUp.ConfirmChecklist(topic))
        }
    }
    if (Regex("""^(?:agende|agendar|programe|programar|bote|defina) um alarme """).containsMatchIn(words)) {
        command(text.replaceBefore(' ', "coloque"), base)?.let { return Request(Target.CREATE, it) }
    }
    val wake = Regex("""^(?:me acord(?:a|e|ar)|me despert(?:a|e|ar)|acorde me)(?: (.*))?$""").matchEntire(words)
    if (wake != null) return resolveEntry(LocalFollowUp.EntryDetails(Kind.ALARM), wake.groupValues[1], base)
    val personal = personalReminder.matchEntire(words)
    val match = incomplete.matchEntire(words)
    if (match != null || personal != null) {
        val kind = when (match?.groupValues?.get(1)) {
            "alarme", "despertador" -> Kind.ALARM
            "tarefa" -> Kind.TASK
            "compra", "compras" -> Kind.SHOP
            "lembrete", null -> Kind.REMINDER
            else -> Kind.TIMER
        }
        val tail = (personal?.groups?.get(1) ?: match?.groups?.get(2))?.let { text.substring(it.range.first) }.orEmpty()
        if (kind != Kind.REMINDER) return resolveEntry(LocalFollowUp.EntryDetails(kind), tail, base)
        val temporal = reminderTime.find(tail.simple())?.range?.first
        val title = (temporal?.let { tail.take(it) } ?: tail).trim().replace(labelPrefix, "").trim()
        val time = temporal?.let { tail.substring(it).trim() }.orEmpty()
        return resolveEntry(LocalFollowUp.EntryDetails(kind, title, time), "", base)
    }
    val requested = localManagement.find(words)?.groupValues?.get(1) ?: return null
    return Request(Target.HELP, prompt = "Qual ação você quer fazer com $requested? Você pode pedir para abrir no Lume e escolher na tela.")
}

fun askFor(next: LocalFollowUp.EntryDetails): Request {
    val message = when (next.kind) {
        Kind.TIMER -> "Qual é a duração do timer? Por exemplo, cinco minutos."
        Kind.ALARM -> "Que horas devo tocar o alarme?"
        Kind.REMINDER -> if (next.title.isBlank()) "Do que devo lembrar?"
            else if (next.time.isBlank()) "Quando devo lembrar de “${next.title}”?"
            else "Que horas devo lembrar de “${next.title}”?"
        Kind.TASK -> "Qual tarefa você quer adicionar?"
        Kind.SHOP -> "Qual item você quer adicionar à lista de compras?"
    }
    return Request(Target.HELP, prompt = message, followUp = next)
}

private fun resolveEntry(next: LocalFollowUp.EntryDetails, answer: String, base: ZonedDateTime): Request {
    val text = answer.trim()
    val item = when (next.kind) {
        Kind.TIMER -> parseDuration(text.replace(timePrefix, ""))?.let {
            Entry(Kind.TIMER, "Timer", base.toInstant().toEpochMilli() + it)
        }
        Kind.ALARM -> command("alarme $text", base)
        Kind.TASK, Kind.SHOP -> text.takeIf(String::isNotBlank)?.let { Entry(next.kind, it.take(100)) }
        Kind.REMINDER -> {
            val title = next.title.ifBlank { text.replace(labelPrefix, "").trim() }
            val whenText = if (next.title.isBlank()) next.time else listOf(
                next.time.takeIf { it.simple() in setOf("amanha", "hoje") }.orEmpty(), text
            ).filter(String::isNotBlank).joinToString(" ").ifBlank { next.time }
            val supplied = whenText.replace(Regex("""^daqui (?=\d|[a-záéíóú])(?!(?:a) )""", RegexOption.IGNORE_CASE), "daqui a ")
            val timed = if (Regex("""^(?:em|daqui a|amanha|hoje|as)\b""").containsMatchIn(supplied.simple()))
                supplied else "às $supplied"
            if (title.isNotBlank() && supplied.isNotBlank()) {
                command("lembrete de $title $timed", base)?.let { return Request(Target.CREATE, it) }
            }
            val day = whenText.substringBefore(' ').takeIf { it.simple() in setOf("amanha", "hoje") }.orEmpty()
            return askFor(next.copy(title = title.take(100), time = if (title.isBlank()) whenText else day))
        }
    }
    return item?.let { Request(Target.CREATE, it) } ?: askFor(next)
}

fun resumeLocalRequest(pending: Request, raw: String, base: ZonedDateTime = ZonedDateTime.now()): Request {
    val text = clean(raw, keepCommas = true)
    if (cancelsLocal.matches(text.simple())) return Request(Target.HELP, prompt = "Tudo bem, cancelei o pedido.")
    return when (val next = pending.followUp) {
        is LocalFollowUp.EntryDetails -> resolveEntry(next, text, base)
        LocalFollowUp.ChecklistName -> name(text).takeIf(String::isNotBlank)?.let { title ->
            checklist(ChecklistCommand.Create(title, (pending.checklist as? ChecklistCommand.Create)?.items.orEmpty()))
        } ?: pending
        is LocalFollowUp.ConfirmChecklist -> when {
            text.simple() in setOf("abra", "abrir", "abre", "ver") -> checklist(ChecklistCommand.Open(next.title))
            confirmsLocal.matches(text.simple()) || text.simple() in setOf("criar", "cria") -> checklist(ChecklistCommand.Create(next.title))
            else -> pending
        }
        is LocalFollowUp.ChecklistDestination -> {
            val title = name(text)
            if (title.isBlank()) return pending
            when (val operation = next.operation) {
                is ChecklistCommand.Add -> checklist(operation.copy(title = title))
                is ChecklistCommand.Mark -> checklist(operation.copy(title = title))
                else -> pending
            }
        }
        is LocalFollowUp.ChecklistItems -> itemNames(text).takeIf(List<String>::isNotEmpty)?.let { items ->
            checklist(ChecklistCommand.Add(next.id, items))
        } ?: pending
        null -> pending
    }
}
