package br.com.lume

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.view.View
import android.widget.*
import kotlin.concurrent.thread

/** The top of a full-width screen: back, its name and, except in Aplicativos, the way to the apps. The space from x = 480 to 868 is free. */
fun MainActivity.head(title: String, close: () -> Unit = { show(Page.HOME) }) = with(root) {
    action(R.drawable.ic_arrow_back, "Voltar", 24, 12) { close() }
    label(title, Type.TITLE, 96, 12, 560, 56)
    if (page != Page.MENU) action(R.drawable.ic_dashboard, "Aplicativos", 880, 12) { show(Page.MENU) }
}

/** Conversa: the face on the left, what was said on the right. */
fun MainActivity.chat() = with(root) {
    val style = look()
    head("Conversa")
    if (history.isNotEmpty()) action(R.drawable.ic_delete_outline, "Limpar conversa", 812, 12, role = Role.QUIET) {
        history.clear()
        cloudHistory.clear()
        pendingQuestion = null
        pendingLocalRequest = null
        show(Page.CHAT)
    }.apply {
        tag = "clearChat"
        visibility = if (busy) View.GONE else View.VISIBLE
    }
    if (chatListening) place(ListeningGlow(context, style.color), 0, 280, 960, 200).tag = "glow"
    place(Aura(context, style.color), -175, -22, 655, 560)
    val face = Eyes(context, style, mood, chatListening)
    face.thinking = busy
    val last = history.lastOrNull()
    face.act = when {
        last == null || last.user -> Act.REST
        last.card is Briefing.Headlines -> Act.NEWS
        last.card != null -> Act.SPORT
        last.checklistId != null -> Act.LIST
        else -> Act.REST
    }
    reactions.face = place(face, 24, 104, 264, 198)
    label(if (chatListening) LISTENING else "Lume", Type.HEADLINE, 24, 312, 264, tint = accent, align = center).tag = "chatState"
    action(R.drawable.ic_keyboard, "Digitar", 72, 384, LARGE) { typeMessage() }
    if (chatListening) action(R.drawable.ic_done, "Terminei de falar", 168, 384, LARGE, Role.PRIMARY) {
        voice?.end() ?: WakeService.instance?.end()
    }.tag = "stopCapture"
    else action(R.drawable.ic_mic, "Falar", 168, 384, LARGE, Role.PRIMARY) { listen() }
    conversation()
}

fun MainActivity.typeMessage() {
    if (busy) return toast("Aguarde a resposta do Lume.")
    input("Converse com o Lume", "Ex. “timer de cinco minutos” ou “pesquise…”", action = "Enviar", limit = 1200) { ask(it) }
}

private fun MainActivity.conversation() = with(root) {
    val question = pendingQuestion
    val scroll = place(ScrollView(context), 312, 84, 624, if (question != null) 300 else 372)
    scroll.isVerticalScrollBarEnabled = false
    scroll.isVerticalFadingEdgeEnabled = true
    scroll.setFadingEdgeLength(24)
    val stack = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    scroll.addView(stack)
    fun bubble(turn: Turn): TextView {
        val row = FrameLayout(context)
        val text = row.label(turn.message, if (turn.user) Type.STRONG else Type.BODY, 0, 0, -2, -2, if (turn.user) accent else white, lines = 500)
        text.maxWidth = 560
        text.background = tile(if (turn.user) raised else panel, 24)
        text.setPadding(24, 16, 24, 16)
        (text.layoutParams as FrameLayout.LayoutParams).gravity = if (turn.user) android.view.Gravity.END else android.view.Gravity.START
        row.setPadding(0, 0, 0, 12)
        stack.addView(row, -1, -2)
        return text
    }
    // Where the newest answer starts: its card, or its text when there is no card.
    var newest: View? = null
    history.forEach { turn ->
        newest = bubble(turn).parent as View
        turn.checklistId?.let { id ->
            val row = FrameLayout(context)
            row.button("Abrir checklist", 0, 0, row.fit("Abrir checklist"), role = Role.RAISED) {
                if (agenda.checklists.lists().none { it.id == id }) toast("Esse checklist foi excluído.")
                else { appsReturn = Page.CHAT; openChecklists(id) }
            }
            stack.addView(row, 624, 68)
        }
        turn.card?.let { card ->
            val row = FrameLayout(context).apply { showBriefing(this@conversation, card, 616, 3) }
            stack.addView(row, 616, briefingHeight(card, 3) + 12)
            newest = row
        }
    }
    scroll.tag = "chatScroll"
    if (busy) {
        stack.addView(ThinkingDots(context).apply { tag = "thinking" }, 116, 64)
        val draft = bubble(Turn(false,""))
        draft.tag = "draft"
        (draft.parent as View).visibility = View.GONE
    }
    if (history.isEmpty() && !busy && !chatListening) bubble(Turn(false, "Oi, eu sou o Lume. Diga “me acorde às sete” ou faça uma pergunta."))
    // What is being said, as a message of the user's that fills in while they speak.
    if (chatListening) bubble(Turn(true, LISTENING)).apply { tag = "heard"; setTextColor(muted) }
    // The newest message ends at the bottom. One taller than the screen starts at its top.
    scroll.post {
        val end = maxOf(0, stack.height - scroll.height)
        scroll.scrollTo(0, if (busy || chatListening) end else minOf(end, newest?.let { maxOf(0, it.top - 20) } ?: end))
    }
    if (question != null) {
        val open = fit("Adicionar chave")
        // The question is still there: with the key in place, it is answered.
        button("Adicionar chave", 312, 400, open) { askKey { ask(question) } }
        button("Cancelar", 324 + open, 400, fit("Cancelar"), role = Role.SECONDARY) { pendingQuestion = null; show(Page.CHAT) }
    }
}

/** The words heard so far, in the pill or as a message of the conversation. */
fun MainActivity.caption(heard: String) {
    val words = stripCall(heard)
    if (words.isBlank()) return
    if (page == Page.LISTEN) desk?.heard(words)
    else if (page == Page.CHAT && chatListening) {
        root.findViewWithTag<TextView>("heard")?.apply { text = words; setTextColor(accent) }
        root.findViewWithTag<ScrollView>("chatScroll")?.let { it.post { it.fullScroll(View.FOCUS_DOWN) } }
    }
}

fun MainActivity.voiceStatus(message: String) {
    val listening = message == "Ouvindo…"
    if (page == Page.LISTEN) { desk?.status(message, listening); return }
    if (page != Page.CHAT || !chatListening) return
    // Without words yet, the message says what happens now; words already shown stay.
    val caption = root.findViewWithTag<TextView>("heard")
    if (!listening && caption?.text == LISTENING) caption.text = message
    root.findViewWithTag<ListeningGlow>("glow")?.thinking = !listening
    root.findViewWithTag<TextView>("chatState")?.text = if (listening) LISTENING else message
    root.findViewWithTag<View>("stopCapture")?.usable(listening)
}

fun MainActivity.listen(followUp: Boolean = false) {
    if (busy) return toast("Aguarde a resposta do Lume.")
    if (!followUp) { followUps = 0; confused = 0 }
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7)
        return
    }
    speech.stop()
    if (wakeEnabled) {
        WakeService.instance?.trigger(followUp = followUp) ?: run { if (!followUp) toast("Já vou ouvir…") }
        return
    }
    lateinit var capture: Voice
    fun complete(block: () -> Unit) = runOnUiThread {
        if (voice == capture && !isDestroyed) {
            capture.cancel()
            voice = null
            chatListening = false
            block()
        }
    }
    // A follow-up that hears nothing goes back to the conversation quietly.
    capture = Voice(applicationContext, { complete { ask(it) } }, { complete { pendingQuestion = null; if (followUp) show(Page.CHAT) else heard(it) } }) { message ->
        runOnUiThread { if (voice === capture) voiceStatus(message) }
    }
    capture.onPartial = { words -> runOnUiThread { if (voice === capture) caption(words) } }
    capture.onLevel = { level -> runOnUiThread { if (voice === capture) listenLevel(level) } }
    if (page == Page.CHAT) {
        chatListening = true
        listenFrom = Page.CHAT
        show(Page.CHAT)
    } else show(Page.LISTEN)
    voice = capture
    runCatching { capture.start() }.onFailure { complete { heard("Confira o microfone e as permissões do Android.") } }
}
/** A capture that ended without words: the pill shakes its head, or a message if it began in Conversa. */
fun MainActivity.heard(error: String) {
    if (!dictated(null)) announce(Notice.Message("Tente de novo", error, R.drawable.ic_mic, miss = true), error, Mood.CONFUSED)
}

fun MainActivity.reply(message: String, action: Mood = Mood.CALM, card: Briefing? = null, readBriefing: Boolean = false,
                       checklistId: String? = null, readAloud: Boolean = true) {
    history.add(Turn(false, message, card, checklistId))
    if (history.size > 30) history.subList(0, history.size - 30).clear()
    if (page in setOf(Page.HOME, Page.LISTEN, Page.CHAT) && !formOpen) {
        show(Page.CHAT)
        val read = readAloud && if (readBriefing) prefs.getBoolean("speak",true) && speech.ready else speech.readLocal
        reactions.reply(message, action, if (MainActivity.visible && read) speech else null) { continueConversation() }
    }
}

fun MainActivity.ask(text: String) {
    if (busy || page == Page.RING) return
    pendingQuestion = null
    speech.stop()
    if (page == Page.LISTEN && dictated(text)) return
    if (pendingLocalRequest == null && answersAgent(text)) return
    // The window of the answer repeats what was heard, so it can be checked.
    spokenRequest = text.takeIf { page == Page.LISTEN }
    val fromChecklist = page == Page.CHECKLISTS || page == Page.LISTEN && listenFrom == Page.CHECKLISTS
    val fromChat = page == Page.CHAT || page == Page.LISTEN && listenFrom == Page.CHAT
    val routed = route(text, activeChecklist = checklistId.takeIf { fromChecklist },
        tuyaNames = if (SMART_HOME_ENABLED) TuyaStore(this).names() else emptySet())
    val pending = pendingLocalRequest
    pendingLocalRequest = null
    val request = if (listeningForMusic && pending == null) routed else settle(routed, text, pending, vault.ready)
    if (request.target != Target.HELP) confused = 0
    if (listeningForMusic && request.target in listOf(Target.UNKNOWN, Target.SEARCH, Target.HELP)) {
        song = text.replace(Regex("^(pesquise|pesquisa|busque|procure) ", RegexOption.IGNORE_CASE), "").take(200)
        player.requestMusic(song, autoplay = true)
        return
    }
    fun remember() { history.add(Turn(true, text)) }
    // Asking opens a card that clears itself; "abra …" still opens the full page.
    val app = opensApp(text)
    fun list(type: Kind) {
        kind = type
        if (app) return show(if (kind == Kind.TASK || kind == Kind.SHOP) Page.LISTS else Page.TIMERS)
        remember()
        announce(Notice.Listing(type), listSpeech(type, pending(type, agenda.entries())))
    }
    when (request.target) {
        Target.EMOTION -> { show(Page.HOME); reactions.react(Mood.fromWord(request.value), 5500) }
        Target.CREATE -> {
            remember()
            val item = requireNotNull(request.item)
            agenda.execute(request)
            announce(Notice.Created(item), createdSpeech(item, now()), Mood.HAPPY)
        }
        Target.TIME -> {
            remember()
            announce(Notice.Message(today(), now().fmt("HH:mm"), R.drawable.ic_schedule, Page.CLOCK), agenda.execute(request))
        }
        Target.DATE -> {
            remember()
            announce(Notice.Message("Hoje", today(), R.drawable.ic_schedule, Page.CLOCK), agenda.execute(request))
        }
        Target.MUSIC, Target.PLAY, Target.LIKED, Target.FIND_MUSIC, Target.MUSIC_CONTROL -> handleMusic(request)
        Target.CLOCK -> show(Page.CLOCK)
        Target.STYLE -> show(Page.STYLE)
        Target.SETTINGS -> openSettings()
        Target.MENU -> show(Page.MENU)
        Target.SMART_HOME -> {
            if (SMART_HOME_ENABLED) {
                appsReturn = if (fromChat) Page.CHAT else Page.HOME
                show(Page.SMART_HOME)
            } else {
                announce(Notice.Message("Casa inteligente", SMART_HOME_PAUSED, R.drawable.ic_devices, Page.HOME),
                    SMART_HOME_PAUSED, readAloud = false)
            }
        }
        Target.TUYA_POWER -> {
            remember()
            if (page == Page.LISTEN) show(if (fromChat) Page.CHAT else Page.HOME)
            val respondingOn = page
            if (!SMART_HOME_ENABLED) {
                announce(Notice.Message("Casa inteligente", SMART_HOME_PAUSED, R.drawable.ic_devices, Page.HOME),
                    SMART_HOME_PAUSED, readAloud = false)
            } else TuyaHome.power(this, requireNotNull(request.tuyaPower)) { answer, success ->
                if (!isDestroyed && !formOpen && page == respondingOn && page != Page.RING) {
                    announce(Notice.Message("Casa inteligente", answer, R.drawable.ic_devices, Page.SMART_HOME), answer,
                        if (success) Mood.HAPPY else Mood.CALM, readAloud = false)
                }
            }
        }
        Target.WEATHER -> {
            val query = localWeather(request.value.simple())
            when {
                query != null && (query.tomorrow || query.place?.let { it.simple() != city().simple() } == true) -> { remember(); forecastFor(query) }
                app -> show(Page.WEATHER)
                else -> { remember(); askWeather() }
            }
        }
        Target.TASKS -> list(Kind.TASK)
        Target.SHOP -> list(Kind.SHOP)
        Target.CHECKLIST -> {
            remember()
            val operation = requireNotNull(request.checklist)
            val result = agenda.checklists.execute(operation)
            val made = result.list
            when {
                result.list == null && operation !is ChecklistCommand.Open -> {
                    pendingLocalRequest = Request(Target.HELP, followUp = LocalFollowUp.ChecklistDestination(operation),
                        prompt = result.message)
                    if (page != Page.CHAT) show(Page.CHAT)
                    reply(result.message)
                }
                fromChat && operation is ChecklistCommand.Create && made != null && made.items.isEmpty() -> {
                    val prompt = "${result.message} Quais itens você quer adicionar?"
                    pendingLocalRequest = Request(Target.HELP, followUp = LocalFollowUp.ChecklistItems(made.id), prompt = prompt)
                    reply(prompt, Mood.HAPPY, checklistId = made.id)
                }
                fromChat && operation !is ChecklistCommand.Open -> reply(result.message, Mood.HAPPY, checklistId = result.list?.id)
                result.list != null || operation is ChecklistCommand.Open && operation.title.isBlank() -> {
                    if (!fromChecklist) appsReturn = if (fromChat) Page.CHAT else Page.HOME
                    openChecklists(result.list?.id)
                    if (operation !is ChecklistCommand.Open) toast(result.message)
                }
                else -> reply(result.message)
            }
        }
        Target.REMINDERS -> list(Kind.REMINDER)
        Target.ALARMS -> list(Kind.ALARM)
        Target.TIMERS -> list(Kind.TIMER)
        Target.WATCH, Target.START, Target.PAUSE, Target.RESET -> {
            val message = agenda.execute(request)
            if (app && request.target == Target.WATCH) show(Page.WATCH)
            else announce(Notice.Watch, if (request.target == Target.WATCH) null else message)
        }
        Target.PAUSE_TIMER, Target.RESUME_TIMER -> {
            remember()
            announce(Notice.Listing(Kind.TIMER), agenda.execute(request))
        }
        Target.NEWS, Target.SCORES -> briefingQuery(request.value)?.let { query ->
            if (app) {
                appsReturn = if (page == Page.CHAT) Page.CHAT else Page.HOME
                briefings.choose(query)
                show(Page.NEWS)
            } else briefings.answer(request.value, query)
        }
        Target.AGENT -> { remember(); agents(requireNotNull(request.agent)) }
        Target.VOLUME -> { remember(); changeVolume(requireNotNull(request.volume)) }
        Target.AI, Target.SEARCH -> { remember(); cloud(request.value, request.target == Target.SEARCH) }
        Target.HELP -> {
            remember()
            pendingLocalRequest = request.takeIf { it.followUp != null }
            val prompt = request.prompt
            if (prompt != null) {
                confused = 0
                if (page != Page.CHAT) show(Page.CHAT)
                reply(prompt)
            } else {
                confused++
                announce(Notice.Message("Pode repetir?", "Tente “timer de cinco minutos” ou “alarme às sete e meia”.", R.drawable.ic_mic, miss = true),
                    "Pode repetir o comando? Tente “timer de cinco minutos” ou “alarme às sete e meia”.")
            }
        }
        Target.UNKNOWN -> {
            remember()
            cloud(text, false)
        }
    }
}

private fun MainActivity.cloud(question: String, search: Boolean) {
    if (busy) return
    if (!vault.ready) {
        pendingQuestion = question
        reply("Para conversar, eu preciso de uma chave do Gemini. Timers, listas, clima e música já funcionam sem ela.")
        return
    }
    pendingQuestion = null
    val prior = cloudHistory.takeLast(4)
    busy = true
    show(Page.CHAT)
    val draft = root.findViewWithTag<TextView>("draft")
    val scroll = root.findViewWithTag<ScrollView>("chatScroll")
    var finishSpeech: ((String) -> Unit)? = null
    fun visibleChat() = !isDestroyed && currentChat(draft)
    fun update(text: String) {
        root.findViewWithTag<View>("thinking")?.visibility = View.GONE
        (draft.parent as View).visibility = View.VISIBLE
        draft.text = text
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }
    fun onText(text: String) {
        runOnUiThread {
            if (!visibleChat() || text.isBlank()) return@runOnUiThread
            update(text)
            if (finishSpeech == null && prefs.getBoolean("speak",true)) {
                firstPhrase(text)?.let {
                    finishSpeech = reactions.beginStream(it,speech) { continueConversation() }
                }
            }
        }
    }
    val custom = consult
    thread(name = "lume-gemini") {
        val result = runCatching {
            custom?.invoke(vault, prior, question, search) ?: Gemini.ask(vault,prior,question,search,::onText)
        }
        runOnUiThread {
            if (isDestroyed) return@runOnUiThread
            busy = false
            val answer = result.getOrElse {
                speech.stop()
                (it as? ServiceError)?.message ?: "Não consegui responder agora. Confira a conexão."
            }
            if (result.isSuccess) {
                cloudHistory.add(Turn(true, question))
                cloudHistory.add(Turn(false,answer))
                while (cloudHistory.size > 4) cloudHistory.removeAt(0)
            }
            history.add(Turn(false,answer))
            if (history.size > 30) history.subList(0,history.size-30).clear()
            if (!visibleChat()) {
                if (page == Page.CHAT && !formOpen) show(Page.CHAT)
                return@runOnUiThread
            }
            update(answer)
            reactions.face?.updateBot()
            root.findViewWithTag<View>("clearChat")?.visibility = View.VISIBLE
            val finish = finishSpeech
            if (result.isSuccess && finish != null) finish(answer)
            else {
                val tts = if (result.isSuccess && prefs.getBoolean("speak",true)) speech else null
                reactions.reply(answer, if (result.isSuccess) Mood.CALM else Mood.SAD, tts) { continueConversation() }
            }
        }
    }
}

private fun MainActivity.currentChat(draft: TextView) = MainActivity.current === this &&
    page == Page.CHAT && !formOpen && root.findViewWithTag<TextView>("draft") === draft

class ThinkingDots(context: android.content.Context) : View(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val since = SystemClock.uptimeMillis()
    init { contentDescription = "Pensando" }
    override fun onDraw(canvas: android.graphics.Canvas) {
        val animate = android.animation.ValueAnimator.areAnimatorsEnabled()
        val time = SystemClock.uptimeMillis() - since
        for (i in 0..2) {
            val rise = if (animate) kotlin.math.sin((time - i*115L)/160.0).toFloat().coerceAtLeast(0f) else 0f
            paint.alpha = 140 + (115*rise).toInt()
            canvas.drawCircle(25f + 24*i, 35f-10*rise, 6f+rise, paint)
        }
        if (animate) postInvalidateDelayed(40)
    }
}
