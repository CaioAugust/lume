package br.com.lume.agent

import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.FrameLayout
import br.com.lume.*

sealed interface Place {
    object Home : Place
    object Tasks : Place
    object Routines : Place
    object Memory : Place
    /** Ajustes, or one of its topics. */
    data class Setup(val topic: Topic? = null) : Place
    data class One(val agent: String) : Place
    /** The name, the mascot, the color and what an agent may do. */
    data class Look(val agent: String, val tab: Int = 0) : Place
    data class Task(val id: String) : Place
    data class Routine(val habit: Habit, val fresh: Boolean) : Place
}
/** The sections of the side menu. The other places are opened from them and go back to them. */
val Place.main get() = this is Place.Home || this is Place.Tasks || this is Place.Routines || this is Place.Memory || this == Place.Setup()

/** What Lume lends to its agents: they are a page of it and use its screen, its dialogs, its keyboard and its microphone. */
interface AgentHost {
    val root: FrameLayout
    /** The color of Lume. */
    val color: Int
    /** A dialog or a field of text over the page. The page is drawn again when it closes. */
    val formOpen: Boolean
    fun closeForm()
    fun dialog(w: Int, h: Int, fill: FrameLayout.() -> Unit)
    fun confirm(title: String, text: String, action: String, done: () -> Unit)
    fun input(title: String, hint: String, action: String, secure: Boolean, limit: Int, value: String, submit: (String) -> Unit)
    /** A short notice, at the top if [high]. */
    fun note(text: String, high: Boolean)
    /** Hears a request for the agent [who] or about the task [job] and brings it to [AgentScreen.heard]. */
    fun hear(who: String?, job: String?)
    /** Back to the screen that opened the agents. */
    fun leave()
}

/** The pages of Lume Agents, drawn where the pages of Lume are. */
class AgentScreen(private val lume: Activity, private val desk: AgentHost) : ContextWrapper(lume) {
    val root get() = desk.root
    var place: Place = Place.Home
        private set
    private val trail = ArrayDeque<Place>()
    /** Whether the page of the agents is the one showing. */
    var open = false
        private set
    /** Whether the page is being drawn because someone came to it, and not because something changed in it. */
    var arriving = false
        private set
    /** How far each list on screen was scrolled, kept while it is drawn again. */
    val scrolled = HashMap<String, Int>()
    /** The task Lume is reading aloud. */
    var reading: String? = null
    val isDestroyed get() = lume.isDestroyed
    fun runOnUiThread(work: () -> Unit) = lume.runOnUiThread(work)

    /** The tasks that were still going when this page last looked. */
    private val going = mutableSetOf<String>()
    /** With this page open the pill is not there to tell, so what was asked by voice is answered by voice from here. */
    private fun news() = Office.store.all().forEach { job ->
        if (job.state == State.RUNNING || job.state == State.WAITING) going += job.id
        else if (going.remove(job.id) && reading == null && !desk.formOpen && (Office.reads == 1 || Office.reads == 0 && job.spoken))
            when (job.state) { State.DONE -> job.headline; State.ASKING -> job.question?.text; else -> null }?.takeIf { it.isNotBlank() }?.let { readAloud(job, it) }
    }
    /** Whether a task that moves on is seen in this place. */
    val tells get() = place is Place.Home || place is Place.Task || place is Place.Tasks || place is Place.One
    private val redraw = { news(); if (tells) draw() }
    /** Whether the task on screen is being done: Lume does not go to rest while it is watched. */
    val atWork get() = (place as? Place.Task)?.let { Office.store.get(it.id)?.state } == State.RUNNING

    init {
        Office.open(this)
        // An app that was forced to stop loses its alarms; opening the agents brings them back.
        Office.habits.restore()
    }

    // ---------- The page, for Lume ----------

    /** Chooses what [show] draws: a task, the settings or the beginning. Going back from there leaves the agents. */
    fun begin(job: String? = null, setup: Boolean = false) {
        trail.clear()
        scrolled.clear()
        place = when {
            job != null && Office.store.get(job) != null -> Place.Task(job)
            // Lume still remembers a task that was cleared here.
            job != null -> { Office.gone(job); Place.Tasks }
            setup -> Place.Setup()
            else -> Place.Home
        }
    }
    /** Draws the page. [fresh]: someone just came to it. */
    fun show(fresh: Boolean) {
        Office.paint(desk.color)
        if (!open) {
            open = true
            Office.watched = true
            Office.watchers += redraw
            going.clear()
            news()
            Thread { if (Office.look()) runOnUiThread { draw() } }.start()
        }
        arriving = fresh
        draw()
        arriving = false
    }
    /** Another page of Lume, or another app, is in front. The place is kept. */
    fun hide() {
        if (!open) return
        open = false
        Office.watchers -= redraw
        Office.watched = false
        Office.leaveSoon()
    }
    /** What Lume heard for the agents, before it shows this page again. */
    fun heard(text: String, who: String?, job: String?) {
        if (job != null && Office.store.get(job) != null) Office.tell(job, text, spoken = true)
        else step(Place.Task(Office.ask(agents.firstOrNull { it.id == who }, text, spoken = true).id))
    }

    // ---------- Going around ----------

    private fun step(next: Place) {
        if (next.main) trail.clear()
        else if (next != place && !(next is Place.Task && place is Place.Task)) trail.addLast(place)
        place = next
        scrolled.clear()
    }
    private fun arrive() {
        arriving = true
        draw()
        arriving = false
        root.turn()
    }
    fun go(next: Place) { step(next); arrive() }
    /** The same place with something changed in it: nothing arrives again. */
    fun swap(next: Place) { place = next; draw() }
    /** Remembers what was changed by a control that already shows it. */
    fun hold(next: Place) { place = next }
    fun back() {
        if (trail.isEmpty()) return leave()
        place = trail.removeLast()
        scrolled.clear()
        arrive()
    }
    fun leave() = desk.leave()

    /** Whose page is open: its color tints the whole screen. */
    private fun whose(): Agent? = when (val here = place) {
        is Place.One -> agent(here.agent)
        is Place.Look -> agent(here.agent)
        is Place.Task -> Office.store.get(here.id)?.let { agent(it.agent) }
        is Place.Routine -> agent(here.habit.agent)
        else -> null
    }

    fun draw() {
        if (!open || desk.formOpen) return
        root.removeAllViews()
        val color = whose()?.tint ?: Office.color
        if (color != accent) palette = Palette(color)
        (root.parent as Stage).setBackgroundColor(bg)
        when (val here = place) {
            Place.Home -> homePage()
            Place.Tasks -> tasksPage()
            Place.Routines -> routinesPage()
            Place.Memory -> memoryPage()
            is Place.Setup -> setupPage(here.topic)
            is Place.One -> agentPage(agent(here.agent))
            is Place.Look -> lookPage(agent(here.agent), here.tab)
            is Place.Task -> Office.store.get(here.id)?.let(::taskPage) ?: back()
            is Place.Routine -> routinePage(here.habit, here.fresh)
        }
    }

    // ---------- Over the page ----------

    fun closeForm() = desk.closeForm()
    fun dialog(w: Int, h: Int, fill: FrameLayout.() -> Unit) = desk.dialog(w, h, fill)
    fun confirm(title: String, text: String, action: String, done: () -> Unit) = desk.confirm(title, text, action, done)
    fun input(title: String, hint: String, action: String, secure: Boolean = false, limit: Int = 600, value: String = "", submit: (String) -> Unit) =
        desk.input(title, hint, action, secure, limit, value, submit)
    /** On a task, the bottom is where the conversation goes on, so the note comes at the top. */
    fun note(text: String) { if (open) desk.note(text, high = place is Place.Task) }

    fun browse(url: String) {
        if (runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) }.isFailure)
            note("Este aparelho não tem navegador. A fonte é ${host(url)}.")
    }

    /** Types a request. Without an agent, the best one for it is chosen. */
    fun ask(agent: Agent?) = input(agent?.let { "Pedir a ${it.name}" } ?: "O que você precisa?", (agent ?: agent("casa")).ideas.firstOrNull() ?: "Escreva o pedido", "Pedir") { start(agent, it) }
    fun start(who: Agent?, request: String) {
        val provider = Office.provider(who ?: pick(request))
        if (!Office.has(provider)) return note("Falta a chave do ${provider.title}. Cadastre em Ajustes, Inteligência.")
        go(Place.Task(Office.ask(who, request, spoken = false).id))
    }
    fun listen(who: Agent? = null, job: String? = null) = desk.hear(who?.id, job)
    /** Does something in Lume and tells how it went. */
    fun tell(work: () -> org.json.JSONObject?, done: String) = Thread {
        val answer = work()
        runOnUiThread { note(answer?.optString("error")?.ifBlank { null } ?: done) }
    }.start()
}
