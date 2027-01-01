package br.com.lume

import android.content.Intent
import android.os.SystemClock
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

// The service gets a deterministic PCM source. The host microphone stays off.
fun ScreenTest.serviceTest() {
    val input = LinkedBlockingQueue<ByteArray>()
    val real = microphone
    val activity = startActivitySync(Intent(targetContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
    check(activity.agenda.entries().isEmpty() && !activity.wakeEnabled && activity.hasMic())
    val speak = activity.prefs.getBoolean("speak", true)
    val calls = java.util.concurrent.atomic.AtomicInteger()
    activity.consult = { _, _, _, _ -> calls.incrementAndGet(); "unexpected" }
    microphone = {
        object : PcmInput {
            override fun read(frame: ByteArray) {
                val data = input.poll(20, TimeUnit.MILLISECONDS)
                if (data == null) frame.fill(0) else {
                    data.copyInto(frame)
                    SystemClock.sleep(20) // the pace of a real microphone: the capture measures pauses by the clock
                }
            }
            override fun close() = Unit
        }
    }
    fun feed(vararg names: String) {
        val spoken = names.map { name -> context.assets.open("$name.pcm").use { it.readBytes() } }
        val pcm = spoken.fold(ByteArray(60 * FRAME)) { all, next -> all + next + ByteArray(15 * FRAME) } + ByteArray(45 * FRAME)
        for (i in 0..pcm.size - FRAME step FRAME) input.add(pcm.copyOfRange(i, i + FRAME))
    }
    fun await(message: String, condition: () -> Boolean) {
        repeat(210) {
            var ok = false
            runOnMainSync { ok = condition() }
            if (ok) return
            SystemClock.sleep(60)
        }
        error("$message ${activity.page} ${activity.history} ${input.size} ${activity.agenda.entries()}")
    }
    try {
        activity.prefs.edit().putBoolean("speak", false).apply()
        runOnMainSync { activity.toggleWake() }
        await("ready") { WakeService.instance?.ready == true }
        capture("standby") { activity.show(Page.HOME) }
        feed("chamada/comando")
        await("time") { activity.history.lastOrNull()?.message?.startsWith("Agora são") == true }
        runOnMainSync { activity.listen() }
        await("tap") { activity.page == Page.LISTEN }
        runOnMainSync { activity.show(Page.HOME) }
        runOnMainSync { activity.moveTaskToBack(true) }
        await("paused") { !MainActivity.visible }
        SystemClock.sleep(1200)
        feed("chamada/p00", "samples/01")
        await("background timer") { activity.agenda.entries().singleOrNull()?.kind == Kind.TIMER }
        check(calls.get() == 0)
        val manager = activity.getSystemService(android.app.NotificationManager::class.java)
        manager.activeNotifications.single { it.id == 22 }.notification.actions.first().actionIntent.send()
        await("stop") { WakeService.instance == null && !activity.wakeEnabled }
    } finally {
        runOnMainSync {
            if (activity.wakeEnabled) activity.toggleWake()
            activity.agenda.entries().forEach { activity.agenda.remove(it) }
            activity.prefs.edit().putBoolean("speak", speak).commit()
            activity.finish()
        }
        microphone = real
    }
}

/** The real foreground service and screen transition, with a synthetic call and a local question. */
fun ScreenTest.homeWakeTest(repeatWakeOnly: Boolean = false): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val activity = startActivitySync(Intent(targetContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
    val prefs = activity.prefs
    val flags = mapOf("cloudMic" to true, "speak" to true, "followUp" to true, "readLocal" to false)
        .mapValues { (key, default) -> if (prefs.contains(key)) prefs.getBoolean(key, default) else null }
    val originallyEnabled = activity.wakeEnabled
    val real = microphone
    val input = LinkedBlockingQueue<ByteArray>()
    val hiss = java.util.Random(7)
    val opens = java.util.concurrent.atomic.AtomicInteger()
    fun await(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        do {
            var matched = false
            runOnMainSync { matched = condition() }
            if (matched) return
            SystemClock.sleep(25)
        } while (SystemClock.elapsedRealtime() < deadline)
        error("$description, tela ${activity.page}")
    }

    try {
        runOnMainSync {
            val edit = prefs.edit()
            flags.keys.forEach { edit.putBoolean(it, false) }
            edit.apply()
            activity.show(Page.TRAIN)
        }
        await("Microfone livre para a fonte de teste") { WakeService.instance?.usingMic != true }
        microphone = {
            opens.incrementAndGet()
            object : PcmInput {
                override fun read(frame: ByteArray) {
                    val data = input.poll(20, TimeUnit.MILLISECONDS)
                    if (data == null) frame.fill(0) else {
                        data.copyInto(frame)
                        SystemClock.sleep(20)
                    }
                    // A real microphone never gives perfect silence.
                    for (j in 0 until FRAME step 2) {
                        val dry = (frame[j + 1].toInt() shl 8) or (frame[j].toInt() and 255)
                        val v = (dry + 30 * hiss.nextGaussian()).toInt().coerceIn(-32768, 32767)
                        frame[j] = v.toByte(); frame[j + 1] = (v shr 8).toByte()
                    }
                }
                override fun close() = Unit
            }
        }
        runOnMainSync { activity.enableWake() }
        // scripts/testar-chamada.sh writes these: “Ei, Lume” alone, and with “que horas são” after it.
        val fixtureName = if (repeatWakeOnly) "p00" else "comando"
        val fixture = ByteArray(60 * FRAME) + context.assets.open("chamada/$fixtureName.pcm").use { it.readBytes() } + ByteArray(45 * FRAME)
        val times = mutableListOf<String>()
        val pages = if (repeatWakeOnly) List(3) { Page.HOME } else listOf(Page.HOME, Page.AMBIENT)
        for ((turn, page) in pages.withIndex()) {
            if (turn == 0 || !repeatWakeOnly) runOnMainSync { activity.show(page) }
            await("Escuta pronta em $page") { WakeService.instance?.ready == true && opens.get() > 0 }
            SystemClock.sleep(if (repeatWakeOnly && turn > 0) 220 else 1100)
            val before = activity.history.size
            val start = SystemClock.elapsedRealtime()
            for (i in 0..fixture.size-FRAME step FRAME) input.add(fixture.copyOfRange(i, i+FRAME))
            await("Entrada na conversa a partir de $page na tentativa ${turn+1}") { activity.page == Page.LISTEN }
            if (repeatWakeOnly) {
                val woke = SystemClock.elapsedRealtime()
                await("Volta à Home após esperar o comando") { activity.page == Page.HOME }
                check(SystemClock.elapsedRealtime()-woke < 4000) { "Espera de voz sem comando durou demais" }
                check(opens.get() == 1) { "Microfone foi reaberto entre as chamadas" }
            } else {
                await("Resposta local a partir de $page") {
                    activity.history.size > before && activity.history.last().message.startsWith("Agora são")
                }
            }
            times.add("$page " + (SystemClock.elapsedRealtime()-start) + " ms desde o início do áudio")
            input.clear()
        }
        return times.joinToString("\n")
    } finally {
        runOnMainSync {
            activity.show(Page.TRAIN)
            val edit = prefs.edit()
            flags.forEach { (key, value) ->
                if (value == null) edit.remove(key) else edit.putBoolean(key,value)
            }
            edit.commit()
            if (!originallyEnabled && activity.wakeEnabled) activity.toggleWake()
        }
        microphone = real
        runOnMainSync { activity.show(Page.HOME) }
    }
}
