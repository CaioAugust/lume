package br.com.lume

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * Touches the pill as a finger would and records every frame of it. Run with `-e speech pill`, only on a
 * disposable 960 × 480 emulator: it adds two timers and removes them at the end.
 */
fun ScreenTest.pillTour(): String {
    check(Build.MODEL.contains("sdk"))
    val app = startActivitySync(Intent(targetContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
    val report = StringBuilder()
    fun <T> ui(block: MainActivity.() -> T): T {
        var result: Result<T>? = null
        runOnMainSync { result = runCatching { app.block() } }
        return result!!.getOrThrow()
    }
    fun main() = app.desk!!.run { field("main").get(this) as PillShape }
    fun mode() = app.desk!!.run { field("mode").get(this).toString() }
    fun subject() = main().content?.subject
    fun waitFor(what: String, limit: Long = 2500, test: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + limit
        while (SystemClock.uptimeMillis() < end) { if (ui { test() }) return; SystemClock.sleep(30) }
        error("$what: ${ui { "modo ${mode()}, forma ${main().w.x.toInt()}×${main().h.x.toInt()}, conteúdo ${main().content?.key}, tela $page" }}")
    }
    class Frame(val at: Long, val w: Float, val h: Float)
    /** Every frame while [act] runs and for [length] ms after it. */
    fun record(length: Long, act: () -> Unit): List<Frame> {
        val frames = mutableListOf<Frame>()
        var on = true
        val tick = object : Choreographer.FrameCallback {
            override fun doFrame(nanos: Long) {
                if (!on) return
                val pill = main()
                frames += Frame(nanos / 1_000_000, pill.w.x, pill.h.x)
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
        runOnMainSync { Choreographer.getInstance().postFrameCallback(tick) }
        act()
        SystemClock.sleep(length)
        runOnMainSync { on = false }
        return frames
    }
    fun finger(path: List<Pair<Float, Float>>, step: Long = 16) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, at: Pair<Float, Float>) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.first, at.second, 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            sendPointerSync(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, path.first())
        path.drop(1).forEach { SystemClock.sleep(step); send(MotionEvent.ACTION_MOVE, it) }
        SystemClock.sleep(step)
        send(MotionEvent.ACTION_UP, path.last())
    }
    fun tap(x: Int, y: Int) = finger(listOf(x.toFloat() to y.toFloat()), 40)
    fun drag(x: Int, y: Int, dy: Int) = finger((0..8).map { x.toFloat() to y + dy * it / 8f })
    fun summary(name: String, frames: List<Frame>, from: Float, to: Float, limit: Int = 900) {
        val moved = frames.filter { abs(it.h - from) > .5f }
        check(moved.isNotEmpty()) { "$name: a forma não se moveu" }
        val peak = if (to > from) frames.maxOf { it.h } else frames.minOf { it.h }
        val settled = frames.last { abs(it.h - to) > 2 }.at - moved.first().at
        val jump = frames.zipWithNext { a, b -> abs(b.h - a.h) / (b.at - a.at).coerceAtLeast(1) * 16.7f }.max()
        check(abs(frames.last().h - to) < 1) { "$name: parou em ${frames.last().h}" }
        report.append("\n$name: ${from.toInt()} → ${to.toInt()} px, extremo ${"%.1f".format(peak)}, $settled ms, maior passo ${"%.0f".format(jump)} px por quadro")
        if (to > from) check(peak in to..to * 1.06f) { "$name: extremo $peak" } else check(peak > to - 1) { "$name: extremo $peak" }
        check(settled in 150..limit) { "$name: levou $settled ms" }
    }

    val one = Entry(Kind.TIMER, "Teste da pílula", now() + 9 * 60000)
    val two = Entry(Kind.TIMER, "Segundo teste", now() + 12 * 60000)
    val before = app.agenda.entries()
    try {
        ui { before.forEach(agenda::remove); prefs.edit().remove("started").remove("elapsed").apply(); agenda.put(one); agenda.put(two); show(Page.HOME) }
        SystemClock.sleep(900)
        ui { desk!!.shortcuts(false) }
        SystemClock.sleep(900)
        val desk = ui { desk!! }
        check(ui { subject() } == "timer:${one.id}") { "Principal: ${ui { subject() }}" }
        val cx = ui { main().cx.x.toInt() }

        summary("Abrir com um toque", record(1100) { tap(cx, 420) }, 72f, 240f)
        check(ui { mode() } == "WINDOW")
        summary("Puxar para baixo fecha", record(1100) { drag(480, 300, 110) }.dropWhile { it.h > 235 }, 240f, 72f, limit = 1300) // With the time of the finger itself.
        check(ui { mode() } == "IDLE")
        record(1100) { drag(cx, 420, -60) }
        waitFor("Puxar para cima abre") { mode() == "WINDOW" && abs(main().h.x - 240) < 1 }
        record(900) { tap(60, 200) }
        waitFor("Tocar fora fecha") { mode() == "IDLE" && abs(main().h.x - 72) < 1 }

        val bubble = ui { (desk.field("bubbles").get(desk) as List<*>).map { it as PillShape }.first { it.content?.subject == "timer:${two.id}" }.cx.x.toInt() }
        tap(bubble, 420)
        waitFor("Tocar na bolha troca") { subject() == "timer:${two.id}" && !main().moving }

        // Closing while it still opens: from where it is, with the speed it has.
        val broken = record(900) { runOnMainSync { app.showNotice(Notice.Open("timer:${two.id}"), 9000) }; SystemClock.sleep(140); runOnMainSync { app.dismissNotice() } }
        val leap = broken.zipWithNext { a, b -> abs(b.h - a.h) / (b.at - a.at).coerceAtLeast(1) * 16.7f }.max()
        check(leap < 60) { "Interromper: salto de $leap px" }
        check(abs(broken.last().h - 72) < 1)
        report.append("\nInterromper no meio: chegou a ${broken.maxOf { it.h }.toInt()} px, maior passo ${"%.0f".format(leap)} px por quadro")

        ui { showNotice(Notice.Open("timer:${two.id}"), 9000) }
        SystemClock.sleep(900)
        tap(300, 330)
        waitFor("Tocar no fundo da janela abre os timers") { app.page == Page.TIMERS }

        // Listening, thinking and answering happen in the same desk, without drawing the screen again.
        ui { show(Page.HOME) }
        SystemClock.sleep(700)
        val same = ui { desk!! }
        ui { show(Page.LISTEN) }
        waitFor("Escutando") { mode() == "SPEECH" }
        val narrow = ui { main().w.to }
        ui { caption("coloque um timer de dez minutos para o bolo") }
        SystemClock.sleep(700)
        check(ui { main().w.x } > narrow) { "A pílula não acompanhou a fala" }
        ui { voiceStatus("Pensando…") }
        SystemClock.sleep(300)
        check(ui { main().ring } is Ring.Run)
        ui { ask("que horas são") }
        waitFor("Resposta na pílula") { mode() == "WINDOW" }
        check(ui { desk === same }) { "A tela foi redesenhada no meio da resposta" }

        // In Conversa, listening stays in Conversa.
        ui { show(Page.CHAT); chatListening = true; show(Page.CHAT) }
        ui { caption("continue") }
        check(ui { page == Page.CHAT })
        ui { chatListening = false; show(Page.HOME) }
        report.append("\nGestos, bolhas, fala e Conversa: OK")
        return "Pílula OK$report"
    } catch (failure: Throwable) {
        throw IllegalStateException("${failure.message}$report", failure)
    } finally {
        ui {
            dismissNotice()
            agenda.entries().filter { it.id == one.id || it.id == two.id }.forEach(agenda::remove)
            before.forEach(agenda::put)
        }
        SystemClock.sleep(300)
    }
}
