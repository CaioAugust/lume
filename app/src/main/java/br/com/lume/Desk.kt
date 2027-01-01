package br.com.lume

import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** Last time music was heard playing: a paused song stays in the pill for a while, one left from days ago does not. */
private var musicHeard = 0L
private const val MUSIC_STAYS = 10 * 60_000L

/**
 * The home screen: the clock on top, the face in the middle and the pill below. Listening ([Page.LISTEN]) and
 * a ringing alarm ([Page.RING]) are states of this same screen, so going from one to the other only calls
 * [sync], and the pill grows from what it was.
 */
class Desk(private val app: MainActivity) {
    companion object { val pages = setOf(Page.HOME, Page.LISTEN, Page.RING) }
    private enum class Mode { IDLE, SPEECH, WINDOW, RING }

    private val root = app.root
    private val look = app.look()
    private val shade = accent
    val face: Eyes
    private val visual: Visualizer
    private val festive: Festive
    private val greeting: android.widget.TextView
    private val glow: ListeningGlow
    private val soft: List<View>
    private val strip: FrameLayout
    private val grip: View
    private val mic: FrameLayout
    private val deck: FrameLayout
    private val halo: Halo
    private var main: PillShape
    private val bubbles: MutableList<PillShape>

    private var mode = Mode.IDLE
    private var live = emptyList<Live>()
    /** What the person last created or brought to the pill. */
    private var picked: String? = null
    private var hearing: Hearing? = null
    private var thinking = false
    private var level = 0f
    private var shownLevel = 0f
    private var volume: VolumeSteps? = null
    private var showing: Notice? = null
    private var turn = 0
    private var stripShown = true
    private val faceY = Spring(0f)
    private val faceSize = Spring(1f, .002f)
    private val light = Spring(0f, .01f)

    private val accessible = app.getSystemService(android.view.accessibility.AccessibilityManager::class.java).isTouchExplorationEnabled
    private val hide = Runnable { if (!app.formOpen && mode == Mode.IDLE) shortcuts(false) }
    private var stripOrder = ""

    /** Whether the same screen serves [next], or it has to be drawn again. */
    fun serves(next: Page) = next in pages && look == app.look() && shade == accent && deck.parent === root

    init {
        with(root) {
            festive = Festive(app, this)
            val aura = place(Aura(context, look.color), -49, -150, 1058, 737)
            visual = place(Visualizer(context, app.player::levels), 0, 0, 960, 480)
            visual.covers = { aura.visibility = if (it) View.INVISIBLE else View.VISIBLE; festive.plain = it }
            festive.stand(this)
            val surface = box(0, 0, 960, 480)
            surface.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            surface.setOnClickListener { outside() }
            glow = place(ListeningGlow(context, look.color, line = false), 0, 280, 960, 200).apply { tag = "glow"; visibility = View.INVISIBLE }
            face = place(Eyes(context, look, app.mood), 222, 71, 516, 303)
            val letters = place(SleepLetters(context), 620, 91, 116, 114).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            app.bindMascotSleep(face, letters)
            face.contentDescription = "Falar com o Lume. Segure para personalizar."
            face.setOnClickListener { when (mode) { Mode.RING -> Unit; Mode.SPEECH -> outside(); else -> app.listen() } }
            face.setOnLongClickListener { if (mode == Mode.IDLE) app.show(Page.STYLE); true }

            val clock = box(12, 12, 420, 56)
            clock.contentDescription = "Ampliar relógio"
            clock.press(0, 20) { app.show(Page.CLOCK) }
            val time = clock.label("", Type.CLOCK, 12, 0, 128, 56)
            clock.box(144, 14, 2, 28, raised, 1)
            val date = clock.label("", Type.SUPPORT, 162, 0, 258, 56, muted)
            app.live {
                time.text = now().fmt("HH:mm")
                date.text = today()
            }
            greeting = label("", Type.SUPPORT, 24, 66, 400)
            greeting.tag = "greeting"
            greet()
            val right = mutableListOf<View>()
            right += action(R.drawable.ic_dashboard, "Aplicativos", 880, 12) { app.show(Page.MENU) }
            right += action(R.drawable.ic_palette, "Aparência", 812, 12, role = Role.QUIET) { app.show(Page.STYLE) }
            var x = 804
            if (wakeEnabled(app)) {
                val w = maxOf(textWidth(context, "Diga “${app.wakePhrase().title}”", Type.STRONG), textWidth(context, "Preparando…", Type.STRONG)) + 56
                x -= w
                val chip = box(x, 12, w, 56)
                chip.press(panel, 28) { app.openSettings(Topic.CALL) }
                chip.box(20, 23, 10, 10, accent, 5)
                chip.label(app.wakeLabel(), Type.STRONG, 38, 0, w - 50, 56, accent).tag = "wake"
                right += chip
                x -= 12
            }
            right += box(x - 104, 12, 104, 56).apply {
                tag = "temperature"
                press(panel, 28) { app.askWeather(spoken = false) }
            }
            soft = right
            app.loadWeather()

            strip = box(16, 384, 832, 72)
            strip.tag = "shortcuts"
            drawStrip()
            grip = box(370, 420, 220, 60)
            grip.box(80, 46, 60, 5, raised, 3)
            grip.contentDescription = "Mostrar atalhos"
            grip.setOnClickListener { shortcuts(true) }

            deck = object : FrameLayout(context) {
                // A layout pass puts the shapes back where their springs are.
                override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                    super.onLayout(changed, l, t, r, b)
                    shapes().forEach { it.place(SystemClock.uptimeMillis()) }
                }
            }
            place(deck, 0, 0, 960, 480)
            deck.tag = "pill"
            halo = deck.place(Halo(context), 80, 176, 800, 304).apply { visibility = View.INVISIBLE }
            fun shape() = deck.place(PillShape(context), 0, 0, WINDOW_W, WINDOW_H)
            bubbles = mutableListOf(shape(), shape())
            main = shape()
            mic = action(R.drawable.ic_mic, TALK, 864, 384, LARGE, Role.PRIMARY) { if (mode == Mode.SPEECH) stopCapture() else app.listen() }
        }
        badge()
    }
    private fun shapes() = bubbles + main

    private fun greet() {
        val day = festive.day
        greeting.text = day?.greeting.orEmpty()
        if (day != null) greeting.setTextColor(day.theme.tint or (0xff shl 24))
    }

    /** Starts what only runs once the desk is on screen. */
    fun begin() {
        visual.follow(app.player.artwork)
        sync(jump = true)
        visual.jump()
        shortcuts(true)
        root.post(ticker)
    }

    private fun stopCapture() { app.voice?.end() ?: WakeService.instance?.end() }

    /** A tap away from the pill: closes the window, cancels the capture, or brings the shortcuts back. */
    private fun outside() = when (mode) {
        Mode.WINDOW -> app.dismissNotice()
        Mode.SPEECH -> app.stopHearing()
        Mode.IDLE -> shortcuts(true)
        Mode.RING -> Unit
    }

    // ---------- Shortcuts ----------

    private fun drawStrip() {
        val items = app.agenda.entries()
        data class Shortcut(val name: String, val icon: Int, val priority: Int, val open: () -> Unit)
        val all = listOf(
            Shortcut("Clima", R.drawable.ic_wb_sunny, 0) { app.askWeather(spoken = false) },
            Shortcut("Tarefas", R.drawable.ic_check_circle_outline, if (items.any { it.kind == Kind.TASK && !it.done }) 1 else 0) { peek(Notice.Listing(Kind.TASK)) },
            Shortcut("Timers", R.drawable.ic_hourglass, if (items.any { it.kind == Kind.TIMER }) 3 else 0) { app.kind = Kind.TIMER; app.show(Page.TIMERS) },
            Shortcut("Lembretes", R.drawable.ic_notifications_none,
                if (items.any { it.kind == Kind.REMINDER && it.due in now()..now() + 86400000L }) 2 else 0) { app.kind = Kind.REMINDER; app.show(Page.TIMERS) }
        ).sortedByDescending { it.priority }
        val order = all.joinToString { it.name }
        if (order == stripOrder) return
        stripOrder = order
        strip.removeAllViews()
        var x = 8
        for (item in all) {
            val w = 48 + textWidth(app, item.name, Type.STRONG) + 20
            val chip = strip.box(x, 8, w, 56)
            chip.press(panel, 28, click = item.open)
            chip.icon(item.icon, 16, 16, 24, accent)
            chip.label(item.name, Type.STRONG, 48, 0, w - 56, 56)
            x += w + 8
        }
        strip.action(R.drawable.ic_music, "Música", x, 8, tint = accent) { app.openPlayer() }
        strip.action(R.drawable.ic_keyboard, "Digitar", x + 64, 8, tint = accent) { app.typeMessage() }
    }

    fun shortcuts(on: Boolean) {
        stripShown = on
        strip.removeCallbacks(hide)
        if (on) {
            drawStrip()
            if (!accessible) strip.postDelayed(hide, 6000)
        }
        sync()
    }

    // ---------- What is going on ----------

    private fun playback(): Playback? {
        val state = app.player.playback ?: return null
        val clock = SystemClock.elapsedRealtime()
        if (state.playing) musicHeard = clock
        return state.takeIf { it.playing || musicHeard > 0 && clock - musicHeard < MUSIC_STAYS }
    }
    private fun entry(id: String) = id.substringAfter(':').let { key -> app.agenda.entries().firstOrNull { it.id == key } }
    private fun Entry.liveId() = kind.name.lowercase() + ":" + id
    private val started get() = app.prefs.getLong("started", 0L)
    private fun agent(id: String) = if (id.startsWith("agent:")) AgentDesk.find(app.prefs, id) else null
    /** The mascot of the agent, in its color. */
    private fun FrameLayout.face(task: AgentTask?, x: Int, y: Int, size: Int): View =
        if (task == null || task.bot < 0) icon(R.drawable.ic_agent, x + (size - 24) / 2, y + (size - 24) / 2, 24, accent)
        else place(BotView(context, task.bot, if (task.tint == 0) accent else task.tint), x, y, size, size)
    private fun elapsed() = app.prefs.getLong("elapsed", 0L) +
        if (started == 0L) 0 else (SystemClock.elapsedRealtime() - started).coerceAtLeast(0)

    private fun collect(): List<Live> {
        val entries = app.agenda.entries().filterNot { it.done }
        val time = now()
        val list = mutableListOf<Live>()
        if (playback() != null) list += Live("music", LiveKind.MUSIC)
        entries.filter { it.kind == Kind.TIMER }.sortedBy { if (it.paused > 0) Long.MAX_VALUE else it.due }
            .forEach { list += Live(it.liveId(), LiveKind.TIMER, it.paused == 0L && it.due - time in 1..9999) }
        if (started > 0 || elapsed() > 0) list += Live("watch", LiveKind.WATCH)
        // Alarms and reminders wait their turn: only the next of each, and one just created.
        for ((kind, type) in listOf(Kind.ALARM to LiveKind.ALARM, Kind.REMINDER to LiveKind.REMINDER)) {
            val next = entries.filter { it.kind == kind && it.due > 0 }.sortedBy { it.due }
            next.filterIndexed { i, item -> i == 0 || item.liveId() == picked }.forEach { list += Live(it.liveId(), type) }
        }
        // Of the finished tasks nobody has looked at, only the last one takes room here.
        val tasks = AgentDesk.all(app.prefs).filter { it.live }
        tasks.filter { it.running || it.asking || it == tasks.first { t -> !t.running && !t.asking } }.forEach { list += Live(it.liveId, LiveKind.AGENT, it.asking) }
        return liveOrder(list, picked)
    }

    private fun Entry.time() = due.fmt("HH:mm")
    private fun Entry.whenIt() = when {
        daily -> due.day() + ", todos os dias"
        kind == Kind.REMINDER -> due.day() + " às " + time()
        else -> due.day()
    }
    /** The large value of an activity, which the pill shows small and the window shows at 96 px. */
    private fun number(id: String): String = when {
        id == "watch" -> span(elapsed() / 1000 * 1000)
        else -> entry(id)?.let { if (it.kind == Kind.TIMER) span(it.left()) else it.time() } ?: ""
    }
    private fun ring(id: String): Ring = when {
        id == "music" -> playback()?.let { p -> if (p.track.durationMs > 0) Ring.Part((p.position() / p.track.durationMs.toFloat()).coerceIn(0f, 1f)) else Ring.None } ?: Ring.None
        id == "watch" -> Ring.Part(elapsed() / 1000 % 60 / 60f)
        id.startsWith("agent:") -> if (agent(id)?.running == true) working() else if (agent(id)?.asking == true) Ring.Part(1f) else Ring.None
        else -> entry(id)?.takeIf { it.kind == Kind.TIMER }?.let { Ring.Part((it.left() / it.total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)) } ?: Ring.None
    }
    private fun running(id: String): Boolean? = when (id) {
        "music" -> playback()?.playing == true
        "watch" -> started > 0
        else -> entry(id)?.takeIf { it.kind == Kind.TIMER }?.let { it.paused == 0L }
    }
    private fun toggle(id: String) {
        val on = running(id) ?: return
        when (id) {
            "music" -> app.player.command(if (on) "pause" else "play")
            "watch" -> app.prefs.edit().putLong("elapsed", elapsed()).putLong("started", if (on) 0 else SystemClock.elapsedRealtime()).apply()
            else -> entry(id)?.let { app.agenda.put(if (on) it.copy(due = 0, paused = it.left().coerceAtLeast(1)) else it.copy(due = now() + it.paused, paused = 0)) }
        }
        sync()
    }
    private fun remove(id: String) {
        if (id == "watch") app.prefs.edit().remove("started").remove("elapsed").apply()
        else entry(id)?.let { app.agenda.remove(it) }
        if (picked == id) picked = null
        app.dismissNotice()
    }

    /** Opens a window with the finger: it stays longer than an answer. */
    private fun peek(card: Notice) {
        // A result that was opened with the finger leaves the pill with its window.
        if (card is Notice.Open) AgentDesk.seen(app.prefs, card.id)
        app.showNotice(card, 14_000)
    }

    // ---------- What the pill shows ----------

    private fun FrameLayout.live(view: TextView, value: () -> String, updates: MutableList<() -> Unit>) {
        updates += { val text = value(); if (view.text != text) view.text = text }
    }
    private fun FrameLayout.playing(control: FrameLayout, id: String, updates: MutableList<() -> Unit>) {
        updates += {
            val on = running(id) == true
            val name = if (on) "Pausar" else "Continuar"
            if (control.contentDescription != name) control.picture(if (on) R.drawable.ic_pause else R.drawable.ic_play_arrow, name)
        }
    }

    /** The main activity, 72 px high: icon or cover, value, one line and one button. */
    private fun compact(item: Live): PillContent {
        val id = item.id
        val counts = item.kind == LiveKind.TIMER || item.kind == LiveKind.WATCH || item.kind == LiveKind.ALARM
        fun title() = when (item.kind) {
            LiveKind.MUSIC -> playback()?.track?.title.orEmpty()
            LiveKind.REMINDER -> entry(id)?.title.orEmpty()
            LiveKind.AGENT -> agent(id)?.headline.orEmpty()
            else -> number(id)
        }
        fun line() = when (item.kind) {
            LiveKind.MUSIC -> if (app.player.loading) "Carregando…" else if (running(id) == true) playback()?.track?.artist.orEmpty() else "Em pausa"
            LiveKind.WATCH -> if (running(id) == true) "Cronômetro" else "Em pausa"
            LiveKind.TIMER -> if (running(id) == true) entry(id)?.title.orEmpty() else "Em pausa"
            LiveKind.ALARM -> entry(id)?.let { (if (it.title == Kind.ALARM.singular) "" else it.title + " · ") + it.whenIt() }.orEmpty()
            LiveKind.REMINDER -> entry(id)?.whenIt().orEmpty()
            LiveKind.AGENT -> agent(id)?.detail.orEmpty()
        }
        val act = running(id) != null
        val style = if (counts) Type.HEADLINE else Type.STRONG
        val widest = maxOf(textWidth(app, title(), style), textWidth(app, line(), Type.SUPPORT), if (act) textWidth(app, "Em pausa", Type.SUPPORT) else 0)
        // A question of an agent is a long line; the whole of it is in the window.
        val w = (72 + widest + 4 + if (act) 72 else 24).coerceIn(240, if (item.kind == LiveKind.AGENT) 380 else 440)
        val layer = FrameLayout(app)
        val updates = mutableListOf<() -> Unit>()
        with(layer) {
            val hit = box(0, 0, w, PILL)
            hit.tap(0, 36) { peek(Notice.Open(id)) }
            if (item.kind != LiveKind.MUSIC) {
                box(12, 12, 48, 48, raised, 24)
                if (item.kind == LiveKind.AGENT) face(agent(id), 18, 18, 36) else icon(item.kind.icon, 24, 24, 24, accent)
            }
            val room = w - 72 - if (act) 72 else 24
            if (!counts) live(label("", Type.STRONG, 72, 10, room), ::title, updates)
            live(label("", Type.SUPPORT, 72, if (counts) 40 else 38, room, tint = muted), ::line, updates)
            if (act) playing(action(R.drawable.ic_pause, "", w - 60, 12, SMALL, Role.RAISED) { toggle(id) }, id, updates)
            updates += { hit.contentDescription = item.kind.title + ". " + title() + ". " + line() + ". Toque para abrir." }
        }
        return PillContent(compactKey(item), id, layer, w, PILL, cover = item.kind == LiveKind.MUSIC,
            hero = if (counts) ({ number(id) }) else null, refresh = { updates.forEach { it() } })
    }

    /** Changes with whatever changes the width of the pill. */
    private fun compactKey(item: Live) = "live-${item.id}-" + when (item.kind) {
        LiveKind.MUSIC -> playback()?.track?.let { it.id + it.title }
        LiveKind.REMINDER -> entry(item.id)?.title
        LiveKind.AGENT -> agent(item.id)?.let { it.state + it.detail }
        else -> number(item.id).length
    }

    private fun bubbleKey(item: Live, more: Int) = if (more > 0) "more-$more" else "bubble-${item.id}"
    private fun bubble(item: Live, more: Int): PillContent {
        val layer = FrameLayout(app)
        val updates = mutableListOf<() -> Unit>()
        val id = item.id
        with(layer) {
            box(0, 0, PILL, PILL).apply {
                contentDescription = if (more > 0) "Mais $more atividades" else item.kind.title + ": trazer para a pílula"
                tap(0, 36) { pick(id) }
            }
            if (more > 0) label("+$more", Type.STRONG, 0, 0, PILL, PILL, align = center)
            else if (item.kind == LiveKind.AGENT) {
                face(agent(id), 14, 14, 44)
                // A dot when there is something to see.
                val dot = box(52, 10, 10, 10, accent, 5)
                updates += { dot.visibility = if (agent(id)?.running == false) View.VISIBLE else View.INVISIBLE }
            } else if (item.kind != LiveKind.MUSIC) {
                icon(item.kind.icon, 24, 13, 24, accent)
                val value = label("", Type.SUPPORT, 0, 36, PILL, align = center).digits()
                value.weight(bold = true)
                live(value, { if (item.kind == LiveKind.WATCH) shortSpan(elapsed() / 1000 * 1000) else entry(id)?.let { if (it.kind == Kind.TIMER) shortSpan(it.left()) else it.time() }.orEmpty() }, updates)
            }
        }
        return PillContent(bubbleKey(item, more), if (more > 0) "more" else id, layer, PILL, PILL,
            cover = more == 0 && item.kind == LiveKind.MUSIC, refresh = { updates.forEach { it() } })
    }
    /** Brings an activity to the pill; the one there becomes a bubble. */
    private fun pick(id: String) {
        picked = id
        sync()
    }

    // Windows: 720 × 240, always icon and name at the top left, what was heard at the top right, a large
    // answer below and the actions at the right.
    private class Sheet(val layer: FrameLayout, val updates: MutableList<() -> Unit> = mutableListOf())

    private fun sheet(open: (() -> Unit)?, says: String): Sheet = Sheet(FrameLayout(app).apply {
        val back = box(0, 0, WINDOW_W, WINDOW_H)
        back.contentDescription = says
        if (open != null) back.tap(0, 36, open)
    })
    private fun Sheet.header(res: Int, title: String, heard: String? = null) = with(layer) {
        icon(res, 24, 20, 24, accent)
        val wide = minOf(textWidth(context, title, Type.SUPPORT) + 4, 400)
        label(title, Type.SUPPORT, 56, 16, wide, 32, accent)
        if (!heard.isNullOrBlank()) label("“$heard”", Type.SUPPORT, 72 + wide, 16, 576 - wide, 32, muted, alignRight)
        action(R.drawable.ic_close, "Fechar", 660, 12, SMALL, Role.QUIET) { app.dismissNotice() }
    }
    private fun Sheet.sub(value: () -> String, room: Int = 440) = with(layer) {
        live(label("", Type.BODY, 24, 188, room, tint = muted).digits(), value, updates)
    }
    private fun Sheet.done(key: String, subject: String = key, hero: (() -> String)? = null, cover: Boolean = false) =
        PillContent(key, subject, layer, WINDOW_W, WINDOW_H, cover = cover, hero = hero, refresh = { updates.forEach { it() } })

    /** The window of something going on. [created]: it answers the request that made it, so it can be undone. */
    private fun window(id: String, created: Boolean, heard: String?): PillContent? {
        if (id == "music") return musicWindow()
        if (id.startsWith("agent:")) return agentWindow(id)
        val key = "win-$id" + if (created) "-new" else ""
        if (id == "watch") return sheet({ app.show(Page.WATCH) }, "Cronômetro. Toque para abrir.").run {
            header(R.drawable.ic_timer, "Cronômetro", heard)
            sub({ if (started > 0) "Em andamento" else if (elapsed() > 0) "Em pausa" else "Zerado" })
            with(layer) {
                playing(action(R.drawable.ic_pause, "", 624, 128, LARGE, Role.PRIMARY) { toggle(id) }, id, updates)
                val w = fit("Zerar")
                button("Zerar", 612 - w, 136, w, role = Role.RAISED) { remove(id) }.let { zero -> updates += { zero.usable(elapsed() > 0) } }
            }
            done(key, id, { number(id) })
        }
        val item = entry(id) ?: return null
        val page = if (item.kind == Kind.TASK || item.kind == Kind.SHOP) Page.LISTS else Page.TIMERS
        return sheet({ app.kind = item.kind; app.show(page) }, item.kind.singular + ". " + item.title + ". Toque para abrir.").run {
            header(item.kind.icon(), when {
                !created -> if (item.kind == Kind.ALARM && item.title != Kind.ALARM.singular) "Alarme · " + item.title else item.kind.singular
                item.kind == Kind.TASK -> "Tarefa adicionada"
                item.kind == Kind.SHOP -> "Adicionado às compras"
                else -> item.kind.singular + " criado"
            }, heard)
            if (item.kind == Kind.TIMER) {
                sub({ entry(id)?.let { it.title + if (it.paused > 0) " · em pausa" else " · termina às " + it.time() }.orEmpty() }, 400)
                with(layer) {
                    playing(action(R.drawable.ic_pause, "", 624, 128, LARGE, Role.PRIMARY) { toggle(id) }, id, updates)
                    action(R.drawable.ic_delete_outline, "Excluir timer", 556, 136, role = Role.RAISED) { remove(id) }
                    val w = fit("+1 min")
                    button("+1 min", 544 - w, 136, w, role = Role.RAISED) {
                        entry(id)?.let { app.agenda.put(if (it.paused > 0) it.copy(paused = it.paused + 60_000) else it.copy(due = it.due + 60_000)) }
                        sync()
                    }
                }
                done(key, id, { number(id) })
            } else {
                val list = item.kind == Kind.TASK || item.kind == Kind.SHOP
                if (item.kind != Kind.ALARM) layer.label(item.title, Type.TITLE, 24, 68, 672, 80, lines = 2)
                sub({
                    if (!list) item.whenIt() else pending(item.kind, app.agenda.entries()).size.let { n ->
                        if (item.kind == Kind.TASK) (if (n == 1) "1 tarefa pendente" else "$n tarefas pendentes") else (if (n == 1) "1 item na lista" else "$n itens na lista")
                    }
                })
                val undo = if (created) "Desfazer" else "Excluir"
                with(layer) { val w = fit(undo); button(undo, 696 - w, 144, w, role = Role.RAISED) { remove(id) } }
                done(key, id, if (item.kind == Kind.ALARM) ({ number(id) }) else null)
            }
        }
    }

    /** What an agent is doing, asks or found. The whole task is one tap away, in Lume Agents. */
    private fun agentWindow(id: String): PillContent? {
        val task = agent(id) ?: return null
        return sheet({ app.openAgents(task.id) }, task.headline + ". " + task.detail + ". Toque para abrir.").run {
            header(R.drawable.ic_agent, task.agent, if (task.running) null else task.title)
            with(layer) {
                removeViewAt(1)
                face(task, 16, 12, 40)
                if (task.running) {
                    label(task.title, Type.TITLE, 24, 60, 672, 72, lines = 2).lineHeight = 36
                    live(label("", Type.BODY, 24, 188, 480, tint = muted), { agent(id)?.line.orEmpty() }, updates)
                } else label(task.detail, Type.HEADLINE, 24, 56, 672, 80, lines = 3).lineHeight = 27
                var x = 696
                fun key(name: String, role: Role, click: () -> Unit) {
                    val w = minOf(fit(name), 208)
                    x -= w
                    button(name, x, 156, w, role = role, click = click)
                    x -= 12
                }
                fun tell(action: String, text: String = "") { app.tellAgent(action, task.id, text); app.dismissNotice() }
                when {
                    task.running -> key("Parar", Role.RAISED) { tell(Door.STOP) }
                    task.asking && task.options.isEmpty() -> key("Responder", Role.PRIMARY) { app.openAgents(task.id) }
                    task.asking -> task.options.reversed().forEachIndexed { i, option -> key(option, if (i == task.options.lastIndex) Role.PRIMARY else Role.RAISED) { tell(Door.ANSWER, option) } }
                    else -> {
                        key("Ver tudo", Role.PRIMARY) { app.openAgents(task.id) }
                        if (task.undo) key("Desfazer", Role.RAISED) { tell(Door.UNDO) }
                    }
                }
            }
            done("win-$id-${task.state}", id)
        }
    }

    private fun musicWindow(): PillContent? {
        playback() ?: return null
        return sheet({ app.openPlayer() }, "Música. Toque para abrir.").run {
            with(layer) {
                live(label("", Type.TITLE, 252, 28, 384), { playback()?.track?.title.orEmpty() }, updates)
                live(label("", Type.BODY, 252, 68, 384, tint = muted), { playback()?.track?.artist.orEmpty() }, updates)
                action(R.drawable.ic_close, "Fechar", 660, 12, SMALL, Role.QUIET) { app.dismissNotice() }
                val back = action(R.drawable.ic_prev, "Anterior", 252, 152, role = Role.RAISED) { app.player.command("previous") }
                playing(action(R.drawable.ic_pause, "", 320, 144, LARGE, Role.PRIMARY) { toggle("music") }, "music", updates)
                val next = action(R.drawable.ic_next, "Próxima", 404, 152, role = Role.RAISED) { app.player.command("next") }
                val heart = action(br.com.lume.common.R.drawable.ic_music_heart_outline, "", 472, 152, role = Role.QUIET, tint = accent) {
                    playback()?.track?.let { app.player.setLiked(it, !app.player.library.liked(it.id)) }
                    sync()
                }
                val time = label("", Type.SUPPORT, 536, 168, 160, tint = muted, align = alignRight).digits()
                updates += {
                    playback()?.let { p ->
                        back.usable(p.hasPrevious)
                        next.usable(p.hasNext)
                        // Only a song of the device can be kept.
                        heart.visibility = if (p.track.own) View.VISIBLE else View.INVISIBLE
                        val liked = app.player.library.liked(p.track.id)
                        val name = if (liked) "Remover dos curtidos" else "Curtir"
                        if (heart.contentDescription != name) heart.picture(if (liked) br.com.lume.common.R.drawable.ic_music_heart
                            else br.com.lume.common.R.drawable.ic_music_heart_outline, name)
                        val text = if (app.player.loading) "Carregando…" else clock(p.position()) + if (p.track.durationMs > 0) " de " + clock(p.track.durationMs) else ""
                        if (time.text != text) time.text = text
                    }
                }
            }
            done("win-music", "music", cover = true)
        }
    }
    private fun clock(ms: Long) = (ms / 60000).toString() + ":" + (ms / 1000 % 60).toString().padStart(2, '0')

    private fun weatherWindow(heard: String?): PillContent {
        val value = app.weather
        if (value == null) {
            return if (app.weatherLoading) note(R.drawable.ic_wb_twilight, "Consultando a previsão…", app.city(), "weather-loading")
                else note(R.drawable.ic_wb_twilight, "Sem previsão agora", app.weatherError.ifBlank { app.city() }, "weather-none")
        }
        return sheet({ app.show(Page.WEATHER) }, value.city + ". " + weatherSpeech(value) + " Toque para abrir.").run {
            header(symbol(value.code, value.night), value.city, heard)
            with(layer) {
                val degrees = "${value.current}°"
                label(degrees, Type.NUMBER, 22, 68, 260)
                icon(symbol(value.code, value.night), (22 + textWidth(context, degrees, Type.NUMBER) + 20).coerceIn(180, 272), 80, 72, accent)
                label(condition(value.code), Type.STRONG, 24, 168, 324)
                label(if (value.feels != null) "Sensação ${value.feels}°" else "Umidade ${value.humidity}%", Type.SUPPORT, 24, 196, 324, tint = muted)
                value.hours.take(5).forEachIndexed { i, hour ->
                    val cell = box(356 + i * 72, 64, 64, 164, raised, 24)
                    cell.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    cell.label(hour.time, Type.SUPPORT, 0, 22, 64, tint = muted, align = center)
                    cell.icon(symbol(hour.code, hour.night), 20, 68, 24, accent)
                    cell.label("${hour.temp}°", Type.STRONG, 0, 114, 64, align = center)
                }
            }
            done("weather-${value.at}")
        }
    }

    /** Up to six items in two columns. Tasks and shopping are concluded right there. */
    private fun listWindow(kind: Kind, heard: String?): PillContent {
        val items = pending(kind, app.agenda.entries())
        if (items.isEmpty()) return note(kind.icon(), listSpeech(kind, items).trimEnd('.'), kind.title, "empty-$kind")
        val checks = kind == Kind.TASK || kind == Kind.SHOP
        if (items.size == 1 && !checks) window(items[0].liveId(), false, heard)?.let { return it }
        fun openApp() { app.kind = kind; app.show(if (checks) Page.LISTS else Page.TIMERS) }
        return sheet(::openApp, kind.title + ". " + listSpeech(kind, items) + " Toque para abrir.").run {
            header(kind.icon(), kind.title + " · ${items.size}", heard)
            val shown = if (items.size > 6) 5 else items.size
            // Up to three take the whole width, so a long name fits; more go in two columns.
            val wide = if (shown > 3) 344 else 696
            fun cell(i: Int, name: String, click: () -> Unit) = layer.box(12 + i / 3 * 352, 60 + i % 3 * 56, wide, 56).apply {
                contentDescription = name
                press(0, 24, click = click)
            }
            items.take(shown).forEachIndexed { i, item ->
                var done = false
                lateinit var name: TextView
                lateinit var row: FrameLayout
                val mark = R.drawable.ic_radio_button_unchecked
                row = cell(i, item.title) {
                    if (!checks) return@cell peek(Notice.Open(item.liveId()))
                    done = !done
                    app.agenda.put(item.copy(done = done))
                    row.picture(if (done) R.drawable.ic_check_circle_outline else mark, item.title)
                    row.stateDescription = if (done) "Concluída" else null
                    name.setTextColor(if (done) muted else white)
                    name.paintFlags = if (done) name.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG else name.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
                }
                row.icon(if (checks) mark else kind.icon(), 12, 16, 24, accent)
                val value = when (kind) {
                    Kind.TIMER -> 96
                    Kind.ALARM, Kind.REMINDER -> 128
                    else -> 0
                }
                name = row.label(if (kind == Kind.ALARM && item.title == Kind.ALARM.singular) item.whenIt() else item.title, Type.STRONG, 48, 0, wide - 60 - value, 56)
                if (value > 0) layer.live(row.label("", Type.STRONG, wide - 12 - value, 0, value, 56, muted, alignRight).digits(), {
                    if (kind != Kind.TIMER) (if (item.due.day() == "Hoje") "" else item.due.fmt("dd/MM") + "  ") + item.time()
                    else entry(item.liveId())?.let { span(it.left()) }.orEmpty()
                }, updates)
            }
            if (items.size > shown) cell(shown, "Ver todas", ::openApp).apply {
                icon(R.drawable.ic_expand_more, 12, 16, 24, accent)
                label("Mais ${items.size - shown}", Type.STRONG, 48, 0, 284, 56, accent)
            }
            done("list-$kind-${items.take(6).joinToString { it.id }.hashCode()}")
        }
    }

    /** An answer that fits in one line. */
    private fun note(res: Int, text: String, line: String, key: String, open: (() -> Unit)? = null): PillContent {
        val widest = maxOf(textWidth(app, text, Type.HEADLINE), if (line.isEmpty()) 0 else textWidth(app, line, Type.SUPPORT))
        val w = (72 + widest + 28).coerceIn(240, 440)
        val layer = FrameLayout(app)
        with(layer) {
            box(0, 0, w, PILL).apply { contentDescription = listOf(text, line).filter { it.isNotEmpty() }.joinToString(". "); if (open != null) tap(0, 36, open) }
            box(12, 12, 48, 48, raised, 24)
            icon(res, 24, 24, 24, accent)
            if (line.isEmpty()) label(text, Type.HEADLINE, 72, 0, w - 96, PILL)
            else {
                label(text, Type.HEADLINE, 72, 8, w - 96)
                label(line, Type.SUPPORT, 72, 40, w - 96, tint = muted)
            }
        }
        return PillContent(key, key, layer, w, PILL)
    }

    private fun message(card: Notice.Message, heard: String?): PillContent {
        val key = "message-$turn"
        val open = { app.open(card) }
        if (!card.miss && textWidth(app, card.text, Type.HEADLINE) <= 344) return note(card.icon, card.text, card.title, key, open)
        val words = Hearing(app, card.icon).apply { dim = false; say(card.text, enter = false) }
        if (words.lines <= 2) {
            val layer = FrameLayout(app)
            layer.box(0, 18, WINDOW_W, 72).apply { contentDescription = card.text; if (!card.miss) setOnClickListener { open() } }
            layer.place(words, 0, 0, Hearing.W, Hearing.H).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            spoken = words
            return PillContent(key, key, layer, WINDOW_W, Hearing.H, Anchor.CENTER)
        }
        return sheet(open, card.title + ". " + card.text).run {
            header(card.icon, card.title.ifEmpty { "Lume" }, heard)
            val long = textWidth(app, card.text, Type.HEADLINE) > 2400
            layer.label(card.text, if (long) Type.BODY else Type.HEADLINE, 24, 64, 672, if (long) 140 else 128, align = android.view.Gravity.TOP, lines = if (long) 5 else 4)
            done(key)
        }
    }
    private var spoken: Hearing? = null
    private fun fitted(words: Hearing, end: Boolean) =
        maxOf(240, PILL + words.wide + if (end) 72 else 36).toFloat() to (if (words.lines > 1) Hearing.H else PILL).toFloat()

    private fun volumeNote(card: Notice.Volume): PillContent {
        fun lit(level: Int) = (VolumeSteps.COUNT * level / card.steps.coerceAtLeast(1).toFloat()).roundToInt()
        val layer = FrameLayout(app)
        with(layer) {
            box(12, 12, 48, 48, raised, 24)
            val speaker = icon(R.drawable.ic_volume_up, 24, 24, 24, accent)
            val text = label("", Type.HEADLINE, 320, 0, 76, PILL, align = alignRight).digits()
            fun say(value: Int) {
                text.text = if (value == 0) "Mudo" else "${(100f * value / VolumeSteps.COUNT).roundToInt()}%"
                speaker.setImageResource(if (value == 0) R.drawable.ic_volume_off else R.drawable.ic_volume_up)
            }
            val steps = place(VolumeSteps(context, lit(card.from)) { value ->
                val set = (value * card.steps / VolumeSteps.COUNT.toFloat()).roundToInt()
                app.setVolume(set)
            }, 72, 8, 240, 56)
            say(lit(card.from))
            steps.passing = { value ->
                say(value)
                // The percentage that was asked for, not the one of the nearest step.
                val now = showing as? Notice.Volume
                if (now != null && value == lit(now.level) && now.level > 0 && !now.dragged) text.text = "${now.percent}%"
            }
            volume = steps
            steps.set(lit(card.level), 260)
            if (card.from == card.level) steps.passing(lit(card.level))
        }
        return PillContent("volume", "volume", layer, 420, PILL)
    }

    /** While a requested song is found and loaded. */
    private fun searching(card: Notice.Music): PillContent {
        val words = Hearing(app).apply { thinking = true; dim = true; say(card.status, enter = false) }
        spoken = words
        val layer = FrameLayout(app)
        layer.place(words, 0, 0, Hearing.W, Hearing.H)
        return PillContent("music-$turn", "music-search", layer, WINDOW_W, Hearing.H, Anchor.CENTER)
    }

    private fun window(card: Notice): PillContent? {
        val heard = app.noticeHeard
        return when (card) {
            is Notice.Open -> window(card.id, false, null)
            is Notice.Created -> window(card.item.liveId(), true, heard)
            is Notice.Listing -> listWindow(card.kind, heard)
            Notice.Weather -> weatherWindow(heard)
            Notice.Watch -> window("watch", false, heard)
            is Notice.Message -> message(card, heard)
            is Notice.Volume -> volumeNote(card)
            is Notice.Music -> searching(card)
        }
    }

    private fun speech(): PillContent {
        val words = Hearing(app).apply { say(LISTENING) }
        hearing = words
        words.tag = "listening"
        val layer = FrameLayout(app)
        layer.place(words, 0, 0, Hearing.W, Hearing.H)
        val cancel = layer.action(R.drawable.ic_close, "Cancelar", WINDOW_W - 60, 30, SMALL, Role.QUIET) { app.stopHearing() }
        return PillContent("speech-$turn", "speech-$turn", layer, WINDOW_W, Hearing.H, Anchor.CENTER, right = cancel)
    }

    private fun ringing(item: Entry): PillContent {
        val layer = FrameLayout(app)
        with(layer) {
            icon(item.kind.icon(), 24, 20, 24, ink)
            label(item.kind.singular, Type.SUPPORT, 56, 16, 400, 32, ink)
            val named = item.title != item.kind.singular
            label(if (named) item.title else if (item.kind == Kind.TIMER) "Acabou o tempo" else item.time(), Type.CLOCK, 24, 68, 672, tint = ink)
            label(if (item.kind == Kind.TIMER) "Terminou às " + item.time() else if (item.daily) item.time() + " · todos os dias" else item.time(),
                Type.BODY, 24, 188, 240, tint = ink)
            val done = fit("Concluir", LARGE)
            val later = fit("Adiar 9 min", LARGE)
            button("Concluir", 696 - done, 144, done, LARGE) { app.dismiss(item, false) }.apply {
                press(ink, 36) { app.dismiss(item, false) }
                setTextColor(accent)
            }
            button("Adiar 9 min", 684 - done - later, 144, later, LARGE) { app.dismiss(item, true) }.apply {
                press(accent, 36) { app.dismiss(item, true) }
                (this as View).foreground = android.graphics.drawable.GradientDrawable().apply { setColor(0); setStroke(3, ink); cornerRadius = 36f }
                setOnFocusChangeListener(null)
            }
        }
        return PillContent("ring-${item.id}", "ring", layer, WINDOW_W, WINDOW_H)
    }

    // ---------- The one place that moves things ----------

    /** Decides the shape of everything from what is going on. */
    fun sync(jump: Boolean = false) {
        if (deck.parent !== root) return
        val now = SystemClock.uptimeMillis()
        val how: Motion? = if (jump || !animated) null else Motion.OPEN
        val before = mode
        val card = app.notice
        live = collect()
        mode = when {
            app.page == Page.RING && app.alarm != null -> Mode.RING
            app.page == Page.LISTEN -> Mode.SPEECH
            card != null -> Mode.WINDOW
            else -> Mode.IDLE
        }
        if (mode == Mode.SPEECH && before != Mode.SPEECH) { turn++; thinking = false; level = 0f; shownLevel = 0f }
        if (mode != Mode.SPEECH) hearing = null
        if (mode != Mode.WINDOW) showing = null
        if (mode != Mode.IDLE) stripShown = false

        // Picked from a bubble: the two shapes trade places instead of swapping what they show.
        val current = main.content
        if (mode == Mode.IDLE && live.size > 1 && current != null && current.key.startsWith("live-") && current.subject != live[0].id) {
            val i = bubbles.indexOfFirst { it.content?.subject == live[0].id && it.shown.to == 1f }
            if (i >= 0) {
                val old = main
                main = bubbles[i]
                bubbles[i] = old
                deck.bringChildToFront(main)
            }
        }

        var size: Pair<Float, Float>? = null
        when (mode) {
            Mode.SPEECH -> {
                if (main.content?.key != "speech-$turn") main.show(speech())
                size = fitted(hearing!!, true)
            }
            Mode.RING -> {
                val item = app.alarm!!
                if (main.content?.key != "ring-${item.id}") main.show(ringing(item))
                size = WINDOW_W.toFloat() to WINDOW_H.toFloat()
            }
            Mode.WINDOW -> {
                if (card !== showing) {
                    val fresh = showing == null || card != showing
                    showing = card
                    if (fresh) turn++
                    if (card is Notice.Created) picked = card.item.takeIf { it.due > 0 || it.paused > 0 }?.liveId() ?: picked
                    val steps = volume
                    if (card is Notice.Volume && main.content?.key == "volume" && steps != null)
                        steps.set((VolumeSteps.COUNT * card.level / card.steps.coerceAtLeast(1).toFloat()).roundToInt())
                    else {
                        spoken = null
                        val content = window(card!!)
                        // What it was about is gone, such as a timer that was just deleted.
                        if (content == null) { app.notice = null; return sync(jump) }
                        main.show(content)
                        if (card is Notice.Message && card.miss) shake()
                    }
                } else if (card is Notice.Weather) window(card)?.let { main.show(it) }
                else if (card is Notice.Open && card.id != "watch" && (if (card.id == "music") playback() == null else if (card.id.startsWith("agent:")) main.content?.key != agent(card.id)?.let { "win-${card.id}-${it.state}" } else entry(card.id) == null) ||
                    card is Notice.Created && entry(card.item.liveId()) == null) { app.notice = null; return sync(jump) }
                val content = main.content!!
                size = spoken?.let { fitted(it, false) } ?: (content.w.toFloat() to content.h.toFloat())
            }
            Mode.IDLE -> live.firstOrNull()?.let { first ->
                if (main.content?.key != compactKey(first)) main.show(compact(first))
                size = main.content!!.w.toFloat() to PILL.toFloat()
            }
        }

        val base = (if (mode == Mode.IDLE && stripShown) ABOVE_STRIP else FLOOR).toFloat()
        val extra = if (mode == Mode.IDLE) live.drop(1) else emptyList()
        val n = minOf(extra.size, 2)
        val shape = size
        val x = if (shape != null) 480 - (shape.first + n * (PILL + 12)) / 2 + shape.first / 2 else 480f
        main.fill = if (mode == Mode.RING) accent else panel
        main.drag = if (mode == Mode.WINDOW || mode == Mode.IDLE) ::drag else null
        if (shape != null) {
            val born = main.shown.to == 0f
            val motion = how?.let { if (born || shape.first * shape.second > main.w.x * main.h.x) Motion.OPEN else Motion.CLOSE }
            if (born) { main.cx.jump(x); main.bottom.jump(base) }
            main.go(now, motion, x, base, shape.first, shape.second, 1f, 1f)
        } else {
            main.go(now, how?.let { Motion.CLOSE }, 480f, base, PILL.toFloat(), PILL.toFloat(), .3f, 0f)
            main.empty()
        }
        val right = if (shape != null) x + shape.first / 2 else 480f
        bubbles.forEachIndexed { i, shape ->
            if (i < n) {
                val more = if (i == 1 && extra.size > 2) extra.size - 1 else 0
                if (shape.content?.key != bubbleKey(extra[i], more)) shape.show(bubble(extra[i], more))
                if (shape.shown.to == 0f) { shape.cx.jump(main.cx.x + main.w.x / 2 - 40); shape.bottom.jump(main.bottom.x) }
                shape.go(now, how, right + 48 + i * (PILL + 12), base, PILL.toFloat(), PILL.toFloat(), 1f, 1f)
            } else {
                shape.go(now, how?.let { Motion.CLOSE }, right - 40, base, PILL.toFloat(), PILL.toFloat(), .3f, 0f)
                shape.empty()
            }
            shape.fill = panel
            shape.drag = null
        }
        halo.beat(mode == Mode.RING)

        val tall = shape != null && shape.second == WINDOW_H.toFloat()
        val low = !tall && mode == Mode.IDLE && stripShown && shape != null
        fun Spring.aim(value: Float, motion: Motion) { if (how == null) jump(value) else go(value, now, motion) }
        val motion = if (tall) Motion.OPEN else Motion.CLOSE
        faceY.aim(if (tall) -82f else if (low) -32f else 0f, motion)
        faceSize.aim(if (tall) .56f else if (low) .87f else 1f, motion)
        light.aim(if (mode == Mode.SPEECH) 1f else 0f, Motion.CLOSE)

        fade(strip, mode == Mode.IDLE && stripShown, 24f, how == null)
        festive.show(mode == Mode.IDLE, !stripShown, how == null)
        fade(greeting, festive.day != null && (mode == Mode.IDLE || mode == Mode.WINDOW), 0f, how == null)
        grip.visibility = if (mode == Mode.IDLE && !stripShown) View.VISIBLE else View.INVISIBLE
        val quiet = mode == Mode.SPEECH || mode == Mode.RING
        soft.forEach { fade(it, !quiet && (it.tag != "temperature" || app.weather != null), 0f, how == null) }
        val name = if (mode == Mode.SPEECH) "Terminei de falar" else TALK
        if (mic.contentDescription != name) mic.picture(if (mode == Mode.SPEECH) R.drawable.ic_done else R.drawable.ic_mic, name)
        val ready = !thinking || mode != Mode.SPEECH
        if (mic.isEnabled != ready) mic.usable(ready)
        fade(mic, mode != Mode.RING, 0f, how == null)

        face.listening = mode == Mode.SPEECH
        face.thinking = mode == Mode.SPEECH && thinking || mode == Mode.WINDOW && card is Notice.Music
        if (mode != Mode.SPEECH && !face.speaking || thinking) face.voice = 0f
        if (before != mode) {
            face.mood = app.mood
            when (mode) { Mode.SPEECH -> face.gesture(Gesture.PERK); Mode.WINDOW -> face.gesture(Gesture.DOWN); else -> Unit }
        }
        face.act = doing()
        // The sky stays over the face for as long as the weather is in the pill.
        // It waits for the window to open: together they are too much for the Lume Device to draw smoothly.
        if (mode == Mode.WINDOW && card is Notice.Weather) {
            if (how == null) app.animateSky(face, false, 60_000)
            else face.postDelayed({ if (deck.isAttachedToWindow && mode == Mode.WINDOW && app.notice is Notice.Weather) app.animateSky(face, false, 60_000) }, 420)
        }
        else if (before == Mode.WINDOW && lastCard is Notice.Weather) app.clearSky()
        lastCard = card
        update()
        if (how == null) settle(now) else run()
    }

    private fun fade(view: View, on: Boolean, fall: Float, jump: Boolean) {
        val shown = view.getTag(R.id.shown) as? Boolean
        if (shown == on) return
        view.setTag(R.id.shown, on)
        view.animate().cancel()
        val strength = if (view === mic && !view.isEnabled) .4f else 1f
        if (on) {
            view.visibility = View.VISIBLE
            if (jump || shown == null) { view.alpha = strength; view.translationY = 0f }
            else view.animate().alpha(strength).translationY(0f).setDuration(SCREEN).withEndAction(null).start()
        } else if (jump || shown == null) { view.visibility = View.INVISIBLE; view.alpha = 0f; view.translationY = fall }
        else view.animate().alpha(0f).translationY(fall).setDuration(SCREEN).withEndAction { view.visibility = View.INVISIBLE }.start()
    }

    /** Numbers, lines and the outline. Once a second when nothing else happens. */
    private fun update() {
        for (shape in shapes()) {
            shape.artwork = app.player.artwork
            shape.refresh()
        }
        visual.playing = mode != Mode.RING && playback()?.playing == true && app.prefs.getBoolean("visualizer", true)
        visual.calm = when (mode) { Mode.SPEECH -> .4f; Mode.WINDOW -> .7f; else -> 1f }
        val card = app.notice
        main.ring = when (mode) {
            Mode.IDLE -> live.firstOrNull()?.let { ring(it.id) } ?: Ring.None
            Mode.WINDOW -> when {
                card is Notice.Open -> ring(card.id)
                card is Notice.Created -> ring(card.item.liveId())
                card is Notice.Listing && main.content?.key?.startsWith("win-") == true -> ring(main.content!!.subject)
                card === Notice.Watch -> ring("watch")
                card is Notice.Music -> main.ring as? Ring.Run ?: Ring.Run(0f)
                else -> Ring.None
            }
            Mode.SPEECH -> if (thinking) main.ring as? Ring.Run ?: Ring.Run(0f) else Ring.Voice(shownLevel)
            Mode.RING -> Ring.None
        }
        if (live.any { agent(it.id)?.running == true }) spin()
        bubbles.forEach { it.ring = it.content?.subject?.takeIf { id -> id != "more" }?.let(::ring) ?: Ring.None }
    }

    // ---------- Frames: only while something moves ----------

    private var scheduled = false
    private fun run() {
        if (scheduled) return
        scheduled = true
        Choreographer.getInstance().postFrameCallback(frame)
    }
    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            scheduled = false
            if (!deck.isAttachedToWindow) return
            val now = nanos / 1_000_000
            settle(now)
            val moving = shapes().any { it.moving } || faceY.moving || faceSize.moving || light.moving
            // On the Lume Device the window that opens has the frames to itself.
            visual.still = moving && Visualizer.compact
            festive.still = visual.still
            val busy = mode == Mode.SPEECH || mode == Mode.WINDOW && app.notice is Notice.Music
            if (busy) voice(now)
            if (moving) run()
            else if (busy && animated) { scheduled = true; Choreographer.getInstance().postFrameCallbackDelayed(this, 17) }
        }
    }
    private fun settle(now: Long) {
        shapes().forEach { if (it.shown.x > 0 || it.moving || it.shown.to > 0) it.place(now) }
        listOf(faceY, faceSize, light).forEach { it.sample(now) }
        face.translationY = faceY.x
        face.scaleX = faceSize.x
        face.scaleY = faceSize.x
        glow.alpha = light.x.coerceIn(0f, 1f)
        glow.visibility = if (light.x > .01f) View.VISIBLE else View.INVISIBLE
    }
    private fun voice(now: Long) {
        shownLevel += (level - shownLevel) * if (level > shownLevel) .45f else .16f
        hearing?.let { if (it.level != shownLevel) { it.level = shownLevel }; it.invalidate() }
        main.ring = if (thinking || mode == Mode.WINDOW) Ring.Run(if (animated) now % 1300 / 1300f else 0f) else Ring.Voice(shownLevel)
    }

    /** The light around an agent that works goes slowly, at 15 frames a second: it can take minutes and the Lume Device has work to do. */
    private fun working() = Ring.Run(if (animated) SystemClock.uptimeMillis() % 2600 / 2600f else 0f)
    private var spinning = false
    private fun spin() {
        if (spinning || !animated) return
        spinning = true
        deck.postDelayed(turnLight, 66)
    }
    private val turnLight = object : Runnable {
        override fun run() {
            spinning = false
            if (!deck.isAttachedToWindow || mode == Mode.SPEECH || mode == Mode.RING || MainActivity.current !== app) return
            var more = false
            for (shape in shapes()) if (shape.content?.subject?.let(::agent)?.running == true && shape.ring is Ring.Run) { shape.ring = working(); more = true }
            if (more) { spinning = true; deck.postDelayed(this, 66) }
        }
    }

    private fun shake() {
        if (!animated) return
        android.animation.ObjectAnimator.ofFloat(main, View.TRANSLATION_X, 0f, -7f, 7f, -4f, 0f).setDuration(320).start()
    }

    private var dragFrom = Float.NaN
    private fun drag(dy: Float, end: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (dragFrom.isNaN()) dragFrom = main.h.to
        val tall = dragFrom > Hearing.H
        if (!end) {
            main.h.hold(if (tall) (dragFrom - dy * if (dy < 0) .15f else .8f).coerceIn(PILL.toFloat(), WINDOW_H + 16f)
                else (dragFrom + (-dy).coerceAtLeast(0f) * .6f).coerceIn(PILL.toFloat(), WINDOW_H.toFloat()))
            main.place(now)
            return
        }
        val from = dragFrom
        dragFrom = Float.NaN
        when {
            mode == Mode.WINDOW && dy > 48 -> app.dismissNotice()
            mode == Mode.IDLE && dy < -24 && live.isNotEmpty() -> peek(Notice.Open(live[0].id))
            else -> { if (animated) main.h.go(from, now, Motion.OPEN) else main.h.jump(from); main.place(now); run() }
        }
    }

    // ---------- From the microphone ----------

    fun level(value: Float) { level = value; face.voice = if (thinking) 0f else value }
    /** The words so far. The last one can still change. */
    fun heard(words: String) {
        val view = hearing ?: return
        view.dim = false
        view.guessing = true
        view.say(words)
        sync()
    }
    fun status(message: String, listening: Boolean) {
        val view = hearing ?: return
        thinking = !listening
        view.thinking = thinking
        view.guessing = listening
        if (thinking) {
            level = 0f
            if (view.said == LISTENING) view.say(message)
            view.dim = true
        }
        sync()
    }

    fun musicChanged() {
        val card = app.notice
        if (card is Notice.Music && mode == Mode.WINDOW) {
            val error = app.player.error
            if (error.isNotBlank()) return app.showNotice(Notice.Message("Música", error, R.drawable.ic_music, Page.HOME, miss = true), 7000)
            if (app.player.playback?.playing == true && !app.player.loading && !app.player.awaiting) {
                picked = "music"
                playback()
                return app.showNotice(Notice.Open("music"), 5000)
            }
        }
        sync()
    }
    fun artworkChanged() {
        shapes().forEach { it.artwork = app.player.artwork }
        visual.follow(app.player.artwork)
    }

    fun badge() {
        val badge = root.findViewWithTag<FrameLayout>("temperature") ?: return
        badge.removeAllViews()
        val f = app.weather
        if (f != null) {
            badge.icon(symbol(f.code, f.night), 16, 16, 24, accent)
            badge.label("${f.current}°", Type.STRONG, 48, 0, 50, 56).digits()
            badge.contentDescription = f.city + ", " + f.current + " graus. Ver clima"
        }
        if (mode != Mode.SPEECH && mode != Mode.RING) fade(badge, f != null, 0f, false)
    }

    // ---------- Once a second ----------

    private var lastMove = 0L
    private var lastAct = Act.REST
    private var lastCard: Notice? = null
    private var checkedMinute = -1L
    private val ticker = object : Runnable {
        override fun run() {
            if (!deck.isAttachedToWindow || app.desk !== this@Desk) return
            if (MainActivity.current === app && !app.formOpen) {
                if (festive.check()) { greet(); festive.show(mode == Mode.IDLE, !stripShown, true); sync() }
                if (collect() != live) sync() else update()
                if (mode == Mode.IDLE || mode == Mode.WINDOW) pose()
            }
            deck.postDelayed(this, 1000 - now() % 1000)
        }
    }
    private fun about(kind: Kind) = when (kind) {
        Kind.TASK, Kind.SHOP -> Act.LIST
        Kind.TIMER -> Act.TIMER
        Kind.ALARM -> Act.ALARM
        Kind.REMINDER -> Act.REMINDER
    }
    private fun about(kind: LiveKind) = when (kind) {
        LiveKind.MUSIC -> Act.MUSIC
        LiveKind.TIMER -> Act.TIMER
        LiveKind.WATCH -> Act.WATCH
        LiveKind.ALARM -> Act.ALARM
        LiveKind.REMINDER -> Act.REMINDER
        LiveKind.AGENT -> Act.REST
    }
    /** What the face does: what the open window is about, or else what is going on. */
    private fun doing(): Act {
        val time = now()
        val card = app.notice
        return when {
            mode == Mode.RING -> Act.RING
            app.agenda.entries().any { !it.done && it.due - time in 1..10000 } -> Act.SOON
            mode == Mode.WINDOW && card is Notice.Volume -> Act.VOLUME
            mode == Mode.WINDOW && card is Notice.Listing -> about(card.kind)
            mode == Mode.WINDOW && card is Notice.Created -> about(card.item.kind)
            mode == Mode.WINDOW && card is Notice.Open && card.id != "music" -> live.firstOrNull { it.id == card.id }?.let { about(it.kind) } ?: Act.REST
            mode == Mode.WINDOW && card === Notice.Watch -> Act.WATCH
            playback()?.playing == true -> Act.MUSIC
            live.any { it.kind == LiveKind.TIMER && running(it.id) == true } -> Act.TIMER
            started > 0 -> Act.WATCH
            // An alarm for tomorrow is no company for today: only the ones about to come.
            else -> app.agenda.entries().filter { !it.done && it.paused == 0L && it.due - time in 1..600_000 && it.kind != Kind.TIMER }.minByOrNull { it.due }?.let { about(it.kind) } ?: Act.REST
        }
    }
    /** The face keeps company to what is going on, and shows the sky once a day. */
    private fun pose() {
        val time = now()
        if (app.weather == null || time - (app.weather?.at ?: 0) > 900000) app.loadWeather()
        val act = doing()
        face.act = act
        if (app.weather != null && checkedMinute != time / 60000 && act != Act.SOON && mode == Mode.IDLE && app.reactions.mood == Mood.CALM && face.sky == null) {
            checkedMinute = time / 60000
            app.animateSky(face, true)
        }
        // A new thing is welcomed, and a long song gets a jump now and then.
        if (act != lastAct || act == Act.MUSIC && time - lastMove > 12_000) {
            if (act != Act.REST && !act.urgent) face.gesture(if (act == lastAct) listOf(Gesture.HOP, Gesture.TILT, Gesture.NOD).random() else Gesture.PERK)
            lastMove = time
            lastAct = act
        }
    }
}

private const val TALK = "Falar com o Lume"
internal const val LISTENING = "Escutando…"
private fun wakeEnabled(app: MainActivity) = app.wakeEnabled
fun today() = now().fmt("EEEE, d 'de' MMMM").replace("-feira", "").replaceFirstChar { it.uppercase() }

fun MainActivity.weatherBadge() { desk?.badge() }
