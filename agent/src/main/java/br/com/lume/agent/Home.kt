package br.com.lume.agent

import android.view.Gravity
import android.widget.FrameLayout
import br.com.lume.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun greeting(hour: Int) = when (hour) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" }
fun moment(at: Long, today: LocalDate = LocalDate.now()): String {
    val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    val day = when (time.toLocalDate()) { today -> "hoje"; today.minusDays(1) -> "ontem"; today.plusDays(1) -> "amanhã"; else -> time.format(DateTimeFormatter.ofPattern("d/M")) }
    return "$day às ${time.format(DateTimeFormatter.ofPattern("HH:mm"))}"
}

// ---------- Início ----------

fun AgentScreen.homePage() {
    val hour = LocalTime.now().hour
    section(greeting(hour))
    with(root) {
        val today = Office.ledger.today()
        if (today > 0) label("Hoje: " + money(today), Type.SUPPORT, 736, 12, 200, 56, muted, alignRight)
        composer(this, "O que vamos resolver?", SIDE, 84, WIDE, 72, null, { ask(null) }, { listen() })
    }
    // A task in progress, waiting or not seen yet takes the place of the suggestions.
    val job = Office.current() ?: Office.store.all().firstOrNull()?.takeIf { !it.seen }
    val top = if (job != null) { liveCard(job, 168); 276 } else {
        val ideas = suggestions(hour)
        val widths = ideas.map { (_, text) -> textWidth(this, text, Type.SUPPORT) + 72 }
        val line = strip(SIDE, 168, WIDE, 56, widths.sum() + 8 * ideas.size, "ideas")
        var x = 0
        ideas.forEachIndexed { i, (who, text) ->
            line.box(x, 0, widths[i], 56).apply {
                contentDescription = "$text, com ${who.name}"
                press(panel, 28) { start(who, text) }
                face(who, 12, 12, 32)
                label(text, Type.SUPPORT, 52, 0, widths[i] - 60, 56)
            }
            x += widths[i] + 8
        }
        236
    }
    val h = 472 - top
    val more = agents.size < Team.MOST
    // Four and a bit: the one that is cut shows that there are more.
    val w = 184
    val row = strip(SIDE, top, WIDE + 24, h, (agents.size + if (more) 1 else 0) * (w + 12) + 12, "agents")
    val size = minOf(104, h - 124)
    fun words(card: FrameLayout, name: String, line: String) {
        card.label(name, Type.STRONG, 8, h - 100, w - 16, align = center)
        card.label(line, Type.SUPPORT, 12, h - 70, w - 24, 48, muted, Gravity.CENTER_HORIZONTAL, 2).lineHeight = 22
    }
    agents.forEachIndexed { i, agent ->
        val card = row.box(i * (w + 12), 0, w, h - 8)
        card.contentDescription = agent.name + ". " + agent.line
        card.press(0, 20) { go(Place.One(agent.id)) }
        card.lit(glow(agent.tint, 20, 140f, y = .3f))
        card.face(agent, (w - size) / 2, (h - 100 - size) / 2, size)
        words(card, agent.name, agent.line.removeSuffix("."))
        // One after the other, like the icons in Aplicativos.
        if (arriving) card.enter(20L * i)
    }
    if (more) row.box(agents.size * (w + 12), 0, w, h - 8).apply {
        contentDescription = "Criar um agente"
        press(panel, 20) { newAgent() }
        box((w - 72) / 2, (h - 100 - 72) / 2, 72, 72, raised, 36).icon(R.drawable.ic_add, 20, 20, 32, accent)
        words(this, "Criar agente", "Nome, rosto e função do seu jeito")
    }
}

/** What is going on, with its mascot, on the first page. */
private fun AgentScreen.liveCard(job: Job, y: Int) {
    val who = agent(job.agent)
    val card = root.box(SIDE, y, WIDE, 96)
    card.contentDescription = "${who.name}: ${job.title}. ${job.now}"
    card.press(0, 20) { go(Place.Task(job.id)) }
    card.lit(glow(who.tint, 20, 260f, x = .06f, y = .5f))
    if (job.state == State.RUNNING) card.place(Busy(this, who), 16, 8, 80, 80) else card.face(who, 24, 16, 64)
    val name = when (job.state) { State.ASKING -> "Responder"; State.DONE -> "Ver resultado"; State.RUNNING, State.WAITING -> "Acompanhar"; else -> "Ver" }
    val w = card.fit(name)
    val room = WIDE - 112 - 36 - w
    card.label(job.title, Type.STRONG, 112, 20, room)
    card.label(job.now, Type.BODY, 112, 48, room, tint = if (job.state == State.ASKING) who.tint else muted)
    card.button(name, WIDE - 24 - w, 20, w, role = if (job.state == State.ASKING || job.state == State.DONE) Role.PRIMARY else Role.RAISED) { go(Place.Task(job.id)) }
}

/** Makes an agent in two questions; the rest is chosen on its page. */
fun AgentScreen.newAgent() = input("Como ele vai se chamar?", "Ex.: Jardim", "Continuar", limit = 24) { name ->
    input("O que ${name.replaceFirstChar { it.uppercase() }} faz?", "Ex.: cuida das plantas e lembra de regar", "Criar", limit = 400) { job ->
        val made = Team.create(name.replaceFirstChar { it.uppercase() }, job)
        go(Place.One(made.id))
        go(Place.Look(made.id))
    }
}

// ---------- One agent ----------

fun AgentScreen.agentPage(agent: Agent) {
    head(agent.name)
    with(root) {
        corner("Personalizar", role = Role.SECONDARY) { go(Place.Look(agent.id)) }
        hero(agent, agent.line).apply {
            button("Digitar", 24, 292, 168, role = Role.RAISED) { ask(agent) }
            action(R.drawable.ic_mic, "Falar com ${agent.name}", 204, 284, LARGE, Role.PRIMARY, glyph = 32) { listen(agent) }
        }
    }
    val done = Office.store.all().filter { it.agent == agent.id }.take(6)
    val ideas = agent.ideas.ifEmpty { listOf("O que você sabe fazer?") }
    val provider = Office.provider(agent)
    val how = when (Office.strength(agent)) { 1 -> "sempre com ${provider.light.title}"; 2 -> "sempre com ${provider.strong.title}"; else -> "conforme a tarefa" }
    // Whoever lives on the search says so before taking a request.
    val blind = agent.web == Web.NEEDS && Office.unsearched(agent)
    val tall = (if (blind) 92 else 0) + 32 + ideas.size * 68 + 20 + 76 + if (done.isEmpty()) 0 else 52 + done.size * 84
    val list = list(344, 84, 592, 396, tall + 16, "agent")
    var y = 0
    if (blind) {
        list.row("Sem busca na web", "O ${provider.title} recusou na última vez. Veja como liberar", 0, 592, icon = R.drawable.ic_search) { searchHelp(provider) }.icon(R.drawable.ic_next_month, 548, 26, 24, muted)
        y = 92
    }
    list.label("Experimente", Type.SUPPORT, 4, y, 400, tint = muted)
    y += 32
    ideas.forEach { idea ->
        list.box(0, y, 592, 60).apply {
            contentDescription = idea
            press(panel, 30) { start(agent, idea) }
            label(idea, Type.STRONG, 24, 0, 500, 60)
            icon(R.drawable.ic_next_month, 548, 18, 24, accent)
        }
        y += 68
    }
    y += 20
    list.row("Pensa com o ${provider.title}", how.replaceFirstChar { it.uppercase() }, y, 592, icon = R.drawable.ic_star) { go(Place.Look(agent.id, 3)) }.icon(R.drawable.ic_next_month, 548, 26, 24, muted)
    y += 76
    if (done.isNotEmpty()) {
        list.label("Últimas tarefas", Type.SUPPORT, 4, y + 20, 400, tint = muted)
        y += 52
        done.forEach { job -> jobRow(list, job, y, 592, face = false); y += 84 }
    }
}
/** The mascot, large, in the light of its color. */
fun AgentScreen.hero(agent: Agent, line: String, name: String = ""): FrameLayout = root.box(24, 84, 296, 372).apply {
    background = glow(agent.tint, 20, 240f, y = .34f)
    face(agent, 60, 28, 176)
    if (name.isNotEmpty()) label(name, Type.HEADLINE, 16, 224, 264, align = center)
    label(line, Type.BODY, 24, if (name.isEmpty()) 216 else 264, 248, 84, if (name.isEmpty()) white else muted, Gravity.CENTER_HORIZONTAL, if (name.isEmpty()) 2 else 3)
}

// ---------- Tarefas ----------

fun State.icon() = when (this) {
    State.WAITING, State.RUNNING -> R.drawable.ic_schedule
    State.ASKING -> R.drawable.ic_notifications_none
    State.DONE -> R.drawable.ic_check_circle_outline
    State.STOPPED -> R.drawable.ic_stop
    State.FAILED -> R.drawable.ic_close
}

/** A task in a list: who did it, what it was and how it is. */
fun AgentScreen.jobRow(list: FrameLayout, job: Job, y: Int, w: Int, face: Boolean = true) {
    val who = agent(job.agent)
    val fresh = job.state == State.ASKING || !job.seen && !job.state.open
    val left = if (face) 80 else 64
    list.box(0, y, w, 76).apply {
        contentDescription = "${job.title}, ${who.name}, ${job.state.title}"
        press(panel, 20) { go(Place.Task(job.id)) }
        if (face) face(who, 16, 14, 48) else icon(job.state.icon(), 24, 26, 24, if (fresh) accent else muted)
        label(job.title, Type.STRONG, left, 12, w - left - 120)
        label("${job.state.title} · ${moment(job.began)}" + if (job.routine.isEmpty()) "" else " · rotina", Type.SUPPORT, left, 40, w - left - 120, tint = if (fresh) who.tint else muted)
        label(money(job.cost), Type.SUPPORT, w - 124 - if (fresh) 16 else 0, 0, 100, 76, muted, alignRight)
        if (fresh) box(w - 30, 33, 10, 10, who.tint, 5)
    }
}

private val filters = listOf("Todas", "Em andamento", "Prontas")
fun AgentScreen.tasksPage() {
    section("Tarefas")
    val jobs = Office.store.all()
    val page = root.box(SIDE, 0, WIDE, 480)
    if (jobs.isEmpty()) return root.nothing(R.drawable.ic_checklist, "Nenhuma tarefa ainda", "Peça algo no Início. Cada tarefa fica guardada aqui, com os passos, o resultado e o custo.", SIDE, WIDE)
    if (jobs.any { !it.state.open }) page.corner("Limpar", WIDE, Role.SECONDARY) {
        confirm("Limpar as tarefas?", "As que já terminaram saem desta lista. O que foi criado no Lume continua lá.", "Limpar") {
            jobs.filterNot { it.state.open }.forEach { Office.store.remove(it.id); Office.gone(it.id) }
            draw()
        }
    }
    val filter = scrolled["filter"] ?: 0
    page.tabs(filters, filter, 0, 84, WIDE) { scrolled.clear(); scrolled["filter"] = it; draw() }
    val shown = jobs.filter { when (filter) { 1 -> it.state.open; 2 -> it.state == State.DONE; else -> true } }
    if (shown.isEmpty()) return page.label(if (filter == 1) "Ninguém está trabalhando agora." else "Nada pronto ainda.", Type.BODY, 0, 220, WIDE, tint = muted, align = center).let {}
    val list = list(SIDE, 152, WIDE, 328, shown.size * 84 + 16)
    shown.forEachIndexed { i, job -> jobRow(list, job, i * 84, WIDE) }
}
