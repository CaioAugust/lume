package br.com.lume

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** One task of Lume Agents, as it told Lume. */
data class AgentTask(val id: String, val agent: String, val title: String, val state: String, val line: String = "", val summary: String = "", val question: String = "",
                     val options: List<String> = emptyList(), val undo: Boolean = false, val spoken: Boolean = false, val seen: Boolean = false, val at: Long = 0,
                     /** The mascot of the agent and its color; without them, the picture of the agents in the color of Lume. */
                     val bot: Int = -1, val tint: Int = 0) {
    val running get() = state == "RUNNING"
    val asking get() = state == "ASKING"
    val done get() = state == "DONE"
    val liveId get() = "agent:$id"
    /** In the pill while it works, while it waits for an answer, and after it ends until someone looks. */
    val live get() = running || asking || !seen && state in listOf("DONE", "FAILED") && now() - at < 86_400_000L
    val headline get() = when { running -> "$agent trabalhando"; asking -> "$agent pergunta"; done -> "$agent terminou"; else -> "$agent parou" }
    val detail get() = when { running -> line; asking -> question; else -> summary }

    fun json(): JSONObject = JSONObject().put("id", id).put("agent", agent).put("title", title).put("state", state).put("line", line).put("summary", summary)
        .put("question", question).put("options", JSONArray(options)).put("undo", undo).put("spoken", spoken).put("seen", seen).put("at", at)
        .put("bot", bot).put("tint", tint)
    companion object {
        fun from(o: JSONObject) = AgentTask(o.getString("id"), o.getString("agent"), o.optString("title"), o.getString("state"), o.optString("line"), o.optString("summary"),
            o.optString("question"), o.optJSONArray("options")?.let { all -> (0 until all.length()).map { all.getString(it) } }.orEmpty(), o.optBoolean("undo"),
            o.optBoolean("spoken"), o.optBoolean("seen"), o.optLong("at"), o.optInt("bot", -1).takeIf { it in bots.indices } ?: -1, o.optInt("tint"))
    }
}

/** What Lume knows about its agents: only what they reported. Used on the main thread. */
object AgentDesk {
    private var tasks: List<AgentTask>? = null

    fun all(prefs: SharedPreferences): List<AgentTask> = tasks ?: runCatching {
        JSONArray(prefs.getString("agentTasks", "[]")).let { all -> (0 until all.length()).map { AgentTask.from(all.getJSONObject(it)) } }
    }.getOrDefault(emptyList()).also { tasks = it }
    fun find(prefs: SharedPreferences, liveId: String) = all(prefs).firstOrNull { it.liveId == liveId }
    /** What to talk about: a question first, then the work, then the last result. */
    fun current(prefs: SharedPreferences) = all(prefs).let { list -> list.firstOrNull { it.asking } ?: list.firstOrNull { it.running } ?: list.firstOrNull { it.state == "WAITING" } ?: list.firstOrNull() }

    private fun keep(prefs: SharedPreferences, list: List<AgentTask>) {
        // The newest first. The history is in Lume Agents.
        tasks = list.take(6)
        prefs.edit().putString("agentTasks", JSONArray().apply { tasks!!.forEach { put(it.json()) } }.toString()).apply()
    }
    fun seen(prefs: SharedPreferences, liveId: String) {
        val list = all(prefs)
        if (list.any { it.liveId == liveId && !it.seen && !it.running && !it.asking }) keep(prefs, list.map { if (it.liveId == liveId) it.copy(seen = true) else it })
    }

    fun report(prefs: SharedPreferences, about: JSONObject) {
        val list = all(prefs)
        val id = about.getString("id")
        if (about.optBoolean("gone")) return keep(prefs, list.filterNot { it.id == id }).also { MainActivity.current?.desk?.sync() }
        val old = list.firstOrNull { it.id == id }
        val task = AgentTask.from(about).let { if (old?.seen == true && old.state == it.state) it.copy(seen = true) else it }
        if (task == old) return
        keep(prefs, listOf(task) + list.filterNot { it.id == id })
        val app = MainActivity.current ?: return
        val news = task.state != old?.state && (task.asking || !task.seen && (task.done || task.state == "FAILED"))
        if (news) app.agentNews(task) else app.desk?.sync()
    }
}

private fun AgentTask.speech() = when {
    asking -> question + if (options.isEmpty() || options == listOf("Sim", "Não")) "" else " " + options.dropLast(1).joinToString(", ") + (if (options.size > 1) " ou " else "") + options.last() + "?"
    done -> summary
    else -> "O agente $agent parou. $summary"
}

/** Something an agent finished or needs. It never interrupts a conversation, a capture or the night. */
private fun MainActivity.agentNews(task: AgentTask, wait: Int = 8) {
    val occupied = busy || voice != null || chatListening || alarm != null || formOpen || speech.active
    when {
        // Their own page shows it, and reads it aloud if it should.
        page == Page.AGENTS -> if (!agentScreen.tells) floatNotice(task.headline)
        occupied -> {
            desk?.sync()
            if (wait > 0) root.postDelayed({
                if (MainActivity.current === this && AgentDesk.find(prefs, task.liveId)?.let { it.state == task.state && !it.seen } == true) agentNews(task, wait - 1)
            }, 2500)
        }
        page == Page.HOME && (notice == null || notice is Notice.Open) || page == Page.CHAT || page == Page.AMBIENT && !ambientNight -> agentShow(task)
        page == Page.HOME || page == Page.AMBIENT -> desk?.sync()
        else -> floatNotice(task.headline)
    }
}
private fun MainActivity.agentShow(task: AgentTask) =
    announce(Notice.Open(task.liveId), task.speech(), if (task.done) Mood.HAPPY else Mood.CALM, readAloud = task.spoken, answer = true)

private fun MainActivity.agentSays(text: String, line: String = "Lume Agents", miss: Boolean = false) =
    announce(Notice.Message(line, text, R.drawable.ic_agent, Page.HOME, miss), text, if (miss) Mood.CONFUSED else Mood.CALM)

/** The page of the agents, or one task of theirs. It goes back to the screen that opened it. */
fun MainActivity.openAgents(job: String? = null, setup: Boolean = false) {
    if (page != Page.AGENTS) agentsReturn = if (page == Page.MENU || page == Page.SETTINGS) page else Page.HOME
    agentScreen.begin(job, setup)
    show(Page.AGENTS)
}
/** What the pages of the agents use of Lume. */
fun MainActivity.agentHost(): br.com.lume.agent.AgentHost {
    val app = this
    return object : br.com.lume.agent.AgentHost {
        override val root get() = app.root
        override val color get() = app.look().color
        override val formOpen get() = app.formOpen
        override fun closeForm() = app.closeForm()
        override fun dialog(w: Int, h: Int, fill: android.widget.FrameLayout.() -> Unit) = app.dialog(w, h, fill)
        override fun confirm(title: String, text: String, action: String, done: () -> Unit) = app.confirm(title, text, action, done)
        override fun input(title: String, hint: String, action: String, secure: Boolean, limit: Int, value: String, submit: (String) -> Unit) =
            app.input(title, hint, value, action, secure, limit, submit)
        override fun note(text: String, high: Boolean) = app.floatNotice(text, high)
        override fun hear(who: String?, job: String?) {
            app.dictation = Dictation(who, job)
            app.listen()
            // Without permission or with an answer on the way, nothing is being heard.
            if (app.page != Page.LISTEN) app.dictation = null
        }
        override fun leave() = app.show(app.agentsReturn)
    }
}
/** Sends [action] to the agents, which work with their screen closed. */
fun MainActivity.tellAgent(action: String, job: String = "", text: String = "", who: String? = null, spoken: Boolean = false) = runCatching {
    startForegroundService(Door.worker(action).putExtra(Door.JOB, job).putExtra(Door.TEXT, text).putExtra(Door.WHO, who).putExtra(Door.SPOKEN, spoken))
}.isSuccess

fun MainActivity.agents(order: AgentOrder) {
    val task = AgentDesk.current(prefs)
    when (order) {
        AgentOrder.Open -> openAgents()
        AgentOrder.Stop -> if (task != null && (task.running || task.asking || task.state == "WAITING")) { tellAgent(Door.STOP, task.id); agentSays("Parei o agente ${task.agent}.") }
            else agentSays("Nenhum agente está trabalhando.")
        AgentOrder.Status -> when {
            task == null || !task.running && !task.asking && now() - task.at > 86_400_000L -> agentSays("Nenhum agente está trabalhando.")
            task.running -> announce(Notice.Open(task.liveId), "O agente ${task.agent} ainda está trabalhando. ${task.line}")
            else -> announce(Notice.Open(task.liveId), task.speech())
        }
        is AgentOrder.Ask -> if (!tellAgent(Door.ASK, text = order.text, who = order.who, spoken = true)) agentSays("Não consegui chamar o agente.", miss = true)
            else announce(Notice.Message("Aviso quando terminar", "Deixa comigo", R.drawable.ic_agent, Page.HOME), "Deixa comigo. Aviso quando terminar.", Mood.HAPPY)
    }
}

private val yes = Regex("""^(?:sim|pode|pode sim|pode ser|claro|isso|isso mesmo|autorizo|confirmo|confirma|ok|manda ver|ta bom|esta bem)$""")
private val no = Regex("""^(?:nao|nao pode|melhor nao|nao autorizo|deixa pra la|deixa|cancela|cancelar|negativo)$""")
/** The option of the question that was said, or null when it was something else. */
fun spokenOption(text: String, options: List<String>): String? {
    val s = clean(text).simple()
    val plain = numerical(s)
    options.firstOrNull { it.simple() == s || numerical(it.simple()) == plain }?.let { return it }
    val said = plain.removePrefix("para ").removePrefix("pra ").removePrefix("com o ").removePrefix("o ").removeSuffix(" pessoas").trim()
    options.firstOrNull { numerical(it.simple()) == said }?.let { return it }
    return when {
        "Sim" in options && yes.matches(s) -> "Sim"
        "Não" in options && no.matches(s) -> "Não"
        "Parar" in options && no.matches(s) -> "Parar"
        // "Quer continuar com outro?" with a single other.
        "Parar" in options && options.size == 2 && yes.matches(s) -> options.first()
        else -> null
    }
}
/** "Sim" after an agent asked is for the agent. Returns whether the request was an answer. */
fun MainActivity.answersAgent(text: String): Boolean {
    val task = AgentDesk.all(prefs).firstOrNull { it.asking } ?: return false
    val option = spokenOption(text, task.options) ?: return false
    if (!tellAgent(Door.ANSWER, task.id, option, spoken = true)) return false
    history.add(Turn(true, text))
    agentSays(if (option == "Não" || option == "Parar") "Certo, não vou fazer." else "Certo, vou continuar.")
    return true
}

/** A request being heard for the agent [who], or about the task [job]. */
class Dictation(val who: String?, val job: String?)

/** Takes [text], or nothing when nothing was heard, to the page of the agents, if it was heard for them. */
fun MainActivity.dictated(text: String?): Boolean {
    val order = dictation ?: return false
    dictation = null
    if (text != null) agentScreen.heard(text, order.who, order.job)
    show(Page.AGENTS)
    if (text == null) agentScreen.note("Não ouvi nada. Toque no microfone para falar de novo.")
    return true
}
/** Gives up hearing and goes back to where the microphone was touched. */
fun MainActivity.stopHearing() {
    val back = if (dictation != null) Page.AGENTS else Page.HOME
    dictation = null
    show(back)
}
