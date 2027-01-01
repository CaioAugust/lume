package br.com.lume.agent

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class State(val title: String) {
    WAITING("Na fila"), RUNNING("Trabalhando"), ASKING("Precisa de você"), DONE("Pronto"), STOPPED("Parada"), FAILED("Não terminou");
    val open get() = this == WAITING || this == RUNNING || this == ASKING
}

/** What a step of the activity was about; it decides the icon. */
enum class Did { THINK, SEARCH, READ, LUME, MAKE, MUSIC, ASK, NOTE, SUM, MEMORY, ROUTINE }
data class Step(val kind: Did, val text: String, val at: Long = 0)
data class Source(val title: String, val url: String)

/** Something the AI asked to be done. It stays in the job until it has a [result], so a restart does not lose it. */
data class Call(val id: String, val name: String, val args: JSONObject, val result: String? = null, val failed: Boolean = false,
                /** What the person said about it; null while nobody asked. */
                val allowed: Boolean? = null,
                /** Started and maybe cut by a restart. */
                val begun: Boolean = false)

enum class Wait { QUESTION, PERMISSION, SWITCH, SEARCH }
/** An earlier request of the same conversation and how it ended. */
data class Exchange(val request: String, val result: String)
data class Question(val kind: Wait, val text: String, val options: List<String>, val call: String = "")

/** One task, from the request to the result. What was said to the AI is kept apart, in [JobStore.history]. */
data class Job(
    val agent: String,
    val request: String,
    val created: Long,
    val provider: Provider = Provider.GEMINI,
    val strong: Boolean = false,
    val web: Boolean = true,
    val spoken: Boolean = false,
    val id: String = UUID.randomUUID().toString(),
    val state: State = State.WAITING,
    val ended: Long = 0,
    /** Answers of the AI so far. */
    val rounds: Int = 0,
    /** How many lines of the history are part of this job. */
    val kept: Int = 0,
    /** Times it was picked up again without moving on. */
    val tries: Int = 0,
    val calls: List<Call> = emptyList(),
    val steps: List<Step> = emptyList(),
    val sources: List<Source> = emptyList(),
    /** What was created in Lume, as Lume described it, for "Desfazer". */
    val made: List<JSONObject> = emptyList(),
    /** What each tool answered, in short, in case another provider has to go on from here. */
    val log: List<String> = emptyList(),
    val question: Question? = null,
    val result: String = "",
    val problem: String = "",
    val cost: Double = 0.0,
    val seen: Boolean = false,
    /** The routine that started it, and whether it may change something in Lume. */
    val routine: String = "",
    val act: Boolean = true,
    /** What was asked before [request] in the same conversation. */
    val past: List<Exchange> = emptyList(),
    /** Whether the AI has already received [request]. */
    val told: Boolean = false,
    /** When [request] was made; [created] is when the conversation started. */
    val began: Long = created,
) {
    /** What the conversation is about, for the lists. */
    val title get() = past.firstOrNull()?.request ?: request
    val model get() = if (strong) provider.strong else provider.light
    /** The first line of the result, which Lume says out loud. */
    val headline get() = result.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.removePrefix("## ")?.removePrefix("> ")?.removePrefix("• ").orEmpty()
    val now get() = when (state) {
        State.RUNNING -> steps.lastOrNull()?.text ?: "Pensando no primeiro passo"
        State.ASKING -> question?.text ?: state.title
        State.DONE -> headline
        State.FAILED, State.STOPPED -> problem.ifEmpty { state.title }
        State.WAITING -> "Começa quando a tarefa atual terminar"
    }

    /** Another request after the result: the same conversation goes on. */
    fun follow(text: String, at: Long) = copy(request = text.trim().take(1000), past = (past + Exchange(request, result)).takeLast(8), told = false, began = at, state = State.WAITING, ended = 0,
        rounds = 0, tries = 0, steps = emptyList(), sources = emptyList(), log = emptyList(), result = "", problem = "", seen = false, question = null)

    fun did(kind: Did, text: String, at: Long) = copy(steps = (steps + Step(kind, text.take(160), at)).takeLast(80))

    fun json(): JSONObject = JSONObject().put("agent", agent).put("request", request).put("created", created)
        .put("provider", provider.name).put("strong", strong).put("web", web).put("spoken", spoken).put("id", id).put("state", state.name)
        .put("ended", ended).put("rounds", rounds).put("kept", kept).put("tries", tries)
        .put("calls", array(calls) { JSONObject().put("id", it.id).put("name", it.name).put("args", it.args).put("result", it.result ?: JSONObject.NULL)
            .put("failed", it.failed).put("allowed", it.allowed ?: JSONObject.NULL).put("begun", it.begun) })
        .put("steps", array(steps) { JSONObject().put("kind", it.kind.name).put("text", it.text).put("at", it.at) })
        .put("sources", array(sources) { JSONObject().put("title", it.title).put("url", it.url) })
        .put("made", array(made) { it }).put("log", array(log) { it })
        .put("question", question?.let { JSONObject().put("kind", it.kind.name).put("text", it.text).put("options", JSONArray(it.options)).put("call", it.call) } ?: JSONObject.NULL)
        .put("result", result).put("problem", problem).put("cost", cost).put("seen", seen)
        .put("routine", routine).put("act", act).put("told", told).put("began", began)
        .put("past", array(past) { JSONObject().put("request", it.request).put("result", it.result) })

    companion object {
        private fun <T> array(items: List<T>, one: (T) -> Any) = JSONArray().apply { items.forEach { put(one(it)) } }

        fun from(o: JSONObject) = Job(o.getString("agent"), o.getString("request"), o.getLong("created"),
            Provider.valueOf(o.getString("provider")), o.getBoolean("strong"), o.getBoolean("web"), o.getBoolean("spoken"), o.getString("id"),
            State.valueOf(o.getString("state")), o.getLong("ended"), o.getInt("rounds"), o.getInt("kept"), o.getInt("tries"),
            o.getJSONArray("calls").objects { Call(it.getString("id"), it.getString("name"), it.getJSONObject("args"),
                if (it.isNull("result")) null else it.getString("result"), it.getBoolean("failed"),
                if (it.isNull("allowed")) null else it.getBoolean("allowed"), it.getBoolean("begun")) },
            o.getJSONArray("steps").objects { Step(Did.valueOf(it.getString("kind")), it.getString("text"), it.getLong("at")) },
            o.getJSONArray("sources").objects { Source(it.getString("title"), it.getString("url")) },
            o.getJSONArray("made").objects { it }, o.getJSONArray("log").strings(),
            o.optJSONObject("question")?.let { Question(Wait.valueOf(it.getString("kind")), it.getString("text"), it.getJSONArray("options").strings(), it.getString("call")) },
            o.getString("result"), o.getString("problem"), o.getDouble("cost"), o.getBoolean("seen"),
            // Not in the tasks of version 1.0.
            o.optString("routine"), o.optBoolean("act", true), o.optJSONArray("past").objects { Exchange(it.getString("request"), it.getString("result")) },
            o.optBoolean("told", true), o.optLong("began", o.getLong("created")))
    }
}

fun <T> JSONArray?.objects(one: (JSONObject) -> T): List<T> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }.map(one)
fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }.filter { it.isNotBlank() }

/**
 * The jobs, one file each, and what was said to the AI in each, one line per message. A message is only part of the
 * job once the job counts it ([Job.kept]), so a write cut in half is ignored and written again.
 */
class JobStore(private val dir: File) {
    private val jobs = LinkedHashMap<String, Job>()

    init {
        dir.mkdirs()
        dir.listFiles { file -> file.name.endsWith(".json") }.orEmpty()
            .mapNotNull { runCatching { Job.from(JSONObject(it.readText())) }.getOrNull() }
            .sortedBy { it.began }.forEach { jobs[it.id] = it }
    }

    /** Newest first. */
    @Synchronized fun all(): List<Job> = jobs.values.sortedByDescending { it.began }
    @Synchronized fun get(id: String): Job? = jobs[id]
    @Synchronized fun put(job: Job) {
        jobs[job.id] = job
        val part = File(dir, job.id + ".part")
        part.writeText(job.json().toString())
        part.renameTo(File(dir, job.id + ".json"))
    }
    /** Changes a job that may have changed meanwhile. [change] returns null to leave it alone. */
    @Synchronized fun edit(id: String, change: (Job) -> Job?): Job? = jobs[id]?.let(change)?.also(::put)
    @Synchronized fun remove(id: String) {
        jobs.remove(id)
        File(dir, "$id.json").delete()
        forget(id)
    }

    private fun lines(id: String) = File(dir, "$id.talk")
    /** Whether the conversation with the AI is still here to go on from. */
    fun remembers(id: String) = lines(id).exists()
    fun history(id: String, kept: Int): List<JSONObject> = lines(id).takeIf { it.exists() && kept > 0 }
        ?.useLines { all -> all.take(kept).map { JSONObject(it) }.toList() } ?: emptyList()
    /** Adds messages after the [kept] ones and returns how many there are now. */
    fun append(id: String, kept: Int, items: List<JSONObject>): Int {
        val file = lines(id)
        if (kept == 0) file.delete()
        else {
            // What a restart left behind after the last counted message.
            val count = file.useLines { it.count() }
            if (count > kept || !file.endsWithBreak()) file.writeText(file.useLines { all -> all.take(kept).toList() }.joinToString("\n", postfix = "\n"))
        }
        file.appendText(items.joinToString("") { it.toString().replace("\n", " ") + "\n" })
        return kept + items.size
    }
    private fun File.endsWithBreak() = java.io.RandomAccessFile(this, "r").use { it.length() > 0 && run { it.seek(it.length() - 1); it.read() == '\n'.code } }
    fun forget(id: String) { lines(id).delete() }

    /** Old finished jobs leave; the open ones never do. Only the last conversations are kept whole. */
    @Synchronized fun prune(keep: Int = 40, whole: Int = 8) = all().filterNot { it.state.open }.let { done ->
        done.drop(whole).filter { it.state == State.DONE }.forEach { forget(it.id) }
        done.drop(keep).forEach { remove(it.id) }
    }
}
