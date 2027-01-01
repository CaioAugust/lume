package br.com.lume

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout

/** Everything dark but one place of the screen, which moves from one thing to the next. */
private class Spotlight(context: Context) : View(context) {
    private val dim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xe0000000.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }
    private val path = Path()
    private var hole = RectF(480f, 240f, 480f, 240f)
    private var motion: android.animation.ValueAnimator? = null
    init {
        // What is under it is only to be looked at.
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    fun aim(to: RectF) {
        motion?.cancel()
        if (!animated) { hole = to; invalidate(); return }
        val from = RectF(hole)
        motion = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            interpolator = PathInterpolator(.2f, .7f, .3f, 1f)
            addUpdateListener {
                val t = it.animatedValue as Float
                fun mix(a: Float, b: Float) = a + (b - a) * t
                hole = RectF(mix(from.left, to.left), mix(from.top, to.top), mix(from.right, to.right), mix(from.bottom, to.bottom))
                invalidate()
            }
            start()
        }
    }
    override fun onDraw(c: Canvas) {
        val r = minOf(36f, hole.width() / 2, hole.height() / 2)
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        path.addRoundRect(hole, r, r, Path.Direction.CW)
        c.drawPath(path, dim)
        ring.color = accent
        if (hole.width() > 8) c.drawRoundRect(hole, r, r, ring)
    }
}

/**
 * The first use after the call is set up: the key of the Gemini, the invitation to pair the Companion, then Lume arrives, says who it is and
 * shows where things are over the real screens. "Rever o tour", in Ajustes, plays it again from the arrival.
 */
class Tour(private val host: MainActivity) {
    private enum class Step { KEY, COMPANION, HELLO, VOICE, SHORTCUTS, STYLE, APPS, MUSIC }
    private companion object {
        const val WIDE = 516
        const val HIGH = 303
        const val CARD_W = 548
        const val CARD_H = 208
    }

    /** Not called handler: inside a view that name is the one of its window, which does not exist yet at the start. */
    private val later = Handler(Looper.getMainLooper())
    private var step = Step.COMPANION
    private var review = false
    private var arrived = false
    /** The pairing screen was opened from here and comes back here. */
    var linking = false
        private set
    // The Lume and the light outlive the screens under them, so they travel instead of blinking.
    private var guide: Eyes? = null
    private var light: Spotlight? = null
    private var desk: Desk? = null

    private val awake = object : Runnable {
        override fun run() { desk?.shortcuts(true); later.postDelayed(this, 4000) }
    }

    fun open(review: Boolean) {
        clear()
        this.review = review
        step = if (review) Step.HELLO else if (host.vault.ready) Step.COMPANION else Step.KEY
        host.show(Page.TOUR)
    }

    fun clear() {
        later.removeCallbacksAndMessages(null)
        guide = null; light = null; desk = null
        arrived = false
    }

    private fun go(next: Step) { step = next; host.show(Page.TOUR) }

    fun back() = when {
        review && step == Step.HELLO -> finish()
        step == Step.KEY -> Unit
        step == Step.HELLO -> { clear(); go(Step.COMPANION) }
        else -> go(Step.values()[step.ordinal - 1])
    }

    /** From the pairing screen, paired or not. */
    fun linked() { linking = false; go(Step.HELLO) }

    fun finish() {
        clear()
        linking = false
        host.prefs.edit().putBoolean("tourShown", true).remove("welcome").apply()
        host.show(if (review) Page.SETTINGS else Page.HOME)
        if (!review && host.shouldAskPlace()) host.askPlace()
    }

    // ---------- Screen ----------

    fun render() {
        later.removeCallbacksAndMessages(null)
        desk = null
        when (step) {
            Step.HELLO -> hello()
            Step.KEY -> key()
            Step.COMPANION -> companion()
            else -> show()
        }
    }

    private fun lume(): Eyes {
        val eyes = guide ?: Eyes(host, host.look(), Mood.CALM).also {
            guide = it
            it.pivotX = 0f; it.pivotY = 0f
            it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        (eyes.parent as? FrameLayout)?.removeView(eyes)
        eyes.animate().cancel()
        host.root.place(eyes, 0, 0, WIDE, HIGH)
        return eyes
    }

    private fun Eyes.fly(x: Float, y: Float, scale: Float) {
        if (!animated) { translationX = x; translationY = y; scaleX = scale; scaleY = scale; alpha = 1f; return }
        animate().translationX(x).translationY(y).scaleX(scale).scaleY(scale).alpha(1f)
            .setStartDelay(0).setDuration(520).setInterpolator(OvershootInterpolator(.8f)).start()
    }

    /** The Lume rises asleep, wakes with a hop and introduces itself. */
    private fun hello() = with(host.root) {
        light = null
        val aura = place(Aura(context, host.look().color), -49, -130, 1058, 737)
        val x = (960 - WIDE) / 2f
        val words = box(0, 296, 960, 184)
        words.label("Oi, eu sou o Lume", Type.TITLE, 0, 0, 960, align = center)
        words.label("Vim morar aqui. Quer ver onde ficam as coisas?", Type.BODY, 0, 44, 960, tint = muted, align = center)
        val yes = fit("Vamos lá", LARGE)
        val no = fit(if (review) "Sair" else "Pular", LARGE)
        val left = (960 - yes - no - 12) / 2
        words.button("Vamos lá", left, 92, yes, LARGE) { go(Step.VOICE) }
        words.button(if (review) "Sair" else "Pular", left + yes + 12, 92, no, LARGE, Role.SECONDARY) { finish() }
        if (arrived || !animated) {
            val eyes = lume()
            eyes.sleeping = false
            eyes.mood = Mood.HAPPY
            eyes.fly(x, 0f, 1f)
            arrived = true
            return@with
        }
        arrived = true
        words.visibility = View.INVISIBLE
        aura.alpha = 0f
        aura.animate().alpha(1f).setStartDelay(4450).setDuration(900).start()
        lateinit var flight: Flight
        flight = Flight(context, host.look().color) {
            // The living eyes take over in place. Made only now, they still look straight ahead, as the drawn ones do.
            host.root.removeView(flight)
            aura.animate().alpha(1f).setStartDelay(0).setDuration(300).start()
            guide = null
            val eyes = lume()
            eyes.translationX = x
            later.postDelayed({ eyes.mood = Mood.HAPPY; eyes.gesture(Gesture.HOP) }, 260)
            later.postDelayed({
                words.alpha = 0f
                words.translationY = 16f
                words.visibility = View.VISIBLE
                words.animate().alpha(1f).translationY(0f).setDuration(360).start()
            }, 520)
        }
        place(flight, 0, 0, 960, 480)
        flight.play()
    }

    /** One place of a real screen, lit, and the Lume beside it saying what it is for. */
    private fun show() = with(host.root) {
        if (step == Step.MUSIC) host.menu()
        else {
            desk = Desk(host).also { it.begin(); it.face.visibility = View.INVISIBLE }
            // The shortcuts would hide by themselves while they are being explained.
            later.post(awake)
        }
        val lamp = light ?: Spotlight(context).also { light = it }
        (lamp.parent as? FrameLayout)?.removeView(lamp)
        place(lamp, 0, 0, 960, 480)
        val on = host.wakeEnabled
        val call = host.wakePhrase().title
        data class Stop(val hole: RectF, val x: Int, val y: Int, val title: String, val text: String, val mood: Mood)
        fun around(x: Int, y: Int, w: Int, h: Int) = RectF(x - 8f, y - 8f, x + w + 8f, y + h + 8f)
        // Where the grid put the app, whatever the number of apps.
        fun musicHole() = (0 until childCount).map { getChildAt(it) }.firstOrNull { it.contentDescription == "Música" }
            ?.let { (it.layoutParams as FrameLayout.LayoutParams).run { around(leftMargin + 8, topMargin, width - 16, 168) } } ?: RectF(480f, 240f, 480f, 240f)
        val strip = findViewWithTag<FrameLayout>("shortcuts")
        val stripEnd = strip?.getChildAt(strip.childCount - 1)?.let { (it.layoutParams as FrameLayout.LayoutParams).run { leftMargin + width } } ?: 640
        val stop = when (step) {
            Step.VOICE -> Stop(around(864, 384, 72, 72), 396, 156, "Fale comigo",
                if (on) "Diga “$call” ou toque no microfone. Peça música, timer, clima ou o que quiser." else "Toque no microfone e peça. Se quiser me chamar só com a voz, ligue o “$call”.", Mood.CURIOUS)
            Step.SHORTCUTS -> Stop(around(24, 392, stripEnd - 8, 56), 24, 156, "O dia a dia, à mão",
                "Clima, tarefas, timers, lembretes e música. Se sumirem, toque na tela que eles voltam.", Mood.CALM)
            Step.STYLE -> Stop(around(812, 12, 56, 56), 388, 100, "Deixe com a sua cara",
                "Em Aparência você muda a cor da tela, o meu jeito e até troca de mascote.", Mood.WINK)
            Step.APPS -> Stop(around(880, 12, 56, 56), 388, 100, "Tudo o que eu faço",
                "Notícias, agenda, Lume Agents e Ajustes ficam em Aplicativos. Vamos dar uma olhada?", Mood.HAPPY)
            else -> Stop(musicHole(), 388, 268, "Música do seu jeito",
                "Toque as músicas guardadas no aparelho e controle o que toca em outros apps.", Mood.LOVE)
        }
        lamp.aim(stop.hole)
        val card = box(stop.x, stop.y, CARD_W, CARD_H, panel, 36)
        card.isClickable = true
        card.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        card.label(stop.title, Type.HEADLINE, 168, 20, CARD_W - 192)
        card.label(stop.text, Type.BODY, 168, 56, CARD_W - 192, 84, muted, android.view.Gravity.TOP, 3)
        // Where one is, among the five stops.
        for (i in 0 until 5) card.box(44 + i * 18, 124, 10, 10, if (i <= step.ordinal - Step.VOICE.ordinal) accent else raised, 5)
        val last = step == Step.MUSIC
        val forward = if (last) "Concluir" else "Próximo"
        val next = fit(forward, SMALL)
        var right = CARD_W - 20 - next
        card.button(forward, right, 146, next, SMALL) { if (last) finish() else go(Step.values()[step.ordinal + 1]) }
        val out = if (review) "Sair" else "Pular"
        if (!last) {
            right -= fit(out, SMALL) + 4
            card.button(out, right, 146, fit(out, SMALL), SMALL, Role.QUIET) { finish() }
        }
        if (step == Step.VOICE && !on) {
            val name = "Ligar “$call”"
            val w = fit(name, SMALL)
            card.button(name, right - w - 4, 146, w, SMALL, Role.RAISED) { host.toggleWake(); if (host.wakeEnabled) go(Step.VOICE) }
        }
        card.enter(if (animated) 120 else 0)
        val eyes = lume()
        eyes.sleeping = false
        eyes.mood = stop.mood
        eyes.fly(stop.x + 10f, stop.y + 22f, .3f)
        if (stop.mood == Mood.CALM) later.postDelayed({ eyes.gesture(Gesture.DOWN) }, 600)
        Unit
    }

    /** What the key is for and where to get one. Without it the Lume still does everything that lives in the device. */
    private fun key() = with(host.root) {
        light = null
        val ready = host.vault.ready
        label("Chave do Gemini", Type.TITLE, 24, 12, 640, 56)
        if (!ready) corner("Agora não", role = Role.SECONDARY) { go(Step.COMPANION) }
        val left = box(24, 84, 376, 372, panel, 20)
        if (!ready) {
            val card = left.box(68, 24, 240, 240, white, 20)
            card.place(QrCode(context, KEY_PAGE, "QR code da página de chaves do Google AI Studio"), 12, 12, 216, 216)
            left.label("Crie a sua pelo celular", Type.STRONG, 0, 284, 376, align = center)
            left.label("aistudio.google.com/apikey", Type.BODY, 0, 316, 376, tint = muted, align = center)
        }
        val x = 432
        val w = 504
        label(if (ready) "Pronto para conversar" else "Dê inteligência ao Lume", Type.HEADLINE, x, 92, w)
        label(if (ready) "Pergunte o que quiser. Eu mesmo decido o que resolvo aqui e o que vai ao Gemini."
            else "Com uma chave do Gemini, eu converso, respondo perguntas e entendo melhor o que você fala.", Type.BODY, x, 132, w, 84, muted, android.view.Gravity.TOP, 3)
        (if (ready) listOf("A chave fica cifrada neste aparelho", "Você pode trocá-la em Ajustes")
            else listOf("Leia o QR e entre com sua conta Google", "Crie a chave e digite aqui")).forEachIndexed { i, text ->
            label(text, Type.BODY, x + 48, 228 + i * 44, w - 48, 32)
            if (ready) icon(R.drawable.ic_done, x, 232 + i * 44, 24, accent)
            else label("${i + 1}", Type.SUPPORT, x, 228 + i * 44, 32, 32, accent, center).background = tile(raised, 16)
        }
        if (!ready) label("Sem ela, timers, listas, clima e música já funcionam.", Type.SUPPORT, x, 328, w, tint = muted)
        val main = if (ready) "Continuar" else "Digitar a chave"
        button(main, x, 384, fit(main, LARGE), LARGE) { if (ready) go(Step.COMPANION) else host.askKey { go(Step.KEY) } }
        if (ready) {
            val eyes = lume()
            eyes.sleeping = false
            eyes.mood = Mood.HAPPY
            eyes.fly(57f, 140f, .6f)
        }
    }

    private fun companion() = with(host.root) {
        light = null
        label("Lume Companion App", Type.TITLE, 24, 12, 640, 56)
        corner("Agora não", role = Role.SECONDARY) { go(Step.HELLO) }
        val paired = host.link.paired
        val left = box(24, 84, 376, 372, panel, 20)
        left.box(68, 284, 240, 56, raised, 28).label("Até ${Companions.LIMIT} dispositivos", Type.STRONG, 0, 0, 240, 56, align = center)
        val x = 432
        val w = 504
        label(if (paired) "Já estamos conectados" else "Leve o Lume com você", Type.HEADLINE, x, 92, w)
        label("Com o Companion você controla o Lume pelo celular ou pelo computador, na mesma rede Wi-Fi.", Type.BODY, x, 132, w, 84, muted, android.view.Gravity.TOP, 3)
        listOf("Digite pedidos sem precisar falar", "Mude a aparência e os ajustes de longe").forEachIndexed { i, text ->
            icon(R.drawable.ic_done, x, 232 + i * 44, 24, accent)
            label(text, Type.BODY, x + 40, 228 + i * 44, w - 40, 32)
        }
        label("É opcional. Depois, fica em Ajustes, Aparelho.", Type.SUPPORT, x, 328, w, tint = muted)
        val main = if (paired) "Continuar" else "Vincular agora"
        button(main, x, 384, fit(main, LARGE), LARGE) {
            if (paired) go(Step.HELLO) else { linking = true; clear(); host.show(Page.LINK) }
        }
        val eyes = lume()
        eyes.sleeping = false
        eyes.mood = Mood.HAPPY
        eyes.fly(57f, 92f, .6f)
    }
}
