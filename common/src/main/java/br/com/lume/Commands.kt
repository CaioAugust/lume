package br.com.lume

import java.time.ZonedDateTime

private val numbers = "zero um dois tres quatro cinco seis sete oito nove dez onze doze treze quatorze quinze dezesseis dezessete dezoito dezenove".split(" ")
    .mapIndexed { i, word -> word to i }.toMap() +
    mapOf("uma" to 1, "duas" to 2, "catorze" to 14, "vinte" to 20, "trinta" to 30, "quarenta" to 40,
        "cinquenta" to 50, "sessenta" to 60, "setenta" to 70, "oitenta" to 80, "noventa" to 90, "cem" to 100)

fun numerical(s: String): String = s.replace(Regex("""\b[a-z]+\b""")) { numbers[it.value]?.toString() ?: it.value }
    .replace(Regex("""\b([2-9])0 e ([1-9])\b""")) { it.groupValues[1] + it.groupValues[2] }

private val quantity = Regex("""(\d{1,5})\s*(horas?|h|minutos?|min|m|segundos?|seg|s)\b""")
fun parseDuration(input: String): Long? {
    val s = numerical(input.simple().replace("meia hora", "30 minutos").replace("hora e meia", "hora e 30 minutos"))
    if (s.replace(quantity, "").replace(Regex("""\be\b"""), "").isNotBlank()) return null
    val seconds = quantity.findAll(s).sumOf {
        it.groupValues[1].toLong() * when (it.groupValues[2].first()) {
            'h' -> 3600
            'm' -> 60
            else -> 1
        }
    }
    return (seconds * 1000).takeIf { seconds in 1..359999 }
}

fun clean(raw: String, keepCommas: Boolean = false) = stripCall(raw).trim().trimEnd('.', '!', '?', ',')
    .replace(if (keepCommas) Regex("""\s+""") else Regex("""[,\s]+"""), " ")
    .replace(Regex("""^(?:(?:oi |ei |ola |olá )?(?:lume|lumi) |por favor |você pode |voce pode |poderia |pode |quero que voc[eê] |eu quero que voc[eê] |gostaria de )+""", RegexOption.IGNORE_CASE), "")
    .replace(Regex("""^(?:será que |sera que )?(?:você consegue |voce consegue |consegue |(?:eu )?quero (?!ouvir )|me diga |me diz |me fale |me fala |me mostre |me mostra )""",RegexOption.IGNORE_CASE), "")
    .replace(Regex(""" (?:por favor|pra mim|para mim)$""", RegexOption.IGNORE_CASE), "").trim()

private val create = """(?:(?:coloca pra mim|coloque para mim|faz pra mim|cria pra mim|crie para mim|coloque pra mim|inicie|inicia|iniciar|comece|comeca|cria|criar|crie|coloca|coloque|colocar|bota|bote|ative|ativa|programa|programe|configure|configura|marque|marca|defina|define|adicionar?|adicione|faca|faz|ligue|liga) )?(?:um |uma |o |a )?"""
private val timerName = """(?:timers?|time|taimer|temporizador|contagem regressiva)"""
private fun at(s: String, base: ZonedDateTime): Long? {
    val tomorrow = "amanha" in s
    val normalized = numerical(s.replace("amanha", "").replace("hoje", "").trim().replace(Regex(""" +"""), " ")
        .replace("meio-dia", "12").replace("meia-noite", "0").replace("meio dia", "12").replace("meia noite", "0").replace("e meia", "e 30"))
    val match = Regex("""(?:(?:para|pra) )?(?:as |a )?(\d{1,2})(?:(?:[:h]|(?: horas?)? e )(\d{1,2}))?(?:h| horas?| minutos?)?(?: (?:da|de) (manha|tarde|noite|madrugada))?""")
        .matchEntire(normalized) ?: return null
    var hour = match.groupValues[1].toInt()
    val minute = match.groupValues[2].toIntOrNull() ?: 0
    if (hour > 23 || minute > 59) return null
    when (match.groupValues[3]) {
        "tarde", "noite" -> if (hour < 12) hour += 12
        "manha", "madrugada" -> if (hour == 12) hour = 0
    }
    val target = nextTime(hour, minute, tomorrow, base)
    return target.takeUnless { "hoje" in s && java.time.Instant.ofEpochMilli(it).atZone(base.zone).dayOfYear != base.dayOfYear }
}

fun command(raw: String, base: ZonedDateTime = ZonedDateTime.now()): Entry? {
    val original = clean(raw).replace(Regex(""" (?:pra mim|para mim)$""", RegexOption.IGNORE_CASE), "")
    val s = original.simple()
    if (s.length != original.length) return null
    val ms = base.toInstant().toEpochMilli()
    fun label(group: MatchGroup) = original.substring(group.range).trim().take(100)
    Regex("""(?:marque|marca|conte|conta|cronometre|cronometra|coloca|coloque) (.+?)(?: (?:no|de) $timerName)?""").matchEntire(s)?.let {
        parseDuration(it.groupValues[1])?.let { duration -> return Entry(Kind.TIMER, "Timer", ms+duration) }
    }
    Regex("""(?:me lembre|me lembra|me avise|lembre-me) (daqui a|em|amanha as|hoje as|as) (.+?) (?:de|para) (.+)""").matchEntire(s)?.let {
        val (whenAt,time) = it.destructured
        val due = if (whenAt == "em" || whenAt == "daqui a") parseDuration(time)?.plus(ms) else at("$whenAt $time",base)
        return due?.let { d -> Entry(Kind.REMINDER,label(it.groups[3]!!),d) }
    }
    Regex("""(?:adicione|adiciona|coloque|coloca|inclua|anote|anota|poe) (?:na |nas |a |as )(?:minha |minhas )?(?:lista de )?(compras|tarefas)[ :]+(.+)""").matchEntire(s)?.let {
        return Entry(if (it.groupValues[1] == "compras") Kind.SHOP else Kind.TASK,label(it.groups[2]!!))
    }
    Regex(create + """$timerName(?: de| para| pra| por| em)? (.+)""").matchEntire(s)?.let {
        return parseDuration(it.groupValues[1])?.let { delay -> Entry(Kind.TIMER, "Timer", ms + delay) }
    }
    Regex(create + """(?:alarme|despertador|me acorde|me acorda|me desperte|acorde me) (.+)""").matchEntire(s)?.let {
        val time = it.groupValues[1].replace("todos os dias", "").replace("todo dia", "").trim()
        val due = if (time.startsWith("daqui a ")) parseDuration(time.removePrefix("daqui a "))?.plus(ms) else at(time, base)
        return due?.let { d -> Entry(Kind.ALARM, "Alarme", d, daily = time != it.groupValues[1]) }
    }
    Regex(create + """(?:me lembr[ae]|lembre-me|lembrete|me avise)(?: de| para)? (.+?) (daqui a|em|amanha|hoje|as(?= (?:[0-9]|uma? |duas?|tres|quatro|cinco|seis|sete|oito|nove|dez|onze|doze|treze|catorze|quatorze|quinze|dezesseis|dezessete|dezoito|dezenove|vinte|meia))) (.+)""").matchEntire(s)?.let {
        if (it.groupValues[1] in setOf("amanha", "hoje")) return@let
        val marker = it.groupValues[2]
        val due = if (marker == "em" || marker == "daqui a") parseDuration(it.groupValues[3])?.plus(ms)
            else at(marker + " " + it.groupValues[3], base)
        return due?.let { d -> Entry(Kind.REMINDER, label(it.groups[1]!!), d) }
    }
    Regex("""(?:adicione|adiciona|coloque|coloca|inclua|poe) (.+) (?:na|nas|a|as) (?:minhas? )?(?:lista de )?(compras|tarefas)""").matchEntire(s)?.let {
        return Entry(if (it.groupValues[2] == "compras") Kind.SHOP else Kind.TASK, label(it.groups[1]!!))
    }
    Regex(create + """(tarefa|compras?|item)(?: de| na lista| chamada| para| pra)?[ :]+(.+)""").matchEntire(s)?.let {
        return Entry(if (it.groupValues[1] == "tarefa") Kind.TASK else Kind.SHOP, label(it.groups[2]!!))
    }
    return null
}

enum class Target { CLOCK, DATE, TIME, MUSIC, PLAY, LIKED, FIND_MUSIC, MUSIC_CONTROL, TIMERS, ALARMS, REMINDERS, TASKS, SHOP, CHECKLIST, WEATHER, WATCH,
    START, PAUSE, RESET, PAUSE_TIMER, RESUME_TIMER, STYLE, SETTINGS, MENU, EMOTION, CREATE, HELP, UNKNOWN, AI, SEARCH, NEWS, SCORES, VOLUME,
    SMART_HOME, TUYA_POWER, AGENT }
data class Request(val target: Target, val item: Entry? = null, val value: String = "",
                   val checklist: ChecklistCommand? = null, val followUp: LocalFollowUp? = null, val prompt: String? = null,
                   val volume: VolumeChange? = null, val tuyaPower: TuyaPower? = null, val agent: AgentOrder? = null)

private val listQuestion = Regex(
    """(?:(?:o que (?:eu )?(?:tenho|tem) (?:na|nas)|quais(?: sao)?|quant[oa]s|tem|tenho|eu tenho|como (?:esta|ta)|qual (?:e )?|mostre|mostra|veja)(?: (?:as|os|a|o))? )?""" +
    """(?:(?:meus?|minhas?|algum|alguma|proximos?|proximas?) )*(?:lista de )?(tarefas?|compras|lembretes?|alarmes?|timers?|temporizador(?:es)?)""" +
    """(?: (?:eu )?tenho| para hoje| de hoje| pra hoje| pendentes?| ativ[oa]s?| programad[oa]s?| marcad[oa]s?| agora| hoje)*"""
)

fun route(raw: String, base: ZonedDateTime = ZonedDateTime.now(), activeChecklist: String? = null,
          tuyaNames: Set<String> = emptySet()): Request {
    val text = clean(raw)
    val s = text.simple()
    if (Regex("""^(?:gemini|pergunte ao gemini|perguntar ao gemini|consulte o gemini) .+""").matches(s)) return Request(Target.AI, value = text)
    // Before everything else: "peça ao agente para criar um lembrete" is for the agent.
    agentCommand(clean(raw, keepCommas = true))?.let { return Request(Target.AGENT, value = text, agent = it) }
    if (!listQuestion.matches(s)) {
        command(text, base)?.let { return Request(Target.CREATE, it) }
        localAction(clean(raw, keepCommas = true), base)?.let { return it }
    }
    when (briefingQuery(text,base.toLocalDate())) {
        is BriefingQuery.News -> return Request(Target.NEWS, value = text)
        is BriefingQuery.Scores -> return Request(Target.SCORES, value = text)
        null -> Unit
    }
    volumeCommand(text)?.let { return it }
    val subject = s.replace(Regex("""^(?:(?:abrir?|abra|abre|mostre|mostra|mostrar|ver|veja|inicie|inicia|ir para|quero ver|me mostre|me mostra|acesse|acessa|exiba|exibir|qual e|quais sao) )?(?:o |a |os |as )?(?:meus? |minhas? )?"""), "")
    if (subject in listOf("musica", "musicas", "player de musica")) return Request(Target.MUSIC)
    musicCommand(text)?.let { return it }
    val emotion = s.replace(Regex("""^(?:fiquei|fique|fica|fico|seja|mostre|mostra|estou|cara de|carinha de|modo) """), "")
    if (emotion in listOf("feliz","sorria","sorri","triste","apaixonado","apaixonada","te amo","eu te amo","sonolento","com sono","surpreso","surpresa","piscadinha","pisque","pisca","normal","neutro","curioso","curiosa","alegre","ria","rindo","gargalhe","orgulhoso","orgulhosa","timido","timida","com vergonha","envergonhado","envergonhada","confuso","confusa","bravo","brava","zangado","zangada","com raiva","comemore","comemorando","festeje","animado","animada","obrigado","obrigada","boa noite","bom dia","boa tarde","valeu"))
        return Request(Target.EMOTION, value = emotion)
    // A question about a timer is different from an instruction to set one.
    if (Regex("""^(?:pesquise|pesquisa|busque|procure|procura|busca) .+""").matches(s)) return Request(Target.SEARCH, value = text)
    val listMatch = listQuestion.matchEntire(s)
    if (listMatch != null) {
        val kind = listMatch.groupValues[1]
        return Request(when {
            kind.startsWith("tarefa") -> Target.TASKS
            kind == "compras" -> Target.SHOP
            kind.startsWith("lembrete") -> Target.REMINDERS
            kind.startsWith("alarme") -> Target.ALARMS
            else -> Target.TIMERS
        }, value=text)
    }
    if (localWeather(s) != null) return Request(Target.WEATHER,value=text)
    val target = when {
        Regex("""(?:que horas? (?:e|sao)(?: agora)?|(?:as )?horas?|hora certa|qual (?:e )?(?:a )?hora(?: agora)?|que horas|qual o horario(?: agora)?|me diga as horas)""").matches(s) -> Target.TIME
        Regex("""(?:que dia e hoje|qual (?:e )?a data(?: de hoje)?|data|dia de hoje)""").matches(s) -> Target.DATE
        subject == "relogio" -> Target.CLOCK
        Regex("""quanto (?:tempo )?(?:falta|resta|sobrou)(?: (?:para|pra|pro|no|do|em) (?:o )?(?:meu )?$timerName)?(?: (?:acabar|terminar))?""").matches(s) -> Target.TIMERS
        subject in listOf("proximo alarme", "proximos alarmes") -> Target.ALARMS
        subject in listOf("proximo lembrete", "proximos lembretes") -> Target.REMINDERS
        Regex("""quantos graus (?:esta|ta|faz|estao fazendo)(?: agora| hoje)?""").matches(s) -> Target.WEATHER
        Regex("""^(?:quem |por que |como funciona|como (?:fazer|usar|criar|faco|programar|configurar|melhorar)|(?:o que|qual) (?:um |uma )?(?:bom|boa)|qual (?:e )?o melhor|para que serve|quais (?:sao )?os melhores|me ensine|ensine|explique|me explique|quant[oa]s |o que (?:e|significa)|qual a diferenca|que horas sao (?:em|no|na) )""").containsMatchIn(s) -> Target.UNKNOWN
        "cronometro" in s -> when {
            Regex("""^(paus|par|interromp)""").containsMatchIn(s) -> Target.PAUSE
            Regex("""^(inici|comec|continu|retom|lig)""").containsMatchIn(s) -> Target.START
            Regex("""^(zer|reinici|limp)""").containsMatchIn(s) -> Target.RESET
            else -> Target.WATCH
        }
        Regex("""(?:pause|pausa|pausar) (?:o )?$timerName""").matches(s) -> Target.PAUSE_TIMER
        Regex("""(?:continue|continua|retome|retoma) (?:o )?$timerName""").matches(s) -> Target.RESUME_TIMER
        subject in listOf("timer","timers","temporizador","temporizadores","contagem regressiva") -> Target.TIMERS
        subject in listOf("alarme","alarmes","despertador") -> Target.ALARMS
        subject in listOf("lembrete","lembretes","agenda") -> Target.REMINDERS
        subject in listOf("tarefas","lista de tarefas","tarefa") -> Target.TASKS
        subject in listOf("compras","lista de compras") -> Target.SHOP
        subject in listOf("aparencia","personalizar","estilo","emocoes","expressoes") -> Target.STYLE
        subject in listOf("configuracoes","ajustes") -> Target.SETTINGS
        subject in listOf("menu","aplicativos","apps") -> Target.MENU
        subject in listOf("casa inteligente", "meus dispositivos", "dispositivos tuya", "tuya") -> Target.SMART_HOME
        Regex("""(?:clima|previsao(?: do tempo)?|temperatura|tempo|vai chover|como (?:esta|ta) o (?:clima|tempo)|como esta a temperatura|quantos graus (?:esta|ta|faz|estao fazendo))(?: hoje| agora)?""").matches(subject) -> Target.WEATHER
        Regex("""^(?:por que|como|quem|me explique|me ajude|me de dicas|o que|qual a melhor|qual e a melhor) """).containsMatchIn(s) -> Target.UNKNOWN
        Regex("""\b(?:timers?|alarmes?|despertador|temporizador|relogio|lembretes?|tarefas?|check[ -]?lists?|listas? de (?:verificacao|compras)|me lembr[ae]|me acord[ae])\b""").containsMatchIn(s) -> Target.HELP
        else -> Target.UNKNOWN
    }
    if (target == Target.UNKNOWN) tuyaPowerCommand(s, tuyaNames)?.let {
        return Request(Target.TUYA_POWER, tuyaPower = it)
    }
    if (target == Target.UNKNOWN && activeChecklist != null) {
        checklistRequest(clean(raw, keepCommas = true), activeChecklist)?.let { return it }
    }
    return Request(target, value = text)
}

private val leadingCall = Regex("""^(?:h?ei+|h?ey|e|ai|oi|ok|ola)?\s*(?:lume|lumi|lum|lumen|lu me)\b\s*""")
/** "Ei, Lume, que horas são?" said in one breath: only the request. A bare call becomes blank. */
fun stripCall(text: String): String {
    val words = text.trim()
    val plain = words.simple().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex(" +"), " ").trim()
    val match = leadingCall.find(plain) ?: return words
    val rest = plain.substring(match.range.last + 1).trim()
    if (rest.isEmpty()) return ""
    // Keep the original spelling and accents of the request itself.
    val skip = words.split(' ').indexOfFirst { it.simple().replace(Regex("[^a-z0-9]"), "") == rest.substringBefore(' ') }
    return if (skip < 0) rest else words.split(' ').drop(skip).joinToString(" ").trim()
}
