package br.com.lume

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Run on a disposable 960 × 480 emulator. Never uses live credentials or the microphone. */
class ScreenTest : Instrumentation() {
    private var wakeOnly = false
    private var serviceOnly = false
    private var voiceMode = ""
    private var voiceReport = ""
    private var musicOnly = false
    override fun onCreate(arguments: Bundle?) {
        wakeOnly = arguments?.getString("wake") == "true"
        serviceOnly = arguments?.getString("service") == "true"
        voiceMode = arguments?.getString("speech").orEmpty()
        musicOnly = arguments?.getString("music") == "true"
        super.onCreate(arguments)
        start()
    }
    /**
     * Android recreates the activity right after opening it when the display still has to turn to landscape.
     * The tests need the instance that stays: the same one, in front, for a second.
     */
    fun settled(): MainActivity {
        var app: MainActivity? = null
        var since = SystemClock.uptimeMillis()
        val limit = since + 15_000
        while (SystemClock.uptimeMillis() < limit) {
            var now: MainActivity? = null
            runOnMainSync { now = MainActivity.current }
            if (now !== app) { app = now; since = SystemClock.uptimeMillis() }
            else if (app != null && SystemClock.uptimeMillis() - since > 1000) return app!!
            SystemClock.sleep(50)
        }
        error("Lume não ficou na frente")
    }
    override fun startActivitySync(intent: Intent): android.app.Activity {
        super.startActivitySync(intent)
        return settled()
    }

    fun capture(name: String, render: () -> Unit) {
        runOnMainSync(render)
        // Drawn without a graphics card, a live mascot leaves no idle moment to wait for.
        val idle = CountDownLatch(1)
        waitForIdle { idle.countDown() }
        idle.await(3, java.util.concurrent.TimeUnit.SECONDS)
        SystemClock.sleep(650)
        val screen = requireNotNull(uiAutomation.takeScreenshot())
        check(screen.width == 960 && screen.height == 480)
        File(targetContext.cacheDir, "$name.png").outputStream().use {
            check(screen.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        screen.recycle()
    }
    override fun onStart() {
        val output = Bundle()
        val result = runCatching {
            if (voiceMode == "visual") { voiceReport = visualTest(); return@runCatching }
            if (voiceMode == "festive") { voiceReport = festiveTest(); return@runCatching }
            if (voiceMode.startsWith("festivefilms")) { val (a, b) = voiceMode.removePrefix("festivefilms").split("-").map { it.toInt() }; voiceReport = festiveFilms(a, b); return@runCatching }
            if (voiceMode == "agent") { voiceReport = agentTest(); return@runCatching }
            if (voiceMode == "light") { voiceReport = lightTest(); return@runCatching }
            if (voiceMode == "settings") { voiceReport = settingsTest(); return@runCatching }
            if (voiceMode == "pill") { voiceReport = pillTour(); return@runCatching }
            if (voiceMode == "briefing") { voiceReport = briefingTest(); return@runCatching }
            if (voiceMode == "devicemusic") { voiceReport = deviceMusicTest(); return@runCatching }
            if (voiceMode.startsWith("acting")) { voiceReport = actingTest(voiceMode.removePrefix("acting").ifEmpty { "0,1,2" }); return@runCatching }
            if (voiceMode == "clockmotion") { voiceReport = clockMotionTest(); return@runCatching }
            if (voiceMode.startsWith("always")) { voiceReport = alwaysTest(voiceMode.removePrefix("always").toIntOrNull()); return@runCatching }
            if (voiceMode.startsWith("homeacts")) { voiceReport = homeActsTest(voiceMode.removePrefix("homeacts").toInt()); return@runCatching }
            if (voiceMode == "chatrest") { voiceReport = chatRestTest(); return@runCatching }
            if (voiceMode == "deskaudio") { voiceReport = deskAudioTest(); return@runCatching }
            if (voiceMode == "routines") { voiceReport = routinesTest(); return@runCatching }
            if (voiceMode == "clocks") { clocksTest(); voiceReport = "Relógios OK"; return@runCatching }
            if (voiceMode == "focus") { voiceReport = focusTest(); return@runCatching }
            if (voiceMode == "mic") { voiceReport = micLevels(); return@runCatching }
            if (voiceMode == "clip") { voiceReport = clipTest(); return@runCatching }
            if (voiceMode == "room") { voiceReport = roomTest(); return@runCatching }
            if (voiceMode == "props") { propsTest(); voiceReport = "Animações OK"; return@runCatching }
            if (voiceMode == "sky") { skyTest(); voiceReport = "Clima e mascotes OK"; return@runCatching }
            if (voiceMode == "live") { voiceReport = liveTest(); return@runCatching }
            if (voiceMode == "livecaptions") { voiceReport = liveCaptionsTest(); return@runCatching }
            if (voiceMode == "localrouting") { voiceReport = localRoutingTest(); return@runCatching }
            if (voiceMode == "androidspeech") { voiceReport = androidSpeechTest(); return@runCatching }
            if (voiceMode == "liveendpoint") { voiceReport = liveEndpointTest(); return@runCatching }
            if (voiceMode == "stream") { voiceReport = streamTest(); return@runCatching }
            if (voiceMode == "dim") { voiceReport = dimTest(); return@runCatching }
            if (voiceMode == "wakeonly") { voiceReport = homeWakeTest(repeatWakeOnly = true); return@runCatching }
            if (voiceMode == "homevoice") { voiceReport = homeWakeTest(); return@runCatching }
            if (voiceMode == "call") { voiceReport = callTest(); return@runCatching }
            if (voiceMode == "online") { voiceReport = onlineTest(); return@runCatching }
            if (voiceMode == "local") { speechTest(); voiceReport = "Speech suite OK"; return@runCatching }
            if (musicOnly) { musicTests(); return@runCatching }
            if (serviceOnly) { serviceTest(); return@runCatching }
            if (wakeOnly) {
                voiceReport = callTest()
                return@runCatching
            }
            val activity = startActivitySync(Intent(targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
            check(!activity.vault.ready && activity.agenda.entries().isEmpty()) { "Use a fresh test emulator" }
            val calls = AtomicInteger()
            val done = CountDownLatch(1)
            var cloudInput = ""
            val speak = activity.prefs.getBoolean("speak", true)
            try {
                activity.prefs.edit().putBoolean("speak", false).apply()
                activity.vault.set("local-test")
                check(activity.vault.read() == "local-test")
                activity.consult = { _, prior, query, search ->
                    calls.incrementAndGet()
                    cloudInput = "$prior/$query/$search"
                    done.countDown()
                    "Resposta simulada"
                }
                capture("listen") { activity.show(Page.LISTEN) }
                check(activity.voice == null)
                capture("happy") { activity.ask("Lume, obrigado") }
                check(activity.mood == Mood.HAPPY)
                capture("love") { activity.ask("eu te amo") }
                check(activity.mood == Mood.LOVE)
                capture("sad") { activity.ask("estou triste") }
                check(activity.mood == Mood.SAD)
                SystemClock.sleep(5600)
                runOnMainSync { check(activity.mood == Mood.CALM && !activity.prefs.contains("mood")) }
                capture("clock") { activity.ask("abra o relógio") }
                check(activity.page == Page.CLOCK)
                capture("talk") {
                    activity.show(Page.HOME)
                    activity.ask("Lume, crie um timer de cinco minutos")
                }
                check(activity.mood == Mood.HAPPY)
                capture("upcoming") { activity.show(Page.HOME) }
                capture("timerlist") { activity.ask("pause o timer") }
                check(activity.agenda.entries().single().paused > 0)
                capture("reminders") {
                    activity.ask("me lembre de regar as plantas amanhã às sete")
                    activity.ask("abra os lembretes")
                }
                capture("tasks") {
                    activity.ask("tarefa Caminhar no parque")
                    activity.ask("tarefa Organizar a mesa")
                    activity.ask("tarefas")
                }
                capture("alarmlist") {
                    activity.ask("me acorde amanhã às seis e meia")
                    activity.ask("alarmes")
                }
                check(activity.agenda.entries().size == 5)
                runOnMainSync {
                    activity.show(Page.HOME)
                    activity.ask("que horas são")
                    activity.ask("alarme às vinte e cinco")
                    activity.ask("que dia é hoje")
                }
                check(calls.get() == 0 && activity.cloudHistory.isEmpty())
                runOnMainSync { activity.ask("pesquise a capital da França") }
                check(done.await(3, TimeUnit.SECONDS))
                check(calls.get() == 1 && cloudInput == "[]/pesquise a capital da França/true") { cloudInput }
                val model = OfflineVoice.model(targetContext)
                val expected = listOf(Target.EMOTION, Target.CREATE, Target.EMOTION, Target.CLOCK, Target.CREATE,
                    Target.CREATE, Target.CREATE, Target.EMOTION, Target.START, Target.SEARCH, Target.TIME, Target.CREATE, Target.CREATE)
                for (name in context.assets.list("samples").orEmpty().sorted()) {
                    val pcm = context.assets.open("samples/$name").use { it.readBytes() }
                    val text = OfflineVoice.transcribe(model, pcm)
                    val intent = route(text)
                    android.util.Log.i("LumeTest", "$name ${intent.target} $text")
                    check(intent.target == expected[name.substringBefore('.').toInt()]) { "$name $text" }
                }
            } finally {
                activity.vault.set("")
                activity.prefs.edit().putBoolean("speak", speak).apply()
                runOnMainSync {
                    activity.agenda.entries().forEach { activity.agenda.remove(it) }
                }
                // Wait for pending test preference writes before Instrumentation kills the process.
                check(activity.prefs.edit().commit())
                runOnMainSync { activity.finish() }
            }
        }
        output.putString("stream", result.exceptionOrNull()?.stackTraceToString() ?: if (voiceMode.isNotBlank()) voiceReport else if (wakeOnly) "Wake suite OK" else if (musicOnly) "Music intents OK" else if (serviceOnly) "Foreground + background + stop OK" else "960 × 480 OK, local calls 0, search calls 1")
        // Instrumentation kills the process at once: what the tests cleaned up has to be on disk first.
        runCatching { Agenda(targetContext).prefs.edit().commit() }
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, output)
    }

    // Eight seconds through the app's own microphone path: shows whether the device hears anything.
    private fun micLevels(): String {
        repeat(80) { if (WakeService.instance?.usingMic == true) Thread.sleep(50) }
        return targetContext.focusedInput().use { mic ->
            val block = ByteArray(FRAME)
            val raw = java.io.ByteArrayOutputStream()
            val levels = DoubleArray(400) { mic.read(block); raw.write(block); energy(block) }.sorted()
            File(targetContext.cacheDir, "mic.pcm").writeBytes(raw.toByteArray())
            "frames=400 zero=${levels.count { it == 0.0 }} p10=${levels[40].toInt()} p50=${levels[200].toInt()} p90=${levels[360].toInt()} max=${levels.last().toInt()}"
        }
    }
}
