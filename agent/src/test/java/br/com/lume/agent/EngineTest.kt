package br.com.lume.agent

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneId

/** The cycle of an agent, with a scripted AI and a Lume that writes down what was asked of it. */
class EngineTest {
    @get:Rule val folder = TemporaryFolder()
    private val asked = mutableListOf<Pair<String, JSONObject>>()
    private var lume: (String, JSONObject) -> JSONObject = { what, _ -> when (what) {
        "describe" -> JSONObject().put("text", "Apagar o lembrete “Dentista”?")
        "make" -> JSONObject().put("text", "Criado.").put("step", "Criou 1 item").put("made", JSONArray().put(JSONObject().put("entry", "novo")))
        else -> JSONObject().put("text", "ok").put("step", "Consultou a agenda")
    } }
    private var spent = 0.0
    private val purse = object : Purse {
        override val cap = .5
        override fun today() = spent
        override fun spend(provider: Provider, cost: Double) { spent += cost }
    }
    private val sent = mutableListOf<List<JSONObject>>()
    private val clock = 1_798_254_000_000L // 26/12/2026, 00:00 in São Paulo

    private fun function(id: String, name: String, args: String) = JSONObject("""{"type":"function_call","id":"$id","name":"$name","arguments":$args}""")
    private fun text(value: String) = JSONObject().put("type", "model_output").put("content", JSONArray().put(JSONObject().put("type", "text").put("text", value)))
    private fun scripted(vararg replies: () -> List<JSONObject>): Brain {
        var next = 0
        return object : GeminiBrain() {
            override fun send(letter: Letter): JSONObject {
                sent += letter.body.getJSONArray("input").objects { it }
                val steps = replies[minOf(next++, replies.lastIndex)]()
                return JSONObject().put("status", "completed").put("steps", JSONArray().apply { steps.forEach { put(it) } })
                    .put("usage", JSONObject().put("total_input_tokens", 1000).put("total_output_tokens", 100))
            }
        }
    }
    private fun store() = JobStore(folder.root)
    private fun engine(store: JobStore, brain: Brain, keys: Set<Provider> = setOf(Provider.GEMINI)) = Engine(store,
        { what, about -> asked += what to about; lume(what, about) }, purse, { if (it in keys) "chave" else null }, { brain },
        { clock }, { ZoneId.of("America/Sao_Paulo") }, {})
    private fun job(request: String = "Planeje o jantar", agent: String = "casa") = Job(agent, request, clock)

    @Test fun doesTheStepsAndEndsWithTheResult() {
        val store = store()
        val job = job().also(store::put)
        engine(store, scripted(
            { listOf(function("1", "consultar_lume", """{"assunto":"agenda"}""")) },
            { listOf(function("2", "criar_itens", """{"tipo":"lembrete","titulos":["Começar"],"quando":"2026-12-26T19:00"}""")) },
            { listOf(text("Pronto, **jantar** planejado.\n\n- Risoto")) })).work(job.id)
        val done = store.get(job.id)!!
        assertEquals(State.DONE, done.state)
        assertEquals("Pronto, jantar planejado.", done.headline)
        assertTrue(done.result.contains("• Risoto"))
        assertEquals(3, done.rounds)
        assertEquals(listOf("read", "make"), asked.map { it.first })
        assertEquals(clock + 19 * 3_600_000L, asked[1].second.getLong("due"))
        assertEquals("novo", done.made.single().getString("entry"))
        assertEquals(spent, done.cost, 1e-9)
        // Each request repeats the ones before it, unchanged, and adds to the end.
        assertEquals(sent[0].map { it.toString() }, sent[2].take(sent[0].size).map { it.toString() })
        assertEquals("function_result", sent[2].last().getString("type"))
    }

    @Test fun changingWhatThePersonMadeNeedsAYes() {
        val store = store()
        val job = job("Apague o dentista").also(store::put)
        val brain = scripted({ listOf(function("1", "mudar_item", """{"id":"x","acao":"apagar"}""")) }, { listOf(text("Feito.")) })
        engine(store, brain).work(job.id)
        assertEquals(State.ASKING, store.get(job.id)!!.state)
        assertEquals(listOf("describe"), asked.map { it.first })
        // The answer survives a restart.
        val later = store()
        later.edit(job.id) { it.answered("Não") }
        engine(later, brain).work(job.id)
        assertEquals(State.DONE, later.get(job.id)!!.state)
        assertFalse(asked.any { it.first == "change" })
        assertTrue(sent.last().last().toString().contains("não autorizou"))
    }

    @Test fun mayFixWhatItMadeItselfWithoutAsking() {
        val store = store()
        val job = job().also(store::put)
        engine(store, scripted(
            { listOf(function("1", "criar_itens", """{"tipo":"tarefa","titulos":["A"]}""")) },
            { listOf(function("2", "mudar_item", """{"id":"novo","acao":"apagar"}""")) }, { listOf(text("Pronto.")) })).work(job.id)
        assertEquals(State.DONE, store.get(job.id)!!.state)
        assertEquals(listOf("make", "change"), asked.map { it.first })
    }

    @Test fun goesOnAfterARestartWithoutRepeating() {
        val store = store()
        val job = job().also(store::put)
        var calls = 0
        val brain = scripted({ listOf(function("1", "criar_itens", """{"tipo":"tarefa","titulos":["A"]}""")) }, { calls++; if (calls == 1) throw ThreadDeath() else listOf(text("Pronto.")) })
        try { engine(store, brain).work(job.id); fail() } catch (_: ThreadDeath) {}
        // A line cut in half by the restart is ignored.
        java.io.File(folder.root, job.id + ".talk").appendText("""{"type":"function_""")
        val later = store()
        assertEquals(State.RUNNING, later.get(job.id)!!.state)
        engine(later, brain).work(job.id)
        assertEquals(State.DONE, later.get(job.id)!!.state)
        assertEquals(1, asked.count { it.first == "make" })
        assertEquals(sent[1].map { it.toString() }, sent[2].map { it.toString() })
    }

    @Test fun stopsAtTheLimitsOfStepsAndMoney() {
        val store = store()
        val long = job().also(store::put)
        val loop = scripted({ listOf(function("1", "consultar_lume", """{"assunto":"agenda"}""")) })
        engine(store, loop).work(long.id)
        assertEquals(State.FAILED, store.get(long.id)!!.state)
        assertEquals(ROUNDS, store.get(long.id)!!.rounds)
        assertTrue(sent.last().last().toString().contains("último passo"))
        spent = .5
        val dear = job().also(store::put)
        engine(store, loop).work(dear.id)
        assertEquals(State.STOPPED, store.get(dear.id)!!.state)
        assertEquals(0, store.get(dear.id)!!.rounds)
    }

    @Test fun asksBeforeTakingTheTaskToAnotherCompany() {
        val store = store()
        val job = job(agent = "pesquisador").copy(strong = false).also(store::put)
        val broken = object : GeminiBrain() { override fun send(letter: Letter): JSONObject = throw Trouble("", 503) }
        engine(store, broken, setOf(Provider.GEMINI, Provider.CLAUDE)).work(job.id)
        val question = store.get(job.id)!!.question!!
        assertEquals(Wait.SWITCH, question.kind)
        assertEquals(listOf("Claude", "Parar"), question.options)
        assertTrue(question.text.contains("Anthropic"))
        assertEquals(Provider.CLAUDE, store.get(job.id)!!.answered("Claude").provider)
        assertEquals(State.STOPPED, store.get(job.id)!!.answered("Parar").state)
        // With no other key there is nothing to ask.
        val alone = job(agent = "pesquisador").copy(strong = false).also(store::put)
        engine(store, broken).work(alone.id)
        assertEquals(State.FAILED, store.get(alone.id)!!.state)
    }

    @Test fun triesTheEconomicalModelWhenTheStrongOneIsBusy() {
        val store = store()
        val job = job(agent = "pesquisador").copy(strong = true).also(store::put)
        val models = mutableListOf<String>()
        engine(store, object : GeminiBrain() {
            override fun send(letter: Letter): JSONObject {
                models += letter.body.getString("model")
                if (models.last() == "gemini-helium") throw Trouble("", 404)
                return JSONObject().put("steps", JSONArray().put(text("Pronto.")))
            }
        }).work(job.id)
        assertEquals(listOf("gemini-helium", "gemini-3.5-flash-lite"), models)
        assertEquals(State.DONE, store.get(job.id)!!.state)
    }

    /** A Gemini that refuses every request with the search, like the one of a free key. */
    private fun unsearchable(models: MutableList<String>, status: Int = 429, always: Boolean = false) = object : GeminiBrain() {
        override fun send(letter: Letter): JSONObject {
            val web = letter.body.getJSONArray("tools").objects { it }.any { it.optString("type") == "google_search" }
            models += letter.body.getString("model").removePrefix("gemini-") + if (web) "+web" else ""
            if (web || always) throw Trouble("", status, "Quota exceeded for metric: search, limit: 0")
            assertTrue("sem busca na web" in letter.body.getString("system_instruction"))
            return JSONObject().put("steps", JSONArray().put(text("Pronto.")))
        }
    }
    private class Known(var status: Int? = null) : Searches {
        override fun last(provider: Provider) = status
        override fun was(provider: Provider, status: Int?) { this.status = status }
    }
    private val waited = mutableListOf<Long>()
    private fun searching(store: JobStore, brain: Brain, known: Searches, keys: Set<Provider> = setOf(Provider.GEMINI)) = Engine(store, { _, _ -> JSONObject() }, purse,
        { if (it in keys) "chave" else null }, { brain }, { clock }, { ZoneId.of("America/Sao_Paulo") }, { waited += it }, searches = known)

    @Test fun goesOnAtOnceWithoutASearchThatOnlyHelps() {
        val store = store()
        val job = job().copy(strong = true).also(store::put)
        val models = mutableListOf<String>()
        val known = Known()
        searching(store, unsearchable(models), known).work(job.id)
        val done = store.get(job.id)!!
        assertEquals(State.DONE, done.state)
        assertEquals(listOf("helium+web", "helium"), models)
        assertEquals(emptyList<Long>(), waited)
        assertEquals(429, known.status)
        assertTrue(done.steps.any { "limit: 0" in it.text })
        assertTrue(done.steps.last().text.startsWith("Seguiu sem busca na web"))
        assertFalse(done.web)
    }

    @Test fun asksBeforeAnsweringWithoutTheSearchItNeeds() {
        val store = store()
        val job = job(agent = "pesquisador").copy(strong = true).also(store::put)
        val models = mutableListOf<String>()
        val known = Known()
        val engine = searching(store, unsearchable(models), known, setOf(Provider.GEMINI, Provider.CLAUDE))
        engine.work(job.id)
        val asking = store.get(job.id)!!
        assertEquals(Wait.SEARCH, asking.question!!.kind)
        assertEquals(listOf(UNSEARCHED, "Claude", "Parar"), asking.question.options)
        // The first time, the economical model says if it is the search or only the strong one.
        assertEquals(listOf("helium+web", "3.5-flash-lite+web"), models)
        assertEquals(Provider.CLAUDE, asking.answered("Claude").provider)
        assertTrue(asking.answered("Claude").web)
        assertEquals(State.STOPPED, asking.answered("Parar").state)
        store.put(asking.answered(UNSEARCHED))
        engine.work(job.id)
        assertEquals(State.DONE, store.get(job.id)!!.state)
        assertEquals(emptyList<Long>(), waited)
        // The next time it is already known.
        models.clear()
        val next = job(agent = "pesquisador").copy(strong = true).also(store::put)
        engine.work(next.id)
        assertEquals(listOf("helium+web"), models)
        assertEquals(State.ASKING, store.get(next.id)!!.state)
        // Nobody is there to answer a routine.
        val routine = job(agent = "pesquisador").copy(routine = "r").also(store::put)
        engine.work(routine.id)
        assertEquals(State.DONE, store.get(routine.id)!!.state)
    }

    @Test fun doesNotBlameTheSearchForALimitOfTheWholeKey() {
        val store = store()
        val job = job().also(store::put)
        val known = Known()
        val models = mutableListOf<String>()
        searching(store, unsearchable(models, always = true), known).work(job.id)
        assertEquals(State.FAILED, store.get(job.id)!!.state)
        assertNull(known.status)
        // A key that has searched before is only busy: it waits and tries again before giving up on the search.
        models.clear(); waited.clear(); known.status = 0
        val busy = job().also(store::put)
        searching(store, unsearchable(models), known).work(busy.id)
        assertEquals(listOf("3.5-flash-lite+web", "3.5-flash-lite+web", "3.5-flash-lite+web", "3.5-flash-lite"), models)
        assertTrue(waited.isNotEmpty())
        // And a search that works says so.
        val good = job().also(store::put)
        searching(store, scripted({ listOf(JSONObject("""{"type":"google_search_call","arguments":{"queries":["risoto"]}}"""), text("Pronto.")) }), known).work(good.id)
        assertEquals(0, known.status)
    }

    @Test fun badArgumentsGoBackToTheAi() {
        val store = store()
        val job = job().also(store::put)
        engine(store, scripted({ listOf(function("1", "criar_itens", """{"tipo":"lembrete","titulos":["A"],"quando":"2026-12-25T10:00"}"""), function("2", "comprar", "{}")) },
            { listOf(text("Pronto.")) })).work(job.id)
        assertTrue(asked.isEmpty())
        val answers = sent.last().filter { it.optString("type") == "function_result" }.map { it.toString() }
        assertTrue(answers[0].contains("já passou"))
        assertTrue(answers[1].contains("não existe"))
    }

    @Test fun stopsWhenAsked() {
        val store = store()
        val job = job().also(store::put)
        var stop = false
        engine(store, scripted({ stop = true; listOf(function("1", "consultar_lume", """{"assunto":"agenda"}""")) })).work(job.id) { stop }
        assertEquals(State.STOPPED, store.get(job.id)!!.state)
        assertTrue(asked.isEmpty())
    }

    @Test fun picksWhoTakesTheRequest() {
        assertEquals("casa", pick("Planeje o jantar de sexta").id)
        assertEquals("casa", pick("Apague o dentista").id)
        assertEquals("pesquisador", pick("Compare três air fryers").id)
        assertEquals("resumo", pick("Como vai ser o meu dia?").id)
        assertEquals("pesquisador", pick("O que é buraco negro").id)
        assertTrue(needsStrong(agent("casa"), "Planeje o jantar"))
        assertFalse(needsStrong(agent("casa"), "Coloque leite nas compras"))
        assertFalse(needsStrong(agent("resumo"), "Organize o meu dia"))
        agents.forEach { assertTrue(it.id, it.bot > 0) }
    }

    private fun here(store: JobStore, brain: Brain, known: String = "", learns: Boolean = true) = Engine(store,
        { what, about -> asked += what to about; lume(what, about) }, purse, { "chave" }, { brain }, { clock }, { ZoneId.of("America/Sao_Paulo") }, {},
        here = { what, about -> asked += what to about; JSONObject().put("text", if (what == "describe") "Criar esta rotina?" else "ok").put("step", what)
            .put("made", JSONArray().put(JSONObject().put(if (what == "routine") "habit" else "fact", "f1"))) },
        memory = { known }, learns = { learns })

    @Test fun goesOnWithTheSameConversation() {
        val store = store()
        val job = job().also(store::put)
        val brain = scripted({ listOf(text("Risoto com salada.")) }, { listOf(text("Troquei por peixe.")) })
        here(store, brain).work(job.id)
        store.edit(job.id) { it.follow("Troque o prato", clock + 60_000) }
        // As after a restart.
        val later = store()
        assertEquals("Planeje o jantar", later.get(job.id)!!.title)
        here(later, brain).work(job.id)
        val done = later.get(job.id)!!
        assertEquals("Troquei por peixe.", done.headline)
        assertEquals(listOf(Exchange("Planeje o jantar", "Risoto com salada.")), done.past)
        // What was already said is repeated as it was, and the new request comes at the end.
        assertEquals(sent[0].map { it.toString() }, sent[1].take(sent[0].size).map { it.toString() })
        assertTrue(sent[1].last().getString("content").endsWith("Pedido: Troque o prato"))
        // Without the conversation, the first message tells how it was.
        later.forget(job.id)
        later.edit(job.id) { it.follow("E a sobremesa?", clock + 120_000) }
        here(later, brain).work(job.id)
        assertEquals(1, sent.last().size)
        assertTrue(sent.last().single().getString("content").contains("Você: Troquei por peixe."))
    }

    @Test fun aRoutineNeedsAYesAndMemoryDoesNot() {
        val store = store()
        val job = job("Todo dia às 7 me conte o dia").also(store::put)
        val brain = scripted({ listOf(function("1", "lembrar", """{"fato":"Acorda às sete"}"""), function("2", "criar_rotina", """{"pedido":"Resuma o dia","hora":"7:00","dias":["seg"]}""")) }, { listOf(text("Pronto.")) })
        here(store, brain, "- [a1] Mora sozinho").work(job.id)
        assertEquals(listOf("remember", "describe"), asked.map { it.first })
        assertEquals(Wait.PERMISSION, store.get(job.id)!!.question!!.kind)
        assertTrue(sent[0].single().getString("content").contains("Mora sozinho"))
        store.edit(job.id) { it.answered("Sim") }
        here(store, brain).work(job.id)
        assertEquals(listOf("remember", "describe", "routine"), asked.map { it.first })
        assertEquals(2, store.get(job.id)!!.made.size)
    }

    @Test fun aRoutineThatOnlyTellsCreatesNothing() {
        val store = store()
        val job = job().copy(routine = "r", act = false).also(store::put)
        here(store, scripted({ listOf(function("1", "criar_itens", """{"tipo":"tarefa","titulos":["A"]}"""), function("2", "lembrar", """{"fato":"x"}""")) }, { listOf(text("Pronto.")) })).work(job.id)
        assertTrue(asked.isEmpty())
        assertEquals(State.DONE, store.get(job.id)!!.state)
    }

    @Test fun doesSums() {
        assertEquals("428,67", figure(calculate("(129.90*3)*1.1")))
        assertEquals("30", figure(calculate("250 * 12%")))
        assertEquals("-4", figure(calculate("-2^2")))
        assertEquals("1.234,5", figure(calculate("1234,5")))
        listOf("", "2+", "(1", "1/0", "ls", "2 3 x").forEach { assertTrue(it, runCatching { calculate(it) }.isFailure) }
    }

    @Test fun readsTheResultLineByLine() {
        val result = plain("Achei três.\n\n### Opções\n| Nome | Preço |\n|---|---|\n* **B** | R$ 379 | melhor\nA | R$ 289\n\n- leite\n2. Asse\n8h30 | Praia\n> Beba água")
        assertEquals(listOf(Block.Text("Achei três."), Block.Heading("Opções"), Block.Option("Nome", "Preço", "", false), Block.Option("B", "R$ 379", "melhor", true),
            Block.Option("A", "R$ 289", "", false), Block.Item("leite"), Block.Step(2, "Asse"), Block.Hour("08:30", "Praia"), Block.Tip("Beba água")), blocks(result))
        assertEquals(listOf("leite", "Asse", "08:30 Praia"), checkable(result))
    }

    @Test fun knowsWhenARoutineComes() {
        val zone = ZoneId.of("America/Sao_Paulo")
        val saturday = java.time.LocalDate.of(2026, 12, 26).atTime(8, 0).atZone(zone)
        val work = Habit("resumo", "x", 7 * 60, java.time.DayOfWeek.entries.take(5).toSet())
        assertEquals("2026-12-28T07:00", work.next(saturday)!!.toLocalDateTime().toString())
        assertEquals("Dias úteis", work.rhythm())
        assertEquals("Seg, qua e sex", work.copy(days = setOf(1, 3, 5).map { java.time.DayOfWeek.of(it) }.toSet()).rhythm())
        val once = work.copy(days = emptySet(), date = comingDay(7 * 60, saturday))
        assertEquals("2026-12-27T07:00", once.next(saturday)!!.toLocalDateTime().toString())
        assertNull(once.next(saturday.plusDays(1)))
        assertEquals(work, Habit.from(JSONObject(work.json().toString())))
    }

    @Test fun findsTheAgentThatWasNamed() {
        assertEquals("viagem" to "Montar um roteiro", named("viagem para montar um roteiro")!!.let { it.first.id to it.second })
        assertEquals("estudos", named("Estudos, explique juros")!!.first.id)
        assertNull(named("Viagem para Salvador"))
        assertEquals("viagem", pick("Roteiro de 3 dias em Salvador").id)
        assertEquals("bemestar", pick("Treino de 15 minutos").id)
        assertEquals("casa", pick("Monte a lista de compras da semana").id)
        // Every idea goes to the agent that shows it.
        agents.forEach { agent -> assertFalse(agent.id, agent.bot == 0) }
    }

    @Test fun readsTheTasksOfTheFirstVersion() {
        val old = job().json().apply { listOf("routine", "act", "past", "told", "began").forEach { remove(it) } }
        val job = Job.from(old)
        assertTrue(job.act && job.told && job.past.isEmpty())
        assertEquals(job.created, job.began)
    }
}
