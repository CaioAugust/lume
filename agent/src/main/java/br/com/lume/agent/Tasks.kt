package br.com.lume.agent

import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import br.com.lume.*

// One task: who is on it, what is being done, what it needs and what came out.

private fun Did.icon() = when (this) {
    Did.THINK -> R.drawable.ic_agent
    Did.SEARCH -> R.drawable.ic_search
    Did.READ -> R.drawable.ic_newspaper
    Did.LUME -> R.drawable.ic_checklist
    Did.MAKE -> R.drawable.ic_done
    Did.MUSIC -> R.drawable.ic_music
    Did.SUM -> R.drawable.ic_calculate
    Did.MEMORY -> R.drawable.ic_bookmark
    Did.ROUTINE -> R.drawable.ic_schedule
    Did.ASK, Did.NOTE -> R.drawable.ic_chat_bubble_outline
}
fun span(ms: Long) = (ms / 1000).coerceAtLeast(0).let { if (it < 60) "$it s" else "${it / 60} min" + if (it % 60 > 0 && it < 600) " ${it % 60} s" else "" }

fun AgentScreen.taskPage(job: Job) {
    val who = agent(job.agent)
    head(who.name)
    if (!job.state.open) Office.seen(job.id)
    if (job.state == State.DONE) done(job, who) else working(job, who)
}

// ---------- While it works ----------

private fun AgentScreen.working(job: Job, who: Agent) = with(root) {
    if (job.state.open) corner("Parar", role = Role.DANGER) { Office.stop(job.id) } else corner("Continuar") { Office.resume(job.id) }
    box(24, 84, 296, 372).apply {
        background = glow(who.tint, 20, 240f, y = .34f)
        if (job.state == State.RUNNING) place(Busy(context, who), 48, 20, 200, 200) else face(who, 80, 48, 136)
        label(job.state.title, Type.HEADLINE, 16, 232, 264, align = center)
        val hint = when (job.state) {
            State.RUNNING -> "Pode voltar ao Lume. Eu aviso quando terminar."
            State.ASKING -> "Sua resposta destrava a tarefa."
            State.WAITING -> "Começo quando a tarefa atual terminar."
            else -> job.problem
        }
        label(hint, Type.SUPPORT, 24, 268, 248, 72, muted, Gravity.CENTER_HORIZONTAL, 3)
    }
    if (job.state == State.ASKING) return@with question(job)
    label(job.request, Type.HEADLINE, 352, 84, 584, 64, align = Gravity.TOP, lines = 2)
    val shown = job.steps + if (job.state == State.RUNNING) listOf(Step(Did.THINK, if (job.steps.isEmpty()) "Pensando no primeiro passo…" else "Pensando no próximo passo…")) else emptyList()
    val list = list(344, 160, 592, 260, maxOf(1, shown.size * 60))
    timeline(list, shown, 592, job.state == State.RUNNING)
    val scroll = list.parent as ScrollView
    scroll.post { scroll.scrollTo(0, list.height) }
    if (shown.isEmpty()) list.label("Os passos aparecem aqui.", Type.BODY, 8, 0, 560, 56, muted)
    val spent = System.currentTimeMillis().let { now -> (if (job.ended > 0) job.ended else now) - job.began }
    label(listOfNotNull(job.provider.title + " " + job.model.title.removePrefix("GPT-"), money(job.cost), span(spent).takeIf { !job.state.open }).joinToString(" · "), Type.SUPPORT, 352, 432, 584, tint = muted)
}

/** What was done, in order, joined by a line. The last one is lit while the work goes on. */
private fun timeline(on: FrameLayout, steps: List<Step>, w: Int, live: Boolean) {
    if (steps.size > 1) on.box(27, 20, 2, (steps.size - 1) * 60, raised, 0)
    steps.forEachIndexed { i, step ->
        val now = live && i == steps.lastIndex
        on.bead(step.kind.icon(), 8, i * 60 + 8, fill = if (now) accent else raised, tint = if (now) ink else accent)
        on.label(step.text, Type.BODY, 64, i * 60, w - 72, 56, if (now) accent else white, lines = 2).lineHeight = 24
    }
}

private fun AgentScreen.question(job: Job) {
    val asked = job.question ?: return
    val card = root.box(344, 84, 592, 372, panel, 20)
    card.bead(R.drawable.ic_notifications_none, 24, 20)
    card.label(when (asked.kind) { Wait.PERMISSION -> "Posso fazer isto?"; Wait.SWITCH -> "Trocar de IA?"; Wait.SEARCH -> "Seguir sem pesquisar?"; Wait.QUESTION -> "Uma pergunta" }, Type.STRONG, 80, 20, 480, 40, accent)
    val free = asked.kind == Wait.QUESTION
    val tall = if (free) asked.options.size * 64 + 64 else 64
    card.label(asked.text, if (asked.text.length > 90) Type.STRONG else Type.HEADLINE, 24, 76, 544, 372 - 76 - tall - 24, align = alignLeft, lines = 5)
    var y = 372 - tall - 16
    if (free) {
        asked.options.forEach { option -> card.button(option, 24, y, 544, role = Role.RAISED) { Office.answer(job.id, option) }; y += 64 }
        val write = card.fit("Digitar a resposta")
        card.button("Digitar a resposta", 24, y, write, role = Role.RAISED) { input(asked.text, "Sua resposta", "Enviar") { Office.answer(job.id, it) } }
        card.button("Falar", 32 + write, y, card.fit("Falar"), role = Role.PRIMARY) { listen(agent(job.agent), job.id) }
    } else {
        var x = 568
        asked.options.asReversed().forEachIndexed { i, option ->
            val w = card.fit(option)
            x -= w
            card.button(option, x, y, w, role = if (i == asked.options.lastIndex) Role.PRIMARY else Role.RAISED) { Office.answer(job.id, option) }
            x -= 12
        }
    }
}

// ---------- The result ----------

private fun AgentScreen.done(job: Job, who: Agent) = with(root) {
    if (job.made.isNotEmpty()) corner("Desfazer", role = Role.SECONDARY) {
        confirm("Desfazer o que foi criado?", "O que este agente criou nesta conversa vai ser apagado.", "Desfazer") { tell({ Office.undo(job.id) }, "Pronto, desfiz.") }
    }
    box(24, 84, 264, 372).apply {
        background = glow(who.tint, 20, 170f, x = .22f, y = .14f)
        face(who, 16, 16, 64)
        run {
            // Two lines of the bigger letter or three of the smaller, whichever holds the whole request.
            val big = textWidth(context, job.request, Type.STRONG) < 280
            label(job.request, if (big) Type.STRONG else Type.SUPPORT, 92, 12, 160, 76, lines = if (big) 2 else 3).lineHeight = if (big) 28 else 22
        }
        label(listOf(span(job.ended - job.began), money(job.cost)).joinToString(" · "), Type.SUPPORT, 20, 92, 232, tint = muted)
        fun act(i: Int, icon: Int, name: String, click: () -> Unit) = box(8, 124 + i * 60, 248, 56).apply {
            contentDescription = name
            press(0, 20) { click() }
            icon(icon, 16, 16, 24, accent)
            label(name, Type.STRONG, 56, 0, 188, 56)
        }
        val aloud = reading == job.id
        act(0, if (aloud) R.drawable.ic_stop else R.drawable.ic_volume_up, if (aloud) "Parar de ler" else "Ouvir") { readAloud(job) }
        act(1, R.drawable.ic_checklist, "Passos") {
            dialog(640, 408) {
                label("O que ${who.name} fez", Type.HEADLINE, 24, 20, 520)
                action(R.drawable.ic_close, "Fechar", 568, 12, role = Role.QUIET) { closeForm() }
                timeline(rows(16, 72, 608, 324, job.steps.size * 60 + 16), job.steps, 608, false)
            }
        }
        val items = checkable(job.result)
        if (items.size > 1 && Skill.MAKE in who.skills && job.made.none { it.has("list") }) act(2, R.drawable.ic_done, "Virar checklist") { tell({ Office.checklist(job.id) }, "Checklist guardado no Lume.") }
        else act(2, R.drawable.ic_refresh, "Refazer") { go(Place.Task(Office.ask(who, job.request, spoken = false).id)) }
        act(3, R.drawable.ic_schedule, "Virar rotina") {
            val minute = java.time.LocalTime.now().let { it.hour * 60 }
            go(Place.Routine(Habit(who.id, job.request, minute, java.time.DayOfWeek.entries.toSet(), act = job.made.isNotEmpty()), true))
        }
    }
    val card = box(304, 84, 632, 292, panel, 20)
    result(card, job)
    composer(this, "Continuar com ${who.name}", 304, 388, 632, 68, who,
        { input("Continuar com ${who.name}", "Ex.: troque o segundo item", "Enviar") { Office.follow(job.id, it, spoken = false) } }, { listen(who, job.id) })
}

/** Reads the whole result, or stops. Given [short], says only that, for a request made by voice that ended with this screen open. */
fun AgentScreen.readAloud(job: Job, short: String? = null) {
    val stop = reading == job.id
    reading = if (stop) null else job.id
    draw()
    Thread {
        val answer = Office.lume("speak", org.json.JSONObject().put("text", if (stop) "" else short ?: spoken(job.result)).put("auto", short != null))
        if (answer.has("error") && short == null) return@Thread runOnUiThread { reading = null; if (!isDestroyed) { draw(); note(answer.getString("error")) } }
        // The voice belongs to Lume; the button follows it.
        while (reading == job.id && !isDestroyed) { Thread.sleep(1200); if (!Office.lume("speaking").optBoolean("active")) break }
        runOnUiThread { if (reading == job.id) { reading = null; if (!isDestroyed && place is Place.Task) draw() } }
    }.start()
}

/** The result as it is said: without marks, one sentence for each line. */
fun spoken(result: String) = blocks(result).joinToString(" ") { block ->
    val line = when (block) {
        is Block.Heading -> block.text
        is Block.Text -> block.text
        is Block.Item -> block.text
        is Block.Tip -> block.text
        is Block.Step -> "${block.number}: ${block.text}"
        is Block.Hour -> "${block.time}, ${block.text}"
        is Block.Option -> listOf(block.name, block.value, block.why).filter { it.isNotBlank() }.joinToString(", ") + if (block.best) ". É a melhor escolha" else ""
    }
    if (line.last() in ".!?:") line else "$line."
}.take(3000)

private fun AgentScreen.result(card: FrameLayout, job: Job) {
    val context = this
    val scroll = card.place(ScrollView(context).apply { isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(28) }, 0, 8, 632, 276)
    val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 14, 28, 18) }
    scroll.addView(column, -1, -2)
    fun words(value: String, style: Type, tint: Int = white) = TextView(context).apply { type(style); lineHeight = style.line; text = value; setTextColor(tint) }
    fun add(view: View, top: Int, w: Int = -1) = view.also { column.addView(it, LinearLayout.LayoutParams(w, -2).apply { topMargin = top }) }
    /** Something short on the left and the text beside it. */
    fun beside(mark: View, w: Int, h: Int, text: View, top: Int, pad: Int = 0) = add(LinearLayout(context).apply {
        addView(mark, LinearLayout.LayoutParams(w, h).apply { topMargin = pad })
        addView(text, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 14 })
    }, top)

    // What came before in this conversation, small and dim.
    var first: View? = null
    job.past.forEach { old ->
        add(words(old.request, Type.SUPPORT, accent), if (column.childCount == 0) 0 else 14)
        add(words(old.result.lineSequence().first { it.isNotBlank() || old.result.isBlank() }, Type.SUPPORT, muted), 2)
    }
    if (job.past.isNotEmpty()) first = add(View(context).apply { setBackgroundColor(raised); minimumHeight = 2 }, 14).also { it.layoutParams.height = 2 }

    val all = blocks(job.result.trim())
    all.forEachIndexed { i, block ->
        if (i == 0) { add(words(job.headline, if (job.headline.length > 110) Type.STRONG else Type.HEADLINE), if (first == null) 0 else 14); return@forEachIndexed }
        val before = all[i - 1]
        val near = before::class == block::class
        when (block) {
            is Block.Heading -> add(words(block.text, Type.STRONG, accent), 20)
            is Block.Text -> add(words(block.text, Type.BODY), 10)
            is Block.Item -> beside(View(context).apply { background = tile(accent, 4) }, 8, 8, words(block.text, Type.BODY), if (near) 8 else 12, 10)
            is Block.Step -> beside(words(block.number.toString(), Type.SUPPORT, accent).apply { gravity = Gravity.CENTER; background = tile(raised, 16) }, 32, 32, words(block.text, Type.BODY).apply { setPadding(0, 2, 0, 0) }, if (near) 10 else 14)
            is Block.Hour -> beside(words(block.time, Type.STRONG, accent).digits(), 64, -2, words(block.text, Type.BODY), if (near) 10 else 14)
            is Block.Tip -> add(LinearLayout(context).apply {
                background = tile(raised, 20)
                setPadding(16, 14, 18, 14)
                addView(android.widget.ImageView(context).apply { setImageResource(R.drawable.ic_star); setColorFilter(accent) }, LinearLayout.LayoutParams(24, 24).apply { topMargin = 2 })
                addView(words(block.text, Type.BODY), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 14 })
            }, 16)
            is Block.Option -> add(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = if (block.best) GradientDrawable().apply { setColor(raised); setStroke(3, accent); cornerRadius = 20f } else tile(raised, 20)
                setPadding(18, 14, 18, 14)
                if (block.best) addView(words("Melhor escolha", Type.SUPPORT, accent))
                addView(LinearLayout(context).apply {
                    addView(words(block.name, Type.STRONG).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(words(block.value, Type.STRONG, accent).apply { gravity = Gravity.END; maxWidth = 260 }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = 14 })
                })
                if (block.why.isNotEmpty()) addView(words(block.why, Type.SUPPORT, muted), LinearLayout.LayoutParams(-1, -2).apply { topMargin = 2 })
            }, if (near) 8 else 14)
        }
    }
    if (job.sources.isNotEmpty()) {
        add(words("Fontes", Type.SUPPORT, muted), 20)
        val line = LinearLayout(context)
        job.sources.forEach { source ->
            val name = source.title.ifBlank { host(source.url) }
            line.addView(words(if (name.length > 34) host(source.url) else name, Type.SUPPORT).apply {
                gravity = Gravity.CENTER
                setPadding(22, 0, 22, 0)
                press(raised, 28) { browse(source.url) }
                setPadding(22, 0, 22, 0)
                contentDescription = "$name, ${host(source.url)}"
            }, LinearLayout.LayoutParams(-2, 56).apply { marginEnd = 8 })
        }
        add(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = true; setFadingEdgeLength(24); addView(line) }, 8)
    }
    if (!job.web && agent(job.agent).web != Web.NONE) add(words("Feito sem busca na web.", Type.SUPPORT, muted), 20)
    val from = first
    scroll.post { scroll.scrollTo(0, scrolled["result"] ?: from?.top ?: 0) }
    scroll.setOnScrollChangeListener { _, _, y, _, _ -> scrolled["result"] = y }
}
