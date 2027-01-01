package br.com.lume.agent

import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What Lume does for the agents, by the name of the request. An answer with "error" was not done. */
fun interface Hands { fun ask(what: String, about: JSONObject): JSONObject }

/** What was spent and how much may be. */
interface Purse {
    val cap: Double
    fun today(): Double
    fun spend(provider: Provider, cost: Double)
}

/** What each provider did with the last search of the web: 0 when it searched, its HTTP code when it refused, null when nobody knows. */
interface Searches {
    fun last(provider: Provider): Int?
    fun was(provider: Provider, status: Int?)
}

const val ROUNDS = 15
/** The answer to a refused search that goes on with the task. */
const val UNSEARCHED = "Seguir sem busca"
private const val LAST = "Este é o último passo. Não use mais ferramentas: responda agora com o que já tem e diga o que ficou faltando."
val br: Locale = Locale.forLanguageTag("pt-BR")
fun money(value: Double) = "US$ " + String.format(br, if (value in .0000001..<.095) "%.3f" else "%.2f", value)

/**
 * The cycle of an agent: asks the AI for the next step, checks if it may, does it and writes it down. Everything is
 * saved before and after each step, so [work] can be called again after a restart and goes on from there.
 */
class Engine(private val store: JobStore, private val hands: Hands, private val purse: Purse,
             private val key: (Provider) -> String?, private val brain: (Provider) -> Brain = Brains::of,
             private val clock: () -> Long = System::currentTimeMillis, private val zone: () -> ZoneId = ZoneId::systemDefault,
             private val pause: (Long) -> Unit = { Thread.sleep(it) }, private val changed: (Job) -> Unit = {},
             /** The memory and the routines, which live in this app and not in Lume. */
             private val here: Hands = Hands { _, _ -> JSONObject().put("error", "Indisponível.") },
             /** What the agents know about the person, as it goes in the first message. */
             private val memory: () -> String = { "" }, private val learns: () -> Boolean = { true },
             private val searches: Searches = object : Searches {
                 private val known = mutableMapOf<Provider, Int?>()
                 override fun last(provider: Provider) = known[provider]
                 override fun was(provider: Provider, status: Int?) { known[provider] = status }
             }) {

    private class Stopped : Exception()

    /** Works on a job until it ends or needs the person. */
    fun work(id: String, stopped: () -> Boolean = { false }) {
        val first = store.get(id) ?: return
        if (first.state != State.WAITING && first.state != State.RUNNING) return
        var job = first
        fun save(next: Job) { job = next; store.put(next); changed(next) }
        fun end(state: State, problem: String = "") = save(job.copy(state = state, problem = problem, ended = clock(), seen = false, question = null))
        try {
            if (job.state == State.RUNNING && job.tries >= 4) return end(State.FAILED, "A tarefa foi interrompida muitas vezes. Toque em Continuar para tentar de novo.")
            save(job.copy(state = State.RUNNING, tries = job.tries + 1, problem = ""))
            val history = store.history(job.id, job.kept).toMutableList()
            if (history.isEmpty()) job = job.copy(kept = 0)
            while (true) {
                if (stopped()) throw Stopped()
                val open = job.calls.firstOrNull { it.result == null }
                if (open != null) {
                    if (!perform(job, open, ::save)) return
                    continue
                }
                val mind = brain(job.provider)
                val said = when {
                    history.isEmpty() -> mind.asked(opening(job))
                    job.calls.isNotEmpty() -> mind.answers(job.calls, if (job.rounds >= ROUNDS - 1) LAST else null)
                    !job.told -> mind.asked("${time()}\n\nPedido: ${job.request}")
                    else -> emptyList()
                }
                if (said.isNotEmpty()) {
                    history += said
                    save(job.copy(kept = store.append(job.id, job.kept, said), calls = emptyList(), told = true))
                }
                if (job.rounds >= ROUNDS) return end(State.FAILED, "Cheguei ao limite de $ROUNDS passos sem terminar.")
                if (purse.today() >= purse.cap)
                    return end(State.STOPPED, "Cheguei ao teto de hoje, ${money(purse.cap)}. Continue amanhã ou aumente o teto em Ajustes.")
                val reply = try { consult(mind, job, history, stopped) } catch (trouble: Trouble) {
                    if (stopped()) throw Stopped()
                    if (!recover(job, trouble, ::save, ::end)) return
                    continue
                }
                purse.spend(job.provider, reply.cost)
                if (searching(job) && reply.did.any { it.kind == Did.SEARCH }) searches.was(job.provider, 0)
                val at = clock()
                // An answer that cannot be used is not part of the conversation: "Continuar" asks for it again.
                val lost = reply.trouble.isNotEmpty() || !reply.more && reply.calls.isEmpty() && reply.text.isBlank()
                if (!lost) history += reply.keep
                val remark = reply.text.takeIf { reply.calls.isNotEmpty() && it.isNotBlank() }?.lineSequence()?.first()
                save(job.copy(kept = if (lost) job.kept else store.append(job.id, job.kept, reply.keep), rounds = job.rounds + 1, tries = 1, cost = job.cost + reply.cost, calls = reply.calls,
                    steps = (job.steps + reply.did.map { it.copy(text = it.text.take(160), at = at) } + listOfNotNull(remark?.let { Step(Did.THINK, it.take(160), at) })).takeLast(80),
                    sources = (job.sources + reply.sources).distinctBy { it.url }.take(12)))
                when {
                    reply.trouble.isNotEmpty() -> return end(State.FAILED, reply.trouble)
                    reply.more || reply.calls.isNotEmpty() -> Unit
                    lost -> return end(State.FAILED, "A IA terminou sem responder.")
                    // What was said to the AI stays, so the person can go on from here.
                    else -> return save(job.copy(state = State.DONE, result = plain(reply.text), ended = clock(), seen = false))
                }
            }
        } catch (_: Stopped) {
            end(State.STOPPED, "Você parou esta tarefa.")
        }
    }

    private fun time(): String = java.time.Instant.ofEpochMilli(clock()).atZone(zone()).format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy, HH:mm", br))
        .let { "Agora é $it, no fuso ${zone().id}." }

    /** The first message: when it is, what is known, what was asked and, if another provider began it, what was already done. */
    private fun opening(job: Job): String = listOfNotNull(time(),
        memory().takeIf { it.isNotBlank() && Skill.MEMORY in agent(job.agent).skills }?.let { "O que você sabe sobre a pessoa e a casa:\n$it" },
        "Este pedido é uma rotina que roda sozinha. Faça sem perguntar, supondo o que faltar.".takeIf { job.routine.isNotEmpty() },
        job.past.takeIf { it.isNotEmpty() }?.let { all -> "A conversa até aqui:\n" + all.joinToString("\n\n") { "Pessoa: ${it.request}\nVocê: ${it.result.take(1500)}" } },
        "Outro assistente começou esta tarefa e parou no meio. O que já foi feito, para continuar sem repetir:\n${job.log.joinToString("\n")}".takeIf { job.log.isNotEmpty() },
        "Pedido: ${job.request}").joinToString("\n\n")

    /** What this job may use: what the person allows the agent, and less when a routine is only to tell. */
    private fun tools(job: Job) = agent(job.agent).tools.filter { tool ->
        when (tool) {
            // A routine does not make others.
            Tool.ROUTINE -> job.routine.isEmpty()
            Tool.REMEMBER -> learns() && job.routine.isEmpty()
            Tool.CONSULT, Tool.CALC, Tool.ASK -> true
            else -> job.act
        }
    }

    private fun searching(job: Job) = job.web && agent(job.agent).web != Web.NONE

    /** Asks the provider, and twice more when it is busy or out of reach. */
    private fun consult(mind: Brain, job: Job, history: List<JSONObject>, stopped: () -> Boolean): Reply {
        val who = agent(job.agent)
        val secret = key(job.provider) ?: throw Trouble("Sem chave", 401)
        val web = searching(job)
        val letter = mind.letter(secret, job.model, job.strong, instructions(who, web), tools(job), web, history)
        var wait = 2000L
        while (true) {
            try { return mind.read(mind.send(letter), job.model) } catch (trouble: Trouble) {
                if (!trouble.passing || wait > 8000 || stopped()) throw trouble
                // Google also answers 429 to a key without searches, and waiting does not change that.
                if (web && trouble.status == 429 && job.provider == Provider.GEMINI && searches.last(job.provider) != 0) throw trouble
                var left = wait
                while (left > 0 && !stopped()) { pause(200); left -= 200 }
                wait *= 3
            }
        }
    }

    /** After a provider failed: another way inside the same company, or ask before taking the task to another. */
    private fun recover(job: Job, trouble: Trouble, save: (Job) -> Unit, end: (State, String) -> Unit): Boolean {
        val who = agent(job.agent)
        val name = job.provider.title
        val noted = if (trouble.detail.isBlank()) job else job.did(Did.NOTE, "$name (${trouble.status}): ${trouble.detail}", clock())
        val others = Provider.entries.filter { it != job.provider && key(it) != null }
        if (trouble.status in listOf(400, 403, 429)) {
            // Without the search it is refused too, so the search was not the reason.
            if (!searching(job)) { if (who.web != Web.NONE) searches.was(job.provider, null) }
            // Whoever depends on the search tries the economical model first: only the strong one may be out of quota.
            else if (who.web == Web.HELPS || !job.strong || job.provider != Provider.GEMINI || trouble.status == 400 || (searches.last(job.provider) ?: 0) != 0) {
                searches.was(job.provider, trouble.status)
                val why = if (trouble.status == 429) "a chave não tem busca ou chegou ao limite" else "o $name recusou a busca"
                // Nobody is there to answer a routine.
                if (who.web == Web.HELPS || job.routine.isNotEmpty()) {
                    save(noted.copy(web = false).did(Did.NOTE, "Seguiu sem busca na web: $why", clock()))
                    return true
                }
                val other = others.firstOrNull()
                save(noted.copy(state = State.ASKING, question = Question(Wait.SEARCH, "Não consegui pesquisar na web: $why. Quer a resposta sem pesquisa? Ela pode estar desatualizada." +
                    (other?.let { " Com o ${it.title}, o pedido e o que já foi feito vão para ${it.whose}." } ?: ""), listOfNotNull(UNSEARCHED, other?.title, "Parar"))))
                return false
            }
        }
        if (job.provider == Provider.GEMINI && job.strong && trouble.status in listOf(403, 404, 429, 500, 503)) {
            save(job.copy(strong = false).did(Did.NOTE, "O Helium não respondeu; seguiu com o 3.5 Flash-Lite", clock()))
            return true
        }
        val why = when (trouble.status) {
            0 -> "Sem internet, ou o $name não respondeu."
            401 -> if (key(job.provider) == null) "Falta a chave do $name." else "O $name não aceitou a chave."
            402 -> "A conta do $name está sem crédito."
            403 -> "A chave do $name não tem permissão para isto."
            429 -> "O $name chegou ao limite de uso ou está sem crédito."
            in 500..599 -> "O $name está fora do ar."
            else -> "O $name recusou o pedido."
        }
        if (trouble.status == 0 || others.isEmpty()) {
            save(noted)
            end(State.FAILED, why)
        } else save(noted.copy(state = State.ASKING, question = Question(Wait.SWITCH,
            "$why Quer continuar com outro? O pedido e o que já foi feito vão para ${others.joinToString(" ou ") { it.whose }}.",
            others.map { it.title } + "Parar")))
        return false
    }

    /** Does what the AI asked. Returns false when it has to wait for the person. */
    private fun perform(job: Job, call: Call, save: (Job) -> Unit): Boolean {
        val tool = Tool.named(call.name)?.takeIf { it in tools(job) }
        fun close(result: String, failed: Boolean = false, step: Step? = null, made: List<JSONObject> = emptyList()): Boolean {
            val short = "- ${call.name} ${call.args.toString().take(300)} → ${result.take(1200)}"
            save(job.copy(calls = job.calls.map { if (it.id == call.id) it.copy(result = result, failed = failed) else it }, made = job.made + made,
                steps = if (step == null) job.steps else (job.steps + step.copy(text = step.text.take(160), at = clock())).takeLast(80), log = (job.log + short).takeLast(20)))
            return true
        }
        if (tool == null) return close("Essa ferramenta não existe.", true)
        val problem = check(tool, call.args)
        if (problem != null) return close(problem, true)

        if (tool == Tool.ASK) {
            save(job.copy(state = State.ASKING, question = Question(Wait.QUESTION, call.args.optString("pergunta").take(240),
                call.args.optJSONArray("opcoes").strings().map { it.take(40) }.take(3), call.id)))
            return false
        }
        val about = JSONObject().put("job", job.id).put("call", call.id)
        call.args.keys().forEach { about.put(it, call.args.get(it)) }
        about.optString("quando").takeIf { it.isNotBlank() }?.let { about.put("due", moment(it)) }

        if (tool == Tool.CALC) return calculate(call.args.getString("conta")).let { value -> close(figure(value) + " (" + value + ")", step = Step(Did.SUM, "Calculou ${call.args.getString("conta").take(60)} = ${figure(value)}")) }

        // What the person made is only changed with a yes, and only a yes makes an agent work by itself. What this task made is its own to fix.
        if (call.allowed == null && (tool == Tool.ROUTINE || tool == Tool.CHANGE && job.made.none { it.optString("entry") == call.args.optString("id") })) {
            val words = if (tool == Tool.ROUTINE) here.ask("describe", about.put("agent", job.agent)) else hands.ask("describe", about)
            if (words.has("error")) return close(words.getString("error"), true)
            save(job.copy(state = State.ASKING, question = Question(Wait.PERMISSION, words.getString("text"), listOf("Sim", "Não"), call.id)))
            return false
        }
        if (call.allowed == false) return close("A pessoa não autorizou. Não tente de novo; siga sem isso.", false, Step(Did.NOTE, "Você não autorizou"))
        // Creating again gives the same items, so only these could happen twice after a restart.
        val once = listOf(Tool.PLAY, Tool.CONTROL, Tool.CHANGE)
        if (call.begun && tool in once) return close("Não sei se isto foi concluído, porque o aparelho reiniciou no meio. Confira antes de repetir.", true)
        if (tool in once) save(job.copy(calls = job.calls.map { if (it.id == call.id) it.copy(begun = true) else it }))

        val answer = when (tool) {
            Tool.CONSULT -> hands.ask("read", about)
            Tool.MAKE -> hands.ask("make", about)
            Tool.LIST -> hands.ask("list", about)
            Tool.PLAY -> hands.ask("play", about)
            Tool.CONTROL -> hands.ask("control", about)
            Tool.CHANGE -> hands.ask("change", about)
            Tool.ROUTINE -> here.ask("routine", about.put("agent", job.agent))
            Tool.REMEMBER -> here.ask("remember", about)
            Tool.FORGET -> here.ask("forget", about)
            Tool.ASK, Tool.CALC -> error("done above")
        }
        val failed = answer.has("error")
        val kind = when (tool) {
            Tool.CONSULT -> when (call.args.optString("assunto")) { "noticias", "placares" -> Did.READ; "musica" -> Did.MUSIC; else -> Did.LUME }
            Tool.PLAY, Tool.CONTROL -> Did.MUSIC
            Tool.ROUTINE -> Did.ROUTINE
            Tool.REMEMBER, Tool.FORGET -> Did.MEMORY
            else -> Did.MAKE
        }
        return close(if (failed) answer.getString("error") else answer.optString("text"), failed,
            answer.optString("step").takeIf { it.isNotBlank() }?.let { Step(kind, it) }, answer.optJSONArray("made").objects { it })
    }

    /** Why the arguments cannot be used, for the AI to correct them. */
    private fun check(tool: Tool, args: JSONObject): String? {
        fun moment(): String? {
            val at = moment(args.optString("quando"))
            return if (at == null) "quando precisa estar no formato AAAA-MM-DDTHH:MM." else if (at <= clock()) "quando já passou. Agora são ${LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(clock()), zone()).withNano(0)}." else null
        }
        return when (tool) {
            Tool.CONSULT -> if (args.optString("assunto") in topics) null else "assunto inválido."
            Tool.CALC -> runCatching { calculate(args.optString("conta")) }.exceptionOrNull()?.let { it.message ?: "Não entendi a conta." }
            Tool.CONTROL -> when (args.optString("acao")) {
                "volume" -> if (args.optInt("volume", -1) in 0..100) null else "volume precisa ser de 0 a 100."
                in sounds -> null
                else -> "acao inválida."
            }
            Tool.ROUTINE -> {
                val hour = runCatching { java.time.LocalTime.parse(args.optString("hora").trim().padStart(5, '0')) }.getOrNull()
                val date = args.optString("data").trim()
                when {
                    args.optString("pedido").isBlank() -> "Falta o pedido."
                    hour == null -> "hora precisa estar no formato HH:MM."
                    args.optJSONArray("dias").strings().any { it !in weekdays } -> "dias inválidos: use ${weekdays.joinToString()}."
                    date.isNotEmpty() && args.optJSONArray("dias").strings().isEmpty() -> moment("${date}T$hour").let { if (it == null) "data precisa estar no formato AAAA-MM-DD." else if (it <= clock()) "Essa data e hora já passaram." else null }
                    else -> null
                }
            }
            Tool.REMEMBER -> if (args.optString("fato").isBlank()) "Falta o fato." else null
            Tool.FORGET -> if (args.optString("id").isBlank()) "Falta o id." else null
            Tool.MAKE -> {
                val names = args.optJSONArray("titulos").strings()
                when (args.optString("tipo")) {
                    "tarefa", "compra" -> null
                    "lembrete", "alarme" -> moment()
                    "timer" -> if (args.optInt("minutos") in 1..1440) null else "timer precisa de minutos, de 1 a 1440."
                    else -> "tipo inválido."
                } ?: if (names.isEmpty()) "Falta titulos." else if (names.size > 40) "São muitos itens de uma vez. Crie até 40." else null
            }
            Tool.LIST -> if (args.optString("nome").isBlank()) "Falta o nome da lista." else if (args.optJSONArray("itens").strings().isEmpty()) "Faltam os itens." else null
            Tool.PLAY -> if (args.optString("pedido").isBlank()) "Falta o pedido." else null
            Tool.CHANGE -> when {
                args.optString("id").isBlank() -> "Falta o id."
                args.optString("acao") == "remarcar" -> moment()
                args.optString("acao") == "renomear" && args.optString("titulo").isBlank() -> "Falta o titulo."
                args.optString("acao") in listOf("apagar", "concluir", "renomear") -> null
                else -> "acao inválida."
            }
            Tool.ASK -> if (args.optString("pergunta").isBlank()) "Falta a pergunta." else null
        }
    }
    private fun moment(text: String): Long? = runCatching { LocalDateTime.parse(text.trim().take(16)).atZone(zone()).toInstant().toEpochMilli() }.getOrNull()
}

/** The answer of the person, put where the engine will find it. */
fun Job.answered(option: String): Job {
    val asked = question ?: return this
    val go = copy(question = null, state = State.WAITING, problem = "")
    return when (asked.kind) {
        Wait.QUESTION -> go.copy(calls = calls.map { if (it.id == asked.call) it.copy(result = "A pessoa respondeu: $option") else it },
            log = (log + "- Perguntou: ${asked.text} Resposta: $option").takeLast(20))
        Wait.PERMISSION -> go.copy(calls = calls.map { if (it.id == asked.call) it.copy(allowed = option == "Sim") else it })
        Wait.SEARCH, Wait.SWITCH -> if (option == UNSEARCHED) go.copy(web = false, tries = 0) else Provider.entries.firstOrNull { it.title == option }
            // The conversation is written in the other provider's way, so it starts over from what was done.
            ?.let { go.copy(provider = it, kept = 0, told = false, calls = emptyList(), tries = 0) }
            ?: copy(question = null, state = State.STOPPED, problem = "Você parou esta tarefa.")
    }
}
