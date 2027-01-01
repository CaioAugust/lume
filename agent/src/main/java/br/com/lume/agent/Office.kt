package br.com.lume.agent

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import br.com.lume.colors
import br.com.lume.Door
import br.com.lume.Vault
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArraySet

/** The spending of each day of the last week and of the month, added up from what each provider reports. */
class Ledger(private val prefs: SharedPreferences) : Purse {
    private fun read(key: String) = Double.fromBits(prefs.getLong(key, 0L))
    private fun day(date: LocalDate = LocalDate.now()) = "day-$date"
    private fun month(of: Provider? = null) = "month-" + LocalDate.now().toString().take(7) + (of?.let { "-" + it.name }.orEmpty())
    override val cap get() = prefs.getInt("cap", 50) / 100.0
    fun limit(cents: Int) { prefs.edit().putInt("cap", cents).commit() }
    override fun today() = read(day())
    /** The last seven days, today at the end. */
    fun week() = (6L downTo 0L).map { LocalDate.now().minusDays(it) }.map { it to read(day(it)) }
    fun month() = read("month-" + LocalDate.now().toString().take(7))
    fun of(provider: Provider) = read(month(provider))
    override fun spend(provider: Provider, cost: Double) {
        val edit = prefs.edit()
        val days = week().map { day(it.first) }
        val now = month()
        prefs.all.keys.filter { it.startsWith("day-") && it !in days || it.startsWith("month-") && !it.startsWith("month-" + LocalDate.now().toString().take(7)) }.forEach { edit.remove(it) }
        edit.putLong(day(), (today() + cost).toBits()).putLong("month-" + LocalDate.now().toString().take(7), (now + cost).toBits())
            .putLong(month(provider), (of(provider) + cost).toBits()).commit()
    }
}

/** Everything the screen and the worker share: the jobs, the keys and the door to Lume. */
object Office {
    lateinit var app: Context
        private set
    lateinit var store: JobStore
        private set
    lateinit var prefs: SharedPreferences
        private set
    lateinit var ledger: Ledger
        private set
    lateinit var memory: Memory
        private set
    lateinit var habits: Habits
        private set
    private val main = Handler(Looper.getMainLooper())
    /** Called on the main thread whenever a job changes. */
    val watchers = CopyOnWriteArraySet<() -> Unit>()
    /** Whether the screen is showing and whether the worker is running. */
    @Volatile var watched = false
    @Volatile var working = false
    @Volatile private var stopping: String? = null

    fun open(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        prefs = app.getSharedPreferences("agent", Context.MODE_PRIVATE)
        ledger = Ledger(prefs)
        memory = Memory(prefs)
        habits = Habits(app, prefs)
        Team.open(prefs)
        store = JobStore(File(app.filesDir, "jobs"))
    }

    // ---------- Keys ----------

    private fun vault(provider: Provider) = Vault(app.getSharedPreferences("key-" + provider.name.lowercase(), Context.MODE_PRIVATE), "lume-agent")
    /** The key of Lume's own Gemini, held only while there is work or somebody looking. */
    @Volatile private var borrowed: String? = null
    /** Gemini's key comes from Lume; the others are typed here. All stay encrypted on the device. */
    fun key(provider: Provider): String? = when {
        Brains.rehearsal != null && provider == Provider.GEMINI -> "ensaio"
        provider == Provider.GEMINI -> borrowed ?: lume("key").optString("key").ifBlank { null }?.also { borrowed = it }
        else -> runCatching { vault(provider).takeIf { it.ready }?.read() }.getOrNull()
    }
    fun has(provider: Provider) = if (provider == Provider.GEMINI) Brains.rehearsal != null || prefs.getBoolean("gemini", false) else vault(provider).ready
    fun keep(provider: Provider, key: String?) { vault(provider).set(key.orEmpty()) }

    // ---------- Choices of each agent ----------

    /** The color of Lume, which is also the one of the agents without a color of their own. */
    val color get() = prefs.getInt("color", colors.first())
    fun paint(color: Int) { if (color != this.color) prefs.edit().putInt("color", color).apply() }
    fun provider(agent: Agent) = runCatching { Provider.valueOf(prefs.getString("provider-" + agent.id, null).orEmpty()) }.getOrDefault(Provider.GEMINI)
    /** 0: by the task, 1: always the economical model, 2: always the strong one. */
    fun strength(agent: Agent) = prefs.getInt("strength-" + agent.id, 0)
    fun choose(agent: Agent, provider: Provider, strength: Int) {
        prefs.edit().putString("provider-" + agent.id, provider.name).putInt("strength-" + agent.id, strength).commit()
    }

    // ---------- How they behave ----------

    /** Whether the agents write down by themselves what may help later. */
    var learns get() = prefs.getBoolean("learns", true); set(value) { prefs.edit().putBoolean("learns", value).commit() }
    /** When Lume reads the result aloud. 0: what was asked by voice, 1: always, 2: never. */
    var reads get() = prefs.getInt("reads", 0); set(value) { prefs.edit().putInt("reads", value).commit() }

    /** What the last search of the web got from each provider. A refusal is only a warning: the next task tries again. */
    val searches = object : Searches {
        override fun last(provider: Provider) = prefs.getInt("search-" + provider.name, -1).takeIf { it >= 0 }
        override fun was(provider: Provider, status: Int?) { if (status != last(provider)) prefs.edit().putInt("search-" + provider.name, status ?: -1).commit() }
    }
    /** Whether [agent] would work now without the search it uses. */
    fun unsearched(agent: Agent) = agent.web != Web.NONE && unsearched(provider(agent))
    fun unsearched(provider: Provider) = has(provider) && (searches.last(provider) ?: 0) != 0

    // ---------- Jobs ----------

    fun ask(who: Agent?, request: String, spoken: Boolean, routine: Habit? = null): Job {
        // "Peça ao agente Viagem para…": the name comes at the beginning of the request.
        val (agent, text) = if (who != null) who to request else named(request) ?: (pick(request) to request)
        val job = Job(agent.id, text.trim().take(1000), System.currentTimeMillis(), provider(agent),
            when (strength(agent)) { 1 -> false; 2 -> true; else -> needsStrong(agent, text) }, spoken = spoken, routine = routine?.id.orEmpty(), act = routine?.act != false)
        store.put(job)
        store.prune()
        changed(job)
        wake()
        return job
    }
    /** Does what a routine says, now. */
    fun run(habit: Habit): Job {
        val job = ask(agent(habit.agent), habit.request, habit.aloud, habit)
        // Once is once.
        habits.put(habit.copy(last = System.currentTimeMillis(), job = job.id, on = habit.on && habit.days.isNotEmpty()))
        return job
    }
    /** Goes on with the conversation of a job that ended. */
    fun follow(id: String, request: String, spoken: Boolean) = move(id) { if (it.state == State.DONE && request.isNotBlank()) it.follow(request, System.currentTimeMillis()).copy(spoken = spoken) else null }
    /** Something said or typed on the page of a job: an answer or one more request. */
    fun tell(id: String, text: String, spoken: Boolean) { if (store.get(id)?.state == State.ASKING) answer(id, text) else follow(id, text, spoken) }
    fun answer(id: String, option: String) = move(id) { if (it.state == State.ASKING) it.answered(option) else null }
    /** Goes on with a job that stopped, from where it was. */
    fun resume(id: String) = move(id) {
        if (it.state != State.STOPPED && it.state != State.FAILED) null
        else it.copy(state = State.WAITING, problem = "", ended = 0, tries = 0, rounds = if (it.rounds >= ROUNDS) 0 else it.rounds)
    }
    fun stop(id: String) {
        val job = store.get(id) ?: return
        if (job.state == State.RUNNING && working) {
            stopping = id
            Thread { Wire.cut() }.start()
        } else move(id) { if (it.state.open) it.copy(state = State.STOPPED, problem = "Você parou esta tarefa.", question = null, ended = System.currentTimeMillis()) else null }
    }
    /** The running or waiting job, or the last one that asked something. */
    fun current() = store.all().filter { it.state.open }.let { open -> open.firstOrNull { it.state == State.RUNNING } ?: open.firstOrNull { it.state == State.ASKING } ?: open.lastOrNull() }
    fun undo(id: String) = store.get(id)?.takeIf { it.made.isNotEmpty() && !it.state.open }?.let { job ->
        val (mine, lumes) = job.made.partition { it.has("fact") || it.has("habit") }
        val answer = if (lumes.isEmpty()) JSONObject() else lume("undo", JSONObject().put("made", JSONArray().apply { lumes.forEach { put(it) } }))
        if (!answer.has("error")) {
            mine.forEach { one -> one.optString("fact").takeIf { it.isNotEmpty() }?.let(memory::remove); one.optString("habit").takeIf { it.isNotEmpty() }?.let(habits::remove) }
            store.edit(id) { it.copy(made = emptyList()).did(Did.NOTE, "Você desfez o que foi criado", System.currentTimeMillis()) }?.let(::changed)
        }
        answer
    }
    /** Turns the items of a result into a checklist of Lume. Undone like anything else the job made. */
    fun checklist(id: String): JSONObject {
        val job = store.get(id) ?: return JSONObject().put("error", "Essa tarefa não existe mais.")
        val answer = lume("list", JSONObject().put("job", id).put("call", "lista-${job.past.size}").put("nome", job.title.take(60)).put("itens", JSONArray(checkable(job.result))))
        if (!answer.has("error")) store.edit(id) {
            it.copy(made = it.made + answer.optJSONArray("made").objects { one -> one }).did(Did.MAKE, answer.optString("step"), System.currentTimeMillis())
        }?.let(::changed)
        return answer
    }
    fun seen(id: String) { store.edit(id) { if (it.seen || it.state.open) null else it.copy(seen = true) }?.let(::changed) }

    private fun move(id: String, change: (Job) -> Job?) {
        val job = store.edit(id, change) ?: return
        changed(job)
        if (job.state == State.WAITING) wake()
    }
    fun pending() = store.all().filter { it.state == State.WAITING || it.state == State.RUNNING }.minByOrNull { it.created }
    fun wake() { app.startForegroundService(Door.worker()) }

    /** Tells the screen and Lume's pill. */
    fun changed(job: Job) {
        main.post { watchers.forEach { it() } }
        told.execute { report(job) }
    }
    fun gone(id: String) { told.execute { lume("report", JSONObject().put("id", id).put("gone", true)) } }
    private val told = java.util.concurrent.ThreadPoolExecutor(0, 1, 5, java.util.concurrent.TimeUnit.SECONDS, java.util.concurrent.LinkedBlockingQueue())
    private fun report(job: Job) {
        lume("report", JSONObject().put("id", job.id).put("agent", agent(job.agent).name).put("title", job.request).put("bot", agent(job.agent).bot).put("tint", agent(job.agent).color).put("state", job.state.name)
            .put("line", job.now).put("summary", if (job.state == State.DONE) job.headline else job.problem)
            .put("question", job.question?.text.orEmpty()).put("options", JSONArray(job.question?.options ?: emptyList<String>()))
            .put("undo", job.made.isNotEmpty()).put("spoken", when (reads) { 1 -> true; 2 -> false; else -> job.spoken }).put("seen", job.seen).put("at", job.ended))
    }

    fun engine() = Engine(store, ::lume, ledger, ::key, changed = ::changed, here = ::here, memory = ::known, learns = { learns }, searches = searches)
    private fun known() = memory.all().joinToString("\n") { "- [${it.id}] ${it.text}" }

    /** What the agents do in this app: the memory and the routines. */
    private fun here(what: String, about: JSONObject): JSONObject {
        fun say(text: String, step: String = "", made: JSONObject? = null) = JSONObject().put("text", text).put("step", step).put("made", JSONArray().apply { made?.let { put(it) } })
        fun no(text: String) = JSONObject().put("error", text)
        fun id() = java.util.UUID.nameUUIDFromBytes("${about.getString("job")}/${about.getString("call")}".toByteArray()).toString()
        fun habit(): Habit {
            val request = about.getString("pedido").trim().take(400).replaceFirstChar { it.uppercase() }
            val clock = java.time.LocalTime.parse(about.getString("hora").trim().padStart(5, '0'))
            val minute = clock.hour * 60 + clock.minute
            val days = about.optJSONArray("dias").strings().map { java.time.DayOfWeek.of(weekdays.indexOf(it) + 1) }.toSet()
            val date = if (days.isNotEmpty()) null else about.optString("data").trim().takeIf { it.isNotEmpty() }?.let(LocalDate::parse) ?: comingDay(minute)
            val who = pick(request).takeIf { it.id == "resumo" } ?: agent(about.getString("agent"))
            return Habit(who.id, request, minute, days, date, act = true, id = id())
        }
        return when (what) {
            "describe" -> habit().let { say("Criar esta rotina? ${it.rhythm()} às ${it.time}, ${agent(it.agent).name}: “${it.request}”" +
                (if (Skill.MAKE in agent(it.agent).skills) " Ela pode criar itens sozinha." else "")) }
            "routine" -> if (habits.all().size >= Habits.MOST) no("Já existem ${Habits.MOST} rotinas. A pessoa precisa apagar uma.") else habit().let {
                habits.put(it)
                say("Rotina criada: ${it.rhythm()} às ${it.time}.", "Criou a rotina: ${it.rhythm().replaceFirstChar { c -> c.lowercase() }} às ${it.time}", JSONObject().put("habit", it.id))
            }
            "remember" -> memory.add(about.getString("fato"), id().take(6))?.let { say("Guardado com o id ${it.id}.", "Guardou na memória: ${it.text}",
                // What was already known is not this task's to undo.
                JSONObject().put("fact", it.id).takeIf { _ -> it.id == id().take(6) }) }
                ?: no("A memória está cheia. A pessoa precisa apagar algo.")
            "forget" -> memory.remove(about.getString("id").trim('[', ']', ' '))?.let { say("Esquecido.", "Esqueceu: ${it.text}") } ?: no("Não há nada com esse id na memória.")
            else -> no("Pedido desconhecido.")
        }
    }
    fun work(id: String) {
        stopping = null
        engine().work(id) { stopping == id }
    }

    // ---------- Lume ----------

    /** Asks Lume for something. Never on the main thread: Lume may search the web to answer. */
    fun lume(what: String, about: JSONObject = JSONObject()): JSONObject = runCatching {
        val client = app.contentResolver.acquireContentProviderClient(Uri.parse("content://" + Door.AUTHORITY)) ?: error("sem Lume")
        client.use { JSONObject(requireNotNull(it.call(what, about.toString(), null)?.getString("json"))) }
    }.getOrElse { JSONObject().put("error", "O Lume não respondeu.") }

    /** Learns from Lume its color and whether it has a Gemini key. Returns whether something changed. */
    fun look(): Boolean {
        val answer = lume("look")
        if (answer.has("error")) return false
        val before = prefs.all.filterKeys { it == "color" || it == "gemini" }
        prefs.edit().putInt("color", answer.getInt("color")).putBoolean("gemini", answer.getBoolean("gemini")).commit()
        if (!answer.getBoolean("gemini")) borrowed = null
        return before != prefs.all.filterKeys { it == "color" || it == "gemini" }
    }

    /** With nothing to do and nobody looking, Gemini's key leaves the memory. */
    fun leaveSoon() {
        main.removeCallbacks(leave)
        main.postDelayed(leave, 4000)
    }
    private val leave = Runnable { if (!watched && !working) borrowed = null }
}
