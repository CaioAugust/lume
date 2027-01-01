package br.com.lume.agent

import android.view.Gravity
import br.com.lume.*
import java.time.DayOfWeek
import java.time.ZonedDateTime

// Rotinas and Memória.

private val everyDay = DayOfWeek.entries.toSet()

/** The next time it runs, as in "Próxima: amanhã às 07:00". */
private fun Habit.coming() = next(ZonedDateTime.now())?.let { "Próxima: " + moment(it.toInstant().toEpochMilli()).let { text -> if (days.size == 1 || date != null || it.toLocalDate() <= java.time.LocalDate.now().plusDays(1)) text else it.dayOfWeek.short + " às " + time } }
    ?: if (on) "Já passou" else "Desligada"

fun AgentScreen.routinesPage() {
    section("Rotinas")
    val all = Office.habits.all()
    if (all.size < Habits.MOST) root.corner("Nova rotina") { go(Place.Routine(Habit("resumo", "Como vai ser o meu dia?", 7 * 60, everyDay, aloud = true), true)) }
    val page = root.box(SIDE, 0, WIDE, 480)
    if (all.isEmpty()) {
        page.label("Um agente faz o pedido sozinho, na hora que você escolher.", Type.BODY, 0, 80, WIDE, tint = muted)
        page.label("Para começar", Type.SUPPORT, 4, 124, 400, tint = muted)
        listOf(
            Habit("resumo", "Como vai ser o meu dia?", 7 * 60, everyDay, aloud = true),
            Habit("casa", "Monte a lista de compras da semana", 18 * 60, setOf(DayOfWeek.FRIDAY), act = true),
            Habit("bemestar", "Alongamento de 5 minutos para fazer agora", 15 * 60, DayOfWeek.entries.take(5).toSet()),
        ).forEachIndexed { i, habit ->
            page.row(habit.request, "${habit.rhythm()} às ${habit.time}, com ${agent(habit.agent).name}", 156 + i * 92, WIDE, 84) { go(Place.Routine(habit, true)) }.apply {
                (getChildAt(0).layoutParams as android.widget.FrameLayout.LayoutParams).leftMargin = 88
                (getChildAt(1).layoutParams as android.widget.FrameLayout.LayoutParams).leftMargin = 88
                face(agent(habit.agent), 20, 16, 52)
                icon(R.drawable.ic_add, WIDE - 48, 30, 24, accent)
            }
        }
        return
    }
    val list = list(SIDE, 84, WIDE, 396, all.size * 100 + 16)
    all.forEachIndexed { i, habit ->
        val who = agent(habit.agent)
        list.box(0, i * 100, WIDE, 92).apply {
            contentDescription = "${habit.request}, ${habit.rhythm()} às ${habit.time}, ${who.name}, " + if (habit.on) "ligada" else "desligada"
            press(panel, 24) { go(Place.Routine(habit, false)) }
            label(habit.time, Type.HEADLINE, 20, 0, 84, 92, if (habit.on) who.tint else muted).digits()
            face(who, 112, 20, 52)
            label(habit.request, Type.STRONG, 184, 18, WIDE - 300, tint = if (habit.on) white else muted)
            label(habit.rhythm() + " · " + habit.coming(), Type.SUPPORT, 184, 48, WIDE - 300, tint = muted)
            box(WIDE - 112, 0, 112, 92).apply {
                contentDescription = if (habit.on) "Desligar" else "Ligar"
                press(0, 24) {
                    val on = !habit.on
                    // Once more is the next time that hour comes.
                    Office.habits.put(habit.copy(on = on, date = if (on && habit.days.isEmpty()) comingDay(habit.minute) else habit.date))
                    draw()
                }
                switch(24, 28, habit.on, habit.id)
            }
        }
    }
}

fun AgentScreen.routinePage(habit: Habit, fresh: Boolean) {
    /** The habit as it is now: the time is held without drawing the page again. */
    fun now() = (place as? Place.Routine)?.habit ?: habit
    fun change(next: Habit) = swap(Place.Routine(next, fresh))
    val who = agent(habit.agent)
    head(if (fresh) "Nova rotina" else "Rotina")
    root.corner("Salvar") {
        val it = now()
        Office.habits.put(it.copy(on = true, date = if (it.days.isEmpty()) comingDay(it.minute) else null))
        go(Place.Routines)
        note("Combinado. ${it.rhythm()} às ${it.time}.")
    }
    if (!fresh) {
        val w = root.fit("Salvar")
        root.corner("Excluir", 924 - w, Role.DANGER) { confirm("Excluir esta rotina?", "“${habit.request}” não vai mais rodar sozinha.", "Excluir") { Office.habits.remove(habit.id); go(Place.Routines) } }
    }
    root.box(24, 84, 296, 372).apply {
        background = glow(who.tint, 20, 260f, y = .4f)
        val next = label("", Type.SUPPORT, 16, 316, 264, tint = muted, align = center)
        fun tell() { next.text = now().let { it.copy(on = true, date = if (it.days.isEmpty()) comingDay(it.minute) else null).coming() } }
        var minute: ((Int?) -> Int)? = null
        val hour = stepper(8, 48, 132, "horas", habit.minute / 60, 23) { h -> hold(Place.Routine(now().copy(minute = h * 60 + now().minute % 60), fresh)); tell() }
        minute = stepper(156, 48, 132, "minutos", habit.minute % 60, 59) { m -> hold(Place.Routine(now().copy(minute = now().minute / 60 * 60 + m), fresh)); tell() }
        label(":", Type.CLOCK, 136, 100, 24, 96, align = center)
        tell()
    }
    val list = list(344, 84, 592, 396, 612)
    list.box(0, 0, 592, 92).apply {
        contentDescription = "Pedido: ${habit.request}"
        press(panel, 24) { input("O que ele deve fazer?", "Ex.: Como vai ser o meu dia?", "Salvar", limit = 400, value = habit.request) { change(now().copy(request = it)) } }
        label("Pedido", Type.SUPPORT, 24, 10, 480, tint = muted)
        label(habit.request, Type.STRONG, 24, 34, 496, 50, align = alignLeft, lines = 2).lineHeight = 24
        icon(R.drawable.ic_edit, 544, 34, 24, accent)
    }
    list.label("Quem faz", Type.SUPPORT, 4, 104, 500, tint = muted)
    val widths = agents.map { maxOf(84, textWidth(this, it.name, Type.SUPPORT) + 24) }
    val line = strip(0, 132, 592, 84, widths.sum() + 8 * agents.size, "who", list)
    agents.forEachIndexed { i, one ->
        val w = widths[i]
        val on = one.id == who.id
        line.box(widths.take(i).sum() + 8 * i, 0, w, 84).apply {
            contentDescription = one.name
            isSelected = on
            press(if (on) raised else panel, 24) { if (!on) change(now().copy(agent = one.id)) }
            face(one, (w - 44) / 2, 8, 44)
            label(one.name, Type.SUPPORT, 4, 56, w - 8, 24, if (on) white else muted, center)
        }
    }
    list.label("Quando", Type.SUPPORT, 4, 228, 500, tint = muted)
    DayOfWeek.entries.forEachIndexed { i, day ->
        val on = day in habit.days
        list.box(i * 85, 256, 77, 56).apply {
            contentDescription = day.short
            isSelected = on
            press(if (on) accent else panel, 28) { change(now().let { it.copy(days = if (on) it.days - day else it.days + day) }) }
            label(day.short.replaceFirstChar { it.uppercase() }, Type.STRONG, 0, 0, 77, 56, if (on) ink else white, center)
        }
    }
    list.label(if (habit.days.isEmpty()) "Sem dias marcados, roda uma vez só." else habit.rhythm() + ".", Type.SUPPORT, 4, 316, 580, tint = muted)
    list.toggle("Pode criar e mudar coisas", "Desligado, ele só conta o resultado", habit.act, 352, 592) { change(now().copy(act = !now().act)) }
    list.toggle("Ler em voz alta", "O Lume fala quando ficar pronto", habit.aloud, 436, 592) { change(now().copy(aloud = !now().aloud)) }
    if (!fresh) list.row("Fazer agora", if (habit.last > 0) "Última vez: " + moment(habit.last) else "Para ver como fica", 520, 592, icon = R.drawable.ic_play_arrow) {
        if (!Office.has(Office.provider(who))) note("Falta a chave do ${Office.provider(who).title}. Cadastre em Ajustes, Inteligência.")
        else go(Place.Task(Office.run(now().copy(aloud = false).also { Office.habits.put(now()) }).id))
    }
}

// ---------- Memória ----------

fun AgentScreen.memoryPage() {
    section("Memória")
    val facts = Office.memory.all().asReversed()
    if (facts.size < Memory.MOST) root.corner("Adicionar") { newFact() }
    val list = list(SIDE, 84, WIDE, 396, 84 + maxOf(1, facts.size) * 80 + if (facts.isEmpty()) 220 else 24)
    list.toggle("Aprender com os pedidos", "Os agentes guardam o que você contar e puder ajudar depois", Office.learns, 0, WIDE) { Office.learns = !Office.learns; draw() }
    if (facts.isEmpty()) return list.nothing(R.drawable.ic_bookmark, "Nada guardado ainda", "Conte algo que ajude: gostos, alergias, horários.", 0, WIDE, 112)
    facts.forEachIndexed { i, fact ->
        list.box(0, 88 + i * 80, WIDE, 72).apply {
            contentDescription = fact.text
            press(panel, 20) { input("O que os agentes devem saber?", "Ex.: não comemos carne às segundas", "Salvar", limit = 180, value = fact.text) { Office.memory.put(fact.copy(text = it)); draw() } }
            label(fact.text, Type.BODY, 24, 0, WIDE - 120, 72, lines = 2).lineHeight = 24
            action(R.drawable.ic_delete_outline, "Esquecer", WIDE - 68, 8, role = Role.QUIET) { Office.memory.remove(fact.id); draw(); note("Esqueci.") }
        }
    }
}
private fun AgentScreen.newFact() = input("O que os agentes devem saber?", "Ex.: não comemos carne às segundas", "Guardar", limit = 180) {
    Office.memory.add(it.replaceFirstChar { c -> c.uppercase() })
    draw()
}
