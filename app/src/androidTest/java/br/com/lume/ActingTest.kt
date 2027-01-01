package br.com.lume

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import java.io.File

/**
 * Every emotion and every action on the home screen, one sheet for each style: Lume's eyes and an Open
 * Avatar, in the same order and at the same moment of each scene. [styles] picks some of them, such as "0,1".
 */
fun ScreenTest.actingTest(styles: String): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val before = app.look().mascot
    val names = mapOf(0 to "lume", 1 to "open")
    val scenes = Mood.entries.filter { it.scene != null }.map { it.title to { face: Eyes -> face.mood = it } } +
        Act.entries.map { act -> act.name to { face: Eyes -> if (act == Act.LISTEN) face.listening = true else if (act == Act.THINK) face.thinking = true
            else if (act == Act.SPEAK) { face.speaking = true; face.voice = .7f } else face.act = act } }
    val done = mutableListOf<String>()
    try {
        for (bot in styles.split(',').map { it.toInt() }) {
            runOnMainSync { app.prefs.edit().putInt("mascot", bot).commit(); app.show(Page.HOME) }
            SystemClock.sleep(if (bot == 0) 800 else 7000)
            val cols = 6
            val sheet = Bitmap.createBitmap(cols * 300, (scenes.size + cols - 1) / cols * 200, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; textSize = 18f }
            lateinit var stage: android.widget.FrameLayout
            lateinit var face: Eyes
            runOnMainSync {
                stage = app.root.box(0, 0, 960, 480, bg, 0)
                face = stage.place(Eyes(app, app.look(), Mood.CALM), 222, 91, 516, 303)
            }
            SystemClock.sleep(if (bot == 0) 600 else 5000)
            scenes.forEachIndexed { i, (name, set) ->
                runOnMainSync { face.mood = Mood.CALM; face.act = Act.REST; face.listening = false; face.thinking = false; face.speaking = false; face.voice = 0f; set(face) }
                SystemClock.sleep(1150)
                val shot = checkNotNull(uiAutomation.takeScreenshot())
                val k = shot.width / 960f
                val x = i % cols * 300f
                val y = i / cols * 200f
                canvas.drawBitmap(shot, android.graphics.Rect((180 * k).toInt(), (60 * k).toInt(), (780 * k).toInt(), (440 * k).toInt()),
                    android.graphics.RectF(x, y, x + 300, y + 190), Paint(Paint.FILTER_BITMAP_FLAG))
                canvas.drawText(name, x + 8, y + 20, ink)
                shot.recycle()
            }
            runOnMainSync { app.root.removeView(stage) }
            File(targetContext.cacheDir, "acting-${names[bot]}.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
            sheet.recycle()
            done += names[bot]!!
        }
    } finally {
        runOnMainSync { app.prefs.edit().putInt("mascot", before).commit(); app.show(Page.HOME) }
    }
    return done.joinToString() + ": ${scenes.size} cenas"
}

/** An idle conversation goes home, and not while Lume is still thinking or being written to. */
fun ScreenTest.chatRestTest(): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val rest = app.chatRest
    try {
        runOnMainSync {
            app.chatRest = { 4000L }
            app.history.clear()
            app.history.add(Turn(true, "Oi"))
            app.history.add(Turn(false, "Olá."))
            app.show(Page.CHAT)
        }
        SystemClock.sleep(2500)
        runOnMainSync { check(app.page == Page.CHAT) { "saiu cedo" }; app.busy = true }
        SystemClock.sleep(5500)
        runOnMainSync { check(app.page == Page.CHAT) { "saiu enquanto pensava" }; app.busy = false }
        val from = SystemClock.elapsedRealtime()
        while (app.page == Page.CHAT && SystemClock.elapsedRealtime() - from < 9000) SystemClock.sleep(100)
        val took = SystemClock.elapsedRealtime() - from
        check(app.page == Page.HOME) { "ficou em ${app.page}" }
        check(app.history.size == 2) { "perdeu a conversa" }
        return "voltou ao início em $took ms"
    } finally {
        runOnMainSync { app.busy = false; app.chatRest = rest; app.history.clear(); app.show(Page.HOME) }
    }
}

/** The animated clocks at rest and while a minute turns, all on one page. */
fun ScreenTest.clockMotionTest(): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val styles = ClockFace.entries.filter { it.group == ClockGroup.LIVE } + ClockFace.FLIP + ClockFace.DIAL + ClockFace.CLASSIC + ClockFace.SATURN
    lateinit var stage: android.widget.FrameLayout
    val clocks = mutableListOf<AmbientClock>()
    fun time(value: String) = runOnMainSync { clocks.forEach { it.update(java.time.LocalTime.parse(value)) } }
    fun shot(name: String) = checkNotNull(uiAutomation.takeScreenshot()).let { shot ->
        File(targetContext.cacheDir, "relogio-$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shot.recycle()
    }
    try {
        runOnMainSync {
            stage = app.root.box(0, 0, 960, 480, 0xff000000.toInt(), 0)
            styles.forEachIndexed { i, style -> clocks += stage.place(AmbientClock(app, style, live = true), 8 + i % 3 * 318, 6 + i / 3 * 118, 308, 110) }
        }
        time("19:58")
        SystemClock.sleep(900)
        shot("a")
        for ((name, wait, value) in listOf(Triple("b", 250L, "19:59"), Triple("c", 480L, "20:00"), Triple("d", 760L, "21:37"))) {
            time(value)
            SystemClock.sleep(wait)
            shot(name)
            SystemClock.sleep(1500)
        }
        shot("e")
    } finally { runOnMainSync { app.root.removeView(stage) } }
    return "${styles.size} relógios"
}

/** The always-on screen in every situation, with a song that does not exist and forecasts made up here. */
fun ScreenTest.alwaysTest(style: Int? = null): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val saved = app.prefs.all
    val keys = listOf("clockFace", "ambient_back", "ambient_night", "ambient_mascot", "ambient_facts", "ambient_light", "ambient_delay", "mascot_sleep_delay", "mascot")
    val forecast = app.weather
    val player = app.player
    fun playing(value: Playback?, cover: Bitmap?) {
        PlayerPanel::class.java.getDeclaredField("playback").apply { isAccessible = true }.set(player, value)
        player.field("artwork").set(player, cover)
    }
    val cover = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawPaint(Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 300f, 300f, 0xffff7a45.toInt(), 0xff7b1fa2.toInt(), android.graphics.Shader.TileMode.CLAMP) })
    }
    val song = Playback(MusicTrack("teste", "Tempo Perdido", "Legião Urbana", "", 301_000), true, 96_000, true, true, true)
    val timer = Entry(Kind.TIMER, "Macarrão", now() + 272_000, total = 600_000)
    fun sky(code: Int, night: Boolean) = Forecast("São Paulo", 22, 23, code, night, emptyList())
    fun shot(name: String, face: ClockFace, back: Backdrop, wait: Long = 2600, night: Boolean = false, mascot: Boolean = true, before: () -> Unit = {}) {
        runOnMainSync {
            app.prefs.edit().putInt("clockFace", face.ordinal).putInt("ambient_back", back.ordinal).putBoolean("ambient_night", night).putBoolean("ambient_mascot", mascot)
                .putInt("ambient_light", 0).putInt("ambient_delay", 600).putInt("mascot_sleep_delay", 0).commit()
            app.show(Page.HOME); before(); app.show(Page.AMBIENT)
        }
        SystemClock.sleep(wait)
        capture("sempre-$name") {}
    }
    try {
        if (style != null) {
            // The other style, beside a song and a timer and asleep.
            runOnMainSync { app.prefs.edit().putInt("mascot", style).commit() }
            val slow = 5000L
            shot("m$style-1", ClockFace.ROLL, Backdrop.GLOW, slow)
            shot("m$style-2", ClockFace.LAYERS, Backdrop.GLOW, slow) { playing(song, cover) }
            runOnMainSync { playing(null, null) }
            shot("m$style-3", ClockFace.DIAL, Backdrop.SKY, slow) { app.weather = sky(0, false); app.agenda.put(timer) }
            runOnMainSync { app.agenda.remove(timer) }
            runOnMainSync { app.showMascotSleep(true) }
            capture("sempre-m$style-4") {}
            return "Sempre ativa no estilo $style"
        }
        shot("1-brilho", ClockFace.LIQUID, Backdrop.GLOW) { app.weather = sky(1, false) }
        shot("2-musica", ClockFace.PERIMETER, Backdrop.GLOW, 3600) { playing(song, cover) }
        runOnMainSync { playing(null, null) }
        SystemClock.sleep(1700)
        capture("sempre-3-musica-acabou") {}
        shot("4-timer", ClockFace.FLUID, Backdrop.SKY) { app.agenda.put(timer) }
        runOnMainSync { app.agenda.remove(timer) }
        shot("5-chuva", ClockFace.DAY, Backdrop.SKY) { app.weather = sky(63, false) }
        shot("6-sem-mascote", ClockFace.WORDS, Backdrop.BLACK, mascot = false)
        shot("7-analogico", ClockFace.DIAL, Backdrop.GLOW)
        shot("8-noite", ClockFace.PARTICLES, Backdrop.GLOW, night = true)
        runOnMainSync { app.openSettings(Topic.REST); app.previewAmbient() }
        SystemClock.sleep(2600)
        runOnMainSync { check(!app.ambientNight) { "A prévia ficou no modo noturno" } }
        capture("sempre-12-previa") {}
        runOnMainSync { app.show(Page.HOME); check(!app.ambientPreview) }
        capture("sempre-9-ajustes") { app.openSettings(Topic.REST) }
        capture("sempre-11-relogios") { app.prefs.edit().putInt("clockGroup", 0).commit(); app.show(Page.CLOCKS) }
        SystemClock.sleep(500)
        capture("sempre-11-relogios") {}
    } finally {
        runOnMainSync {
            playing(null, null); app.weather = forecast; app.agenda.remove(timer)
            val edit = app.prefs.edit().remove("clockGroup")
            for (key in keys) when (val value = saved[key]) { is Int -> edit.putInt(key, value); is Boolean -> edit.putBoolean(key, value); else -> edit.remove(key) }
            edit.commit()
            app.show(Page.HOME)
        }
    }
    return "Sempre ativa: 11 telas"
}

/** The home screen doing real things, for one style. Nothing is spoken. */
fun ScreenTest.homeActsTest(style: Int): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val before = app.prefs.getInt("mascot", 0)
    val speak = app.prefs.getBoolean("speak", true)
    val forecast = app.weather
    var step = 0
    val seen = mutableListOf<String>()
    fun face() = app.reactions.face!!
    fun shot(name: String, wait: Long = 1500, act: () -> Unit) {
        runOnMainSync(act)
        SystemClock.sleep(wait)
        capture("casa-$style-${step++}") {}
        seen += name
    }
    val timer = Entry(Kind.TIMER, "Café", now() + 300_000, total = 300_000)
    try {
        runOnMainSync { app.prefs.edit().putInt("mascot", style).putBoolean("speak", false).putInt("mascot_sleep_delay", 0).commit(); app.show(Page.HOME) }
        SystemClock.sleep(if (style == 0) 1200 else 8000)
        shot("chuva", 2200) { app.weather = Forecast("São Paulo", 19, 18, 63, false, emptyList()); app.askWeather() }
        shot("fecha") { app.dismissNotice() }
        shot("sol", 2200) { app.weather = Forecast("São Paulo", 24, 25, 0, false, emptyList()); app.askWeather() }
        shot("timer criado", 900) { app.dismissNotice(); app.agenda.put(timer); app.announce(Notice.Created(timer), createdSpeech(timer, now()), Mood.HAPPY) }
        shot("timer correndo", 3600) { app.dismissNotice() }
        shot("volume") { app.agenda.remove(timer); app.showNotice(Notice.Volume(50, 7, 15), 6000) }
        shot("lista") { app.ask("quais são minhas tarefas") }
        shot("não entendeu", 700) { app.heard("Não entendi.") }
        shot("escuta", 1500) { app.dismissNotice(); app.show(Page.LISTEN); app.desk?.level(.9f) }
        shot("pensa", 1500) { app.desk?.status("Entendendo…", false) }
        shot("bravo", 1300) { app.show(Page.HOME); app.ask("fique bravo") }
        shot("comemora", 1300) { app.ask("comemore") }
    } finally {
        runOnMainSync { app.notice = null; app.agenda.remove(timer); app.weather = forecast; app.history.clear()
            app.prefs.edit().putInt("mascot", before).putBoolean("speak", speak).commit(); app.show(Page.HOME) }
    }
    return seen.joinToString()
}

/** What the things around the mascot draw outside its space, which the clip would cut while it doesn't jump. */
internal fun roomTest(): String {
    val lines = mutableListOf<String>()
    val edge = 120
    for ((w, h) in listOf(516 to 303, 286 to 164, 184 to 108)) for (bot in listOf(false, true)) for (fx in Fx.entries) {
        val props = Props(android.graphics.Color.CYAN)
        val image = android.graphics.Bitmap.createBitmap(w + 2 * edge, h + 2 * edge, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(image)
        val pixels = IntArray(image.width * image.height)
        var worst = 0
        for (t in 300L..5000L step 235) {
            image.eraseColor(0)
            canvas.save()
            canvas.translate(edge.toFloat(), edge.toFloat())
            props.draw(canvas, fx, w.toFloat(), h.toFloat(), bot, t, false, 1f)
            canvas.restore()
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            for (y in 0 until image.height) for (x in 0 until image.width) if (pixels[y * image.width + x] ushr 24 > 40) {
                val over = maxOf(edge - x, x - (edge + w - 1), edge - y, y - (edge + h - 1))
                if (over > worst) worst = over
            }
        }
        image.recycle()
        check(worst == 0 || fx.spills(bot)) { "$fx sai $worst px do espaço de ${w}x$h e seria cortado" }
        if (worst > 0) lines += "$fx ${w}x$h ${if (bot) "mascote" else "olhos"}: $worst px"
    }
    return if (lines.isEmpty()) "Nada sai do espaço" else lines.joinToString("\n")
}

/** At rest the mascot must stay clipped, a jump may leave its space, and the clip must come back. */
fun ScreenTest.clipTest(): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val lines = mutableListOf<String>()
    val mascot = app.prefs.getInt("mascot", 0)
    try {
        for (style in listOf(0, mascot.takeIf { it > 0 } ?: 1)) for (page in listOf(Page.HOME, Page.AMBIENT)) {
            runOnMainSync { app.prefs.edit().putInt("mascot", style).commit(); app.show(Page.APPS); if (page == Page.AMBIENT) app.previewAmbient() else app.show(page) }
            SystemClock.sleep(3500)
            fun find(v: android.view.View): Eyes? = v as? Eyes ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
            var eyes: Eyes? = null
            runOnMainSync { eyes = find(app.root) }
            val face = checkNotNull(eyes) { "Sem mascote em $page" }
            fun clipped(): Boolean { var on = true; runOnMainSync { var g = face.parent as? android.view.ViewGroup; while (g != null && g.width in 1..960) { on = on && g.clipChildren; g = g.parent as? android.view.ViewGroup } }; return on }
            check(clipped()) { "$page ${style}: sem recorte parado" }
            runOnMainSync { face.gesture(Gesture.HOP) }
            var freed = 0
            val until = SystemClock.uptimeMillis() + 1500
            while (SystemClock.uptimeMillis() < until) { if (!clipped()) freed++; SystemClock.sleep(20) }
            check(freed > 0) { "$page ${style}: o salto ficou cortado" }
            SystemClock.sleep(1500)
            check(clipped()) { "$page ${style}: o recorte não voltou" }
            lines += "$page mascote $style: recorte parado, solto em $freed leituras do salto, voltou"
        }
    } finally { runOnMainSync { app.prefs.edit().putInt("mascot", mascot).commit(); app.show(Page.HOME) } }
    return lines.joinToString("\n")
}
