package br.com.lume

import android.content.Intent
import android.os.SystemClock

fun ScreenTest.androidSpeechTest(): String {
    fun shell(command: String) = uiAutomation.executeShellCommand(command).let {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().readText().trim()
    }
    val original = shell("settings get secure voice_recognition_service")
    val app = startActivitySync(Intent(targetContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
    check(!app.vault.ready) { "Use a fresh test emulator" }
    fun until(what: String, ms: Long, done: () -> Boolean) {
        val limit = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < limit) { if (done()) return; SystemClock.sleep(50) }
        error(what)
    }
    fun ask() {
        until("O microfone não voltou à chamada", 15_000) { WakeService.instance?.let { it.ready && it.usingMic } == true }
        runOnMainSync { app.show(Page.HOME); app.history.clear(); app.listen() }
    }
    try {
        runOnMainSync { app.prefs.edit().putBoolean("trainingShown", true).putBoolean("tourShown", true).remove("welcome").apply(); app.show(Page.HOME) }
        shell("settings put secure voice_recognition_service br.com.lume.test/br.com.lume.FakeRecognizer")
        shell("settings put global lume_fake_speech ok")
        repeat(2) {
            ask()
            until("O pedido não chegou", 5000) { app.history.any { turn -> turn.user && turn.message == "que horas são agora" } }
        }
        shell("settings put global lume_fake_speech quiet")
        ask()
        until("O silêncio não encerrou a escuta", 5000) { app.page != Page.LISTEN }
        check(app.history.none { it.user })
        check(AndroidSpeech.available(app)) { "O silêncio não é uma falha" }
        shell("settings put global lume_fake_speech fail")
        ask()
        until("A falha não foi percebida", 4000) { !AndroidSpeech.available(app) }
        SystemClock.sleep(700)
        check(app.page == Page.LISTEN) { "O Lume não continuou ouvindo sozinho" }
        runOnMainSync { WakeService.instance?.cancel(); app.show(Page.HOME) }
        until("O microfone não voltou depois da falha", 15_000) { WakeService.instance?.usingMic == true }
        var bytes = 0
        val voice = runCatching { AndroidVoice.speak(app, "Agora são duas horas.") { bytes += it.size } }.fold({ "voz do Android com ${bytes / 48} ms" }, { "sem voz: ${it.message}" })
        return "Pedido pelo Android, silêncio e falha com volta ao aparelho. Google presente: ${voice}"
    } finally {
        shell(if (original == "null") "settings delete secure voice_recognition_service" else "settings put secure voice_recognition_service $original")
        shell("settings delete global lume_fake_speech")
    }
}
