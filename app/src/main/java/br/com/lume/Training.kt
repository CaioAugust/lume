package br.com.lume

import android.Manifest
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import kotlin.concurrent.thread
import kotlin.math.ln

/** What the lessons ask for, in order. Kept apart from the screen so the sequence can be tested. */
object Lessons {
    val calls = listOf(
        "Diga “Ei, Lume”" to "Do jeito que você vai usar no dia a dia.",
        "De novo, do mesmo jeito" to "Mesma voz e mesma distância.",
        "Agora mais baixo" to "Como quem não quer acordar ninguém.",
        "Agora mais rápido" to "Bem curtinho, sem pausa entre as palavras.",
        "Agora mais devagar" to "Separando bem: “Ei… Lume”.",
        "Agora de mais longe" to "Vá até onde você costuma chamar o Lume.",
        "Como quem chama alguém" to "Como se o Lume estivesse em outro cômodo.",
        "Uma última vez" to "Normalmente, de onde você estiver.")
    val others = listOf("Ei, Luna", "E o volume?", "Ei, tudo bem?")
    const val HITS = 3
}

/**
 * Teaching the call, one step at a time: the call eight ways, three phrases that must not wake the
 * Lume, then a short test. Each take is kept on this device for the next training of the model
 * (treino/LEIA-ME.md). The same screen, opened with [Mode.TEST], only tries the call.
 */
class Training(private val host: MainActivity) {
    enum class Mode { TEACH, TEST }
    private enum class Step { INTRO, CALLS, OTHERS, TEST, DONE }

    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var attempt = 0
    @Volatile private var step = Step.INTRO
    /** False while the result of the last take is on screen, so one call is never counted twice. */
    @Volatile private var accepting = false
    private var mode = Mode.TEACH
    private var listening = false
    private var paused = false
    private var pendingPermission = false
    private var status = ""
    private var good = true
    private var taught = 0
    private var others = 0
    private var recognized = 0
    private var saved = 0
    private val tries = mutableListOf<Boolean>()
    var from = Page.HOME
    private val call get() = host.wakePhrase().title

    /** Opens the screen at its start. Call before showing [Page.TRAIN]. */
    fun open(mode: Mode, from: Page) {
        this.mode = mode
        this.from = from
        cancel()
    }

    fun cancel(clear: Boolean = true) {
        attempt++
        accepting = false
        if (listening && !clear) paused = true
        listening = false
        if (clear) {
            pendingPermission = false
            paused = false
            step = if (mode == Mode.TEST) Step.TEST else Step.INTRO
            taught = 0; others = 0; recognized = 0; saved = 0
            tries.clear()
            status = ""
        } else if (paused) status = "Pausado"
    }

    fun leave() {
        cancel()
        mode = Mode.TEACH
        host.prefs.edit().putBoolean("trainingShown", true).apply()
        if (from == Page.HOME && host.prefs.getBoolean("welcome", false)) host.tour.open(false) else host.show(from)
    }

    fun permission() {
        if (!pendingPermission) return
        pendingPermission = false
        if (host.hasMic()) listen() else { paused = true; status = "Permita o microfone para continuar."; good = false; render() }
    }

    private fun begin(next: Step) {
        step = next
        paused = false
        listen()
    }

    private fun prompt() = when (step) {
        Step.CALLS -> Lessons.calls[taught.coerceAtMost(Lessons.calls.lastIndex)]
        Step.OTHERS -> "Agora diga “${Lessons.others[others.coerceAtMost(Lessons.others.lastIndex)]}”" to
            "Essa frase não deve acordar o Lume. Ela mostra o que ignorar."
        else -> "" to ""
    }

    // ---- microphone

    private fun listen() {
        if (!host.hasMic()) {
            pendingPermission = true
            host.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10)
            return
        }
        val id = ++attempt
        listening = true
        paused = false
        accepting = false
        status = "Preparando o microfone…"; good = true
        render()
        thread(name = "lume-treino") {
            runCatching {
                // Wait for the service to release its AudioRecord before opening another.
                repeat(60) { if (WakeService.instance?.usingMic == true && id == attempt) Thread.sleep(25) }
                check(id == attempt && WakeService.instance?.usingMic != true)
                hear(id)
            }.onFailure {
                handler.post {
                    if (id != attempt) return@post
                    listening = false; paused = true
                    status = "Microfone indisponível. Tente de novo."; good = false
                    render()
                }
            }
        }
    }

    /** Runs on the worker: the call model, plus a simple split of the sound into separate takes. */
    private fun hear(id: Int) {
        val detector = host.wakeDetector()
        val samples = CallSamples(host)
        val room = InputLevel(host.prefs.getInt("sensitivity", 1))
        var woke = false
        var near = false
        var reported = false
        detector.heard = { heard ->
            if (heard.accepted) woke = true else near = true
            // In the test, answer as soon as the Lume would have woken.
            if (heard.accepted && step == Step.TEST && !reported) {
                reported = true
                handler.post { if (id == attempt) tested(true) }
            }
        }
        host.focusedInput().use { mic ->
            val frame = ByteArray(FRAME)
            val raw = (mic as? FilteredInput)?.raw
            repeat(25) { mic.read(frame); samples.add(raw ?: frame); room.observe(energy(raw ?: frame), false) }
            handler.post { if (id == attempt) { accepting = true; say(ready()) } }
            var frames = 0
            var loud = 0
            var start = -1
            var last = -1
            var quiet = 0
            while (id == attempt) {
                mic.read(frame)
                val audio = raw ?: frame
                frames++
                samples.add(audio)
                detector.accept(audio)
                val level = energy(audio)
                val speaking = level > room.sustainedThreshold()
                room.observe(level, start >= 0)
                if (frames % 4 == 0) {
                    // The voice against the room: full at 30 times the noise.
                    val bar = if (step == Step.TEST) detector.progress else (ln(maxOf(1.0, level / room.noise)) / ln(30.0)).toFloat().coerceIn(0f, 1f)
                    handler.post { if (id == attempt) host.root.findViewWithTag<View>("trainLevel")?.scaleX = bar }
                }
                loud = if (speaking) loud + 1 else 0
                if (start < 0) {
                    if (loud >= 3 && accepting) { start = frames - 3; last = frames; woke = false; near = false; reported = false }
                    else if (accepting && ++quiet == 500) { quiet = 0; handler.post { if (id == attempt) say("Não ouvi nada. Fale um pouco mais alto ou mais perto.", false) } }
                    continue
                }
                if (speaking) last = frames
                // The call model answers a moment after the word ends, so wait half a second of quiet.
                if (frames - last < 25 && frames - start < 220) continue
                val length = last - start
                start = -1; quiet = 0
                when {
                    length < 10 -> continue
                    step == Step.TEST -> if (!reported) { val close = near; handler.post { if (id == attempt) tested(false, close) } }
                    length >= 200 -> handler.post { if (id == attempt) say("Muito longo. Diga só “${call}” e faça uma pausa.", false) }
                    else -> {
                        val kind = if (step == Step.CALLS) "chamada" else "parecida"
                        val hit = woke
                        val kept = samples.save(kind, if (hit) 1f else 0f, always = true)
                        accepting = false
                        handler.post { if (id == attempt) took(hit, kept) }
                    }
                }
            }
        }
    }

    private fun ready() = when (step) {
        Step.TEST -> "Ouvindo. Diga “$call”."
        else -> "Pode falar"
    }

    // ---- results, on the main thread

    private fun took(hit: Boolean, kept: Boolean) {
        if (kept) saved++
        if (step == Step.CALLS) {
            taught++
            if (hit) recognized++
            say(if (hit) "Reconheci e gravei." else "Gravada. Essa eu ainda não reconheci.", true)
        } else {
            others++
            say(if (hit) "Essa me confundiu. Ótimo exemplo para o ajuste." else "Gravada.", true)
        }
        val id = attempt
        handler.postDelayed({
            if (id != attempt) return@postDelayed
            when {
                step == Step.CALLS && taught >= Lessons.calls.size -> step = Step.OTHERS
                step == Step.OTHERS && others >= Lessons.others.size -> step = Step.TEST
            }
            status = ready(); good = true
            accepting = true
            render()
        }, 1300)
        render()
    }

    private fun tested(hit: Boolean, close: Boolean = false) {
        tries.add(hit)
        if (tries.size > 10) tries.removeAt(0)
        if (mode == Mode.TEACH && tries.count { it } >= Lessons.HITS) {
            cancel(false)
            paused = false
            step = Step.DONE
            render()
            return
        }
        say(when {
            hit -> "Reconheci. Tente de outro jeito."
            close -> "Quase. Repita “$call” um pouco mais claro."
            else -> "Não reconheci. Diga “$call” de novo."
        }, hit)
        render()
    }

    private fun say(text: String, ok: Boolean = true) {
        status = text; good = ok
        host.root.findViewWithTag<TextView>("trainStatus")?.apply {
            this.text = text
            setTextColor(if (ok) white else DANGER)
        }
    }

    // ---- screen

    fun render(): Unit = with(host.root) {
        removeAllViews()
        val teaching = mode == Mode.TEACH
        // The first thing a new Lume shows is its name.
        if (from == Page.HOME && step == Step.INTRO && teaching) logo(24, 20, 40)
        else label(if (teaching) "Treinar a chamada" else "Testar a chamada", Type.TITLE, 24, 12, 640, 56)
        corner(when { step == Step.DONE -> "Fechar"; from == Page.HOME && step == Step.INTRO -> "Agora não"; else -> "Sair" }, role = Role.SECONDARY) { leave() }

        // Left: the mascot and where you are.
        val card = box(24, 84, 336, 372, panel, 20)
        val hits = tries.count { it }
        val mood = when {
            step == Step.DONE || (tries.lastOrNull() == true && step == Step.TEST) -> Mood.HAPPY
            listening -> Mood.CURIOUS
            else -> Mood.CALM
        }
        card.place(Eyes(context, host.look(), mood, listening), 24, 24, 288, 172)
        val (count, total, done) = when (step) {
            Step.INTRO -> Triple("3 passos · 1 minuto", 3, 0)
            Step.CALLS -> Triple("Chamada ${minOf(taught + 1, Lessons.calls.size)} de ${Lessons.calls.size}", Lessons.calls.size, taught)
            Step.OTHERS -> Triple("Frase ${minOf(others + 1, Lessons.others.size)} de ${Lessons.others.size}", Lessons.others.size, others)
            Step.TEST -> if (teaching) Triple("Acerto ${minOf(hits + 1, Lessons.HITS)} de ${Lessons.HITS}", Lessons.HITS, hits)
                else Triple(if (tries.isEmpty()) "Nenhuma tentativa" else "Reconheci $hits de ${tries.size}", 10, -1)
            Step.DONE -> Triple("Tudo pronto", 3, 3)
        }
        card.label(count, Type.STRONG, 12, 212, 312, align = center)
        val size = 16
        val gap = if (total > 8) 28 else 32
        for (i in 0 until total) {
            val color = when {
                done < 0 -> when (tries.getOrNull(i)) { true -> accent; false -> DANGER; null -> raised }
                i < done -> accent
                i == done && listening -> muted
                else -> raised
            }
            card.box((336 - total * gap) / 2 + i * gap + (gap - size) / 2, 260, size, size, color, size / 2)
        }
        card.label(when (step) {
            Step.INTRO, Step.DONE -> "As gravações ficam só neste aparelho."
            Step.CALLS, Step.OTHERS -> "Passo ${if (step == Step.CALLS) 1 else 2} de 3"
            Step.TEST -> if (teaching) "Passo 3 de 3" else "Nada é gravado no teste."
        }, Type.SUPPORT, 24, 300, 288, 48, muted, center, 2)

        // Right: one instruction, what the Lume heard, and the next action.
        val (chip, title, hint) = when (step) {
            Step.INTRO -> Triple(if (host.wakeEnabled) "“$call” já está ligado" else "Como funciona", "Grave sua voz para o Lume",
                "Repita a chamada algumas vezes. O Lume ouve sozinho e avança a cada fala.")
            Step.CALLS -> prompt().let { Triple("Passo 1 · Sua chamada", it.first, it.second) }
            Step.OTHERS -> prompt().let { Triple("Passo 2 · Frases parecidas", it.first, it.second) }
            Step.TEST -> if (teaching) Triple("Passo 3 · Teste", "Agora teste: “$call”", "Três acertos concluem. Fale de onde quiser.")
                else Triple("Teste", "Diga “$call”", "A barra enche conforme o Lume reconhece. Teste também baixo e de longe.")
            Step.DONE -> Triple("Treino concluído", "Pronto",
                "Reconheci $recognized das ${Lessons.calls.size} chamadas. As $saved gravações ficam aqui para o próximo ajuste do modelo.")
        }
        val x = 392
        val w = 544
        label(chip, Type.SUPPORT, x, 88, w, tint = accent)
        label(title, Type.TITLE, x, 116, w)
        label(hint, Type.BODY, x, 160, w, 60, muted, android.view.Gravity.TOP, 2)

        if (step == Step.INTRO) {
            listOf("Diga “$call” 8 vezes, de jeitos diferentes", "Diga 3 frases parecidas", "Teste a chamada").forEachIndexed { i, text ->
                val y = 240 + i * 44
                label("${i + 1}", Type.SUPPORT, x, y, 32, 32, accent, center).background = tile(raised, 16)
                label(text, Type.BODY, x + 48, y, w - 48, 32)
            }
        } else {
            val pill = box(x, 244, w, 100, panel, 20)
            pill.icon(when {
                step == Step.DONE -> R.drawable.ic_check_circle_outline
                paused || !listening -> R.drawable.ic_pause
                else -> R.drawable.ic_mic
            }, 24, if (step == Step.DONE) 38 else 24, 24, if (listening || step == Step.DONE) accent else muted)
            pill.label(when {
                step == Step.DONE -> "Agora é só dizer “$call”."
                status.isNotBlank() -> status
                else -> ready()
            }, Type.STRONG, 64, if (step == Step.DONE) 36 else 22, w - 88, tint = if (good) white else DANGER).tag = "trainStatus"
            if (step != Step.DONE) pill.box(64, 66, w - 88, 8, raised, 4).box(0, 0, w - 88, 8, accent, 4).apply {
                tag = "trainLevel"; pivotX = 0f; scaleX = 0f
            }
        }

        fun main(text: String, click: () -> Unit) = button(text, x, 384, fit(text, LARGE), LARGE) { click() }
        fun second(text: String, after: String, click: () -> Unit) = button(text, x + fit(after, LARGE) + 12, 384, fit(text, LARGE), LARGE, Role.SECONDARY) { click() }
        when {
            step == Step.INTRO -> main("Começar") { begin(Step.CALLS) }
            step == Step.DONE -> {
                main("Concluir") { leave() }
                second("Treinar de novo", "Concluir") { open(Mode.TEACH, from); begin(Step.CALLS) }
            }
            !listening -> {
                main("Continuar") { listen() }
                if (teaching) second("Recomeçar", "Continuar") { open(Mode.TEACH, from); begin(Step.CALLS) }
                else second("Concluir", "Continuar") { leave() }
            }
            step == Step.TEST && !teaching -> main("Concluir") { leave() }
            step == Step.TEST -> button("Pular teste", x, 384, fit("Pular teste", LARGE), LARGE, Role.SECONDARY) { cancel(false); paused = false; step = Step.DONE; render() }
            else -> button("Pausar", x, 384, fit("Pausar", LARGE), LARGE, Role.SECONDARY) { cancel(false); render() }
        }
        // The test screen starts listening at once: there is nothing to read first.
        if (!teaching && step == Step.TEST && !listening && !paused && !pendingPermission) handler.post { if (!listening && host.page == Page.TRAIN) listen() }
        Unit
    }
}
