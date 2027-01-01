package br.com.lume

import android.graphics.Paint
import android.os.SystemClock
import android.widget.FrameLayout
import java.time.LocalTime
import java.time.ZoneId

fun Kind.icon() = when (this) {
    Kind.TASK -> R.drawable.ic_check_circle_outline
    Kind.SHOP -> R.drawable.ic_shopping_cart
    Kind.TIMER -> R.drawable.ic_hourglass
    Kind.REMINDER -> R.drawable.ic_notifications_none
    Kind.ALARM -> R.drawable.ic_alarm
}

/** Alarms and timers belong to Relógio; reminders, tasks and shopping to Agenda. */
private fun MainActivity.sections() = if (kind == Kind.ALARM || kind == Kind.TIMER) clockApp(kind.title) else agendaApp(kind.title)

private fun MainActivity.empty(title: String, hint: String) = with(root) {
    place(Aura(context, accent), 296, 0, 632, 480)
    nothing(kind.icon(), title, hint, SIDE, WIDE)
}

/** One item that can be ticked, edited and deleted, in Tarefas, Compras and Checklists. */
internal fun FrameLayout.checkRow(title: String, done: Boolean, y: Int, mark: () -> Unit, edit: (() -> Unit)?, remove: () -> Unit) {
    val row = box(0, y, WIDE, ROW, panel, 20)
    row.action(if (done) R.drawable.ic_check_circle_outline else R.drawable.ic_radio_button_unchecked,
        (if (done) "Reabrir " else "Marcar ") + title, 12, 10, role = Role.QUIET, tint = if (done) accent else muted, glyph = 32) { mark() }
    val name = row.label(title, Type.STRONG, 80, 0, 488, ROW, if (done) muted else white, lines = 2)
    if (done) name.paintFlags = name.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
    if (edit != null) name.tap { edit() }
    row.action(R.drawable.ic_delete_outline, "Excluir $title", 580, 10, role = Role.QUIET) { remove() }
}

fun MainActivity.lists() = with(root) {
    sections()
    val items = agenda.entries().filter { it.kind == kind }.sortedBy { it.done }
    fun add(old: Entry? = null) {
        input(if (old == null) (if (kind == Kind.TASK) "Nova tarefa" else "Novo item da compra") else "Editar " + kind.singular.lowercase(pt),
            if (kind == Kind.TASK) "O que precisa fazer?" else "O que precisa comprar?", old?.title ?: "", if (old == null) "Adicionar" else "Salvar") {
            agenda.put(old?.copy(title = it) ?: Entry(kind, it))
            show(Page.LISTS)
        }
    }
    corner("Adicionar") { add() }
    if (items.isEmpty()) {
        empty(if (kind == Kind.TASK) "Nenhuma tarefa" else "Lista de compras vazia", "Toque em Adicionar ou peça ao Lume.")
        return@with
    }
    label("${items.count { it.done }} de ${items.size} ${if (kind == Kind.TASK) "concluídas" else "concluídos"}", Type.SUPPORT, SIDE, 76, WIDE, tint = muted)
    val list = rows(SIDE, 108, WIDE, 372, items.size * 84 + 16)
    items.forEachIndexed { i, item ->
        list.checkRow(item.title, item.done, i * 84, { agenda.put(item.copy(done = !item.done)); show(Page.LISTS) }, { add(item) }) {
            agenda.remove(item)
            show(Page.LISTS)
        }
    }
}

fun MainActivity.timers() = with(root) {
    sections()
    corner("Adicionar") { edit = null; show(Page.EDIT) }
    val items = agenda.entries().filter { it.kind == kind }.sortedBy { if (it.paused > 0) Long.MAX_VALUE else it.due }
    if (items.isEmpty()) {
        if (kind == Kind.TIMER) {
            nothing(R.drawable.ic_hourglass, "Iniciar um timer", "Escolha um tempo ou diga quanto.", SIDE, WIDE, 108)
            listOf(1, 5, 10, 15, 30).forEachIndexed { i, min ->
                button("$min min", SIDE + i * 131, 324, 124, LARGE, Role.SECONDARY) {
                    agenda.put(Entry(kind, "Timer", now() + min * 60000))
                    show(Page.TIMERS)
                }
            }
        } else empty("Nenhum " + kind.singular.lowercase(pt), "Toque em Adicionar ou peça ao Lume.")
        return@with
    }
    label(if (kind == Kind.TIMER) "Em andamento" else "Próximos", Type.SUPPORT, SIDE, 76, WIDE, tint = muted)
    val list = rows(SIDE, 108, WIDE, 372, items.size * 84 + 16)
    items.forEachIndexed { i, item ->
        val timer = kind == Kind.TIMER
        val row = list.box(0, i * 84, WIDE, ROW)
        if (timer) row.background = tile(panel, 20) else row.press(panel, 20) { edit = item; show(Page.EDIT) }
        val time = row.label(if (timer) "" else item.due.fmt("HH:mm"), Type.TITLE, 24, 0, 168, ROW, accent).digits()
        if (timer) {
            live { time.text = span(item.left()) }
            row.label(item.title, Type.STRONG, 200, 0, 296, ROW, lines = 2)
            row.action(if (item.paused > 0) R.drawable.ic_play_arrow else R.drawable.ic_pause,
                if (item.paused > 0) "Continuar" else "Pausar", 512, 10, role = Role.RAISED) {
                agenda.put(if (item.paused > 0) item.copy(due = now() + item.paused, paused = 0)
                    else item.copy(due = 0, paused = item.left().coerceAtLeast(1)))
                show(page)
            }
        } else {
            row.label(item.title, Type.STRONG, 144, 12, 424)
            row.label(if (item.daily) "Todos os dias" else item.due.day(), Type.SUPPORT, 144, 40, 424, tint = muted)
        }
        row.action(R.drawable.ic_delete_outline, "Excluir ${item.title}", 580, 10, role = Role.QUIET) {
            agenda.remove(item)
            show(Page.TIMERS)
        }
    }
}

fun MainActivity.editor() = with(root) {
    val timer = kind == Kind.TIMER
    val existing = edit
    head((if (existing != null) "Editar " else "Novo ") + kind.singular.lowercase(pt)) { show(Page.TIMERS) }
    val initial = (existing?.due ?: (now() + 5 * 60000)).local()
    var day = initial.toLocalDate()
    var dayChosen = existing != null
    var daily = existing?.daily == true
    val columns = if (timer) 3 else 2
    val wheel = box(24, 84, columns * 152 + 32, 288, panel, 20)
    fun column(i: Int, name: String, start: Int, max: Int): (Int?) -> Int {
        wheel.label(name, Type.SUPPORT, 16 + i * 152, 244, 152, tint = muted, align = center)
        return wheel.stepper(16 + i * 152, 24, 152, name.lowercase(pt), start, max)
    }
    val hours = column(0, "Horas", if (timer) 0 else initial.hour, if (timer) 99 else 23)
    val minutes = column(1, "Minutos", if (timer) 5 else initial.minute, 59)
    val seconds = if (timer) column(2, "Segundos", 0, 59) else { _ -> 0 }
    val x = 24 + columns * 152 + 32 + 24
    val width = 936 - x
    val side = box(x, 84, width, 372)
    var title = existing?.title.orEmpty()
    val named = side.row("Nome", title.ifBlank { if (kind == Kind.REMINDER) "Do que lembrar?" else "Opcional" }, 0, width, taken = 24, click = null)
    named.press(panel, 20) {
        input(if (kind == Kind.REMINDER) "Do que lembrar?" else "Nome do " + kind.singular.lowercase(pt), "Nome", title) {
            title = it
            named.info(title)
        }
    }
    if (!timer) {
        val date = side.row("Data", " ", 84, width, taken = 24, click = null)
        fun updateDate() {
            date.info(if (daily) "Todos os dias" else if (dayChosen) day.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", pt)).replaceFirstChar { it.uppercase() }
                else "No próximo horário")
        }
        if (kind == Kind.ALARM) {
            lateinit var draw: () -> Unit
            draw = {
                side.findViewWithTag<android.view.View>("repeat")?.let { side.removeView(it) }
                side.toggle("Repetir todos os dias", if (daily) "Toca sempre neste horário." else "Toca uma vez.", daily, 168, width) {
                    daily = !daily
                    updateDate()
                    draw()
                }.tag = "repeat"
                date.usable(!daily)
            }
            draw()
        }
        updateDate()
        date.press(panel, 20) {
            pickDate("Quando deve tocar?", day) {
                day = it
                dayChosen = true
                updateDate()
            }
        }
    } else side.label("Segure uma seta para mudar de 5 em 5.", Type.SUPPORT, 24, 100, width - 48, 56, muted, lines = 2)
    button(if (timer) "Iniciar timer" else "Salvar", x, 384, width, LARGE) {
        val delay = (hours(null) * 3600 + minutes(null) * 60 + seconds(null)) * 1000L
        val due = when {
            timer -> now() + delay
            dayChosen && !daily -> day.atTime(LocalTime.of(hours(null), minutes(null))).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            else -> nextTime(hours(null), minutes(null), false)
        }
        when {
            kind == Kind.REMINDER && title.isBlank() -> named.performClick()
            due <= now() -> toast(if (timer) "Escolha uma duração." else "Escolha uma data e hora futuras.")
            else -> {
                val name = title.ifBlank { kind.singular }
                agenda.put(existing?.copy(title = name, due = due, daily = daily) ?: Entry(kind, name, due, daily = daily))
                show(Page.TIMERS)
            }
        }
    }
}

fun MainActivity.watch() = with(root) {
    place(Aura(context, accent), 296, -40, 632, 515)
    clockApp("Cronômetro")
    val started = prefs.getLong("started", 0)
    val accumulated = prefs.getLong("elapsed", 0)
    fun elapsed() = accumulated + if (started > 0) (SystemClock.elapsedRealtime() - started).coerceAtLeast(0) else 0
    val digits = label("", Type.NUMBER, SIDE, 144, WIDE, align = center)
    live {
        val ms = elapsed()
        digits.text = duration(ms / 1000 * 1000) + "," + (ms / 100 % 10)
    }
    val go = if (started > 0) "Pausar" else if (accumulated > 0) "Continuar" else "Iniciar"
    val main = maxOf(fit(go, LARGE), 184)
    val zero = maxOf(fit("Zerar", LARGE), 152)
    val x = SIDE + (WIDE - main - zero - 12) / 2
    button("Zerar", x, 296, zero, LARGE, Role.SECONDARY) {
        prefs.edit().remove("started").remove("elapsed").apply()
        show(Page.WATCH)
    }.usable(elapsed() > 0)
    button(go, x + zero + 12, 296, main, LARGE) {
        prefs.edit().putLong("elapsed", elapsed()).putLong("started", if (started > 0) 0 else SystemClock.elapsedRealtime()).apply()
        show(Page.WATCH)
    }
}
