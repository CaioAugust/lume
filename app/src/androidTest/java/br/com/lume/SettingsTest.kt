package br.com.lume

import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView

internal fun View.each(visit: (View) -> Unit) {
    visit(this)
    (this as? ViewGroup)?.let { group -> (0 until group.childCount).forEach { group.getChildAt(it).each(visit) } }
}
private fun MainActivity.tap(name: String) {
    var target = root.locate(name) ?: error("Sem “$name” em $page $settingsTopic")
    while (!target.hasOnClickListeners()) target = target.parent as? View ?: error("“$name” não se toca")
    target.performClick()
}
private fun MainActivity.scroller(): ScrollView {
    var found: ScrollView? = null
    root.each { if (it is ScrollView) found = it }
    return requireNotNull(found) { "Sem lista em $settingsTopic" }
}

/** Every topic of Ajustes: opens it, uses each control, and looks for text that does not fit. */
fun ScreenTest.settingsTest(): String {
    check(Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val saved = app.prefs.all
    val audio = app.getSystemService(AudioManager::class.java)
    val volumes = listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_ALARM).associateWith { audio.getStreamVolume(it) }
    val report = mutableListOf<String>()
    fun ui(block: MainActivity.() -> Unit) {
        var failure: Throwable? = null
        runOnMainSync { runCatching { app.block() }.onFailure { failure = it } }
        failure?.let { throw it }
        waitForIdleSync()
    }
    fun whole(where: String) = ui {
        root.each { view ->
            val layout = (view as? TextView)?.layout ?: return@each
            if (view.isShown && layout.lineCount > 0 && layout.getEllipsisCount(layout.lineCount - 1) > 0) report += "$where corta “${view.text}”"
        }
    }
    /** Photographs a topic from top to bottom. */
    fun walk(name: String, topic: Topic) {
        capture("ajustes-$name-1") { app.openSettings(topic) }
        whole(name)
        var part = 2
        while (true) {
            var more = false
            ui { scroller().let { more = it.canScrollVertically(1); it.scrollBy(0, 330) } }
            if (!more) break
            capture("ajustes-$name-${part++}") {}
        }
    }
    try {
        ui {
            prefs.edit().putInt("mascot", bots.indexOfFirst { it.id == "bunny" }).putInt("ambient_delay", 60).putInt("clockFace", ClockFace.PARTICLES.ordinal)
                .putInt("ambient_back", Backdrop.GLOW.ordinal).putInt("mascot_sleep_delay", 60).putBoolean("speak", true).putBoolean("readLocal", false)
                .putBoolean("cloudMic", true).putInt("sensitivity", 1).putBoolean("ambient_facts", true).putBoolean("ambient_mascot", true).putBoolean("ambient_night", true).putBoolean("ambient_auto", false).putInt("ambient_taste", 1).putBoolean("followUp", true).putInt("voiceFocus", 1).commit()
            vault.set("local-test")
        }
        capture("ajustes-0-inicio") { app.openSettings() }
        whole("início")
        ui { check(root.locate("Falta a chave do Gemini") == null) }
        Topic.entries.forEach { walk("${it.ordinal + 1}-${it.name.lowercase()}", it) }

        // Each control changes what it says it does.
        fun flips(topic: Topic, title: String, read: MainActivity.() -> Boolean) = ui {
            openSettings(topic)
            val before = read()
            fun name(on: Boolean) = "$title, " + if (on) "ligado" else "desligado"
            tap(name(before)); check(read() != before) { "$title não mudou" }
            tap(name(!before)); check(read() == before) { "$title não voltou" }
        }
        flips(Topic.CALL, "Conversa contínua") { prefs.getBoolean("followUp", true) }
        flips(Topic.REST, "Tela sempre ativa") { ambientSeconds > 0 }
        flips(Topic.REST, "Mascote") { ambientMascot }
        flips(Topic.REST, "Data, clima e alarme") { ambientFacts }
        flips(Topic.REST, "Modo noturno") { prefs.getBoolean("ambient_night", true) }
        flips(Topic.PRIVACY, "Guardar chamadas do dia a dia") { prefs.getBoolean(CallSamples.KEY, false) }
        ui {
            openSettings(Topic.CALL)
            tap("Alta"); check(prefs.getInt("sensitivity", 1) == 2)
            tap("Forte"); check(prefs.getInt("voiceFocus", 1) == 2)
            openSettings(Topic.SOUND)
            tap("Tudo"); check(speech.readLocal && prefs.getBoolean("speak", false))
            tap("Nada"); check(!speech.readLocal && !prefs.getBoolean("speak", true))
            tap("Respostas"); check(!speech.readLocal && prefs.getBoolean("speak", false))
            openSettings(Topic.REST)
            tap("Céu"); check(backdrop == Backdrop.SKY)
            tap("40%"); check(prefs.getInt("ambient_light", 20) == 40)
            // The fixed brightness gives its place to the taste, and comes back as it was.
            tap("Brilho automático, desligado"); check(ambientAuto && root.locate("40%") == null)
            tap("Mais clara"); check(lightTaste == 2)
        }
        capture("ajustes-4-rest-auto") {}
        ui {
            tap("Normal"); check(lightTaste == 1)
            tap("Brilho automático, ligado"); check(!ambientAuto && root.locate("40%") != null && prefs.getInt("ambient_light", 20) == 40)
            openSettings(Topic.PRIVACY)
            tap("No aparelho"); check(!prefs.getBoolean("cloudMic", true))
            // The time it had comes back when the clock is turned on again.
            prefs.edit().putInt("ambient_delay", 300).commit()
            openSettings(Topic.REST)
            tap("Tela sempre ativa, ligado"); check(ambientSeconds == 0 && root.locate("Ver prévia") == null)
        }
        capture("ajustes-4-rest-desligada") {}
        ui { tap("Tela sempre ativa, desligado"); check(ambientSeconds == 300) }

        // Dragging a volume moves only that volume.
        for ((title, stream) in listOf("Música e voz" to AudioManager.STREAM_MUSIC, "Alarmes e timers" to AudioManager.STREAM_ALARM)) ui {
            openSettings(Topic.SOUND)
            var slider: Slider? = null
            root.each { if (it is Slider && it.contentDescription == "Volume, $title") slider = it }
            val view = requireNotNull(slider)
            view.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(56, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 600, 56)
            val other = volumes.keys.first { it != stream }
            val rest = audio.getStreamVolume(other)
            val t = SystemClock.uptimeMillis()
            for ((type, x) in listOf(MotionEvent.ACTION_DOWN to 100f, MotionEvent.ACTION_UP to 300f)) MotionEvent.obtain(t, t + 20, type, x, 28f, 0).let { view.onTouchEvent(it); it.recycle() }
            val max = audio.getStreamMaxVolume(stream)
            check(audio.getStreamVolume(stream) in max / 2 - 1..max / 2 + 1) { "$title foi para ${audio.getStreamVolume(stream)} de $max" }
            check(audio.getStreamVolume(other) == rest) { "$title mexeu no outro volume" }
        }

        // A change keeps the place in the list.
        ui { openSettings(Topic.REST) }
        ui { scroller().scrollTo(0, 400) }
        var top = 0
        ui { top = scroller().scrollY; tap("Data, clima e alarme, ligado") }
        SystemClock.sleep(200)
        ui { check(top > 100 && scroller().scrollY == top) { "A lista foi de $top para ${scroller().scrollY}" } }

        // The way back: page, topic, first page, and where Ajustes was opened.
        fun back() { runOnMainSync { @Suppress("DEPRECATION") app.javaClass.declaredMethods.first { it.name.startsWith("navigateBack") }.apply { isAccessible = true }.invoke(app) }; waitForIdleSync() }
        fun trail(topic: Topic, open: String, page: Page) {
            ui { show(Page.HOME); openSettings(topic); tap(open); check(this.page == page) { "$open abriu ${this.page}" } }
            back(); ui { check(this.page == Page.SETTINGS && settingsTopic == topic) { "$open voltou para ${this.page} $settingsTopic" } }
            back(); ui { check(this.page == Page.SETTINGS && settingsTopic == null) }
            back(); ui { check(this.page == Page.HOME) { "Ajustes voltou para ${this.page}" } }
        }
        trail(Topic.CALL, "Treinar a chamada", Page.TRAIN)
        trail(Topic.CALL, "Testar a chamada", Page.TRAIN)
        trail(Topic.CALL, "Testar o microfone", Page.MIC)
        trail(Topic.SOUND, "Voz e tom", Page.VOICES)
        trail(Topic.SOUND, "Lembretes", Page.ALERT_SOUNDS)
        ui { check(alertSoundKind == AlertSoundKind.REMINDER) }
        trail(Topic.LOOK, "Mascote", Page.MASCOTS)
        trail(Topic.LOOK, "Cor", Page.STYLE)
        trail(Topic.REST, "Trocar relógio, " + ClockFace.PARTICLES.title, Page.CLOCKS)
        trail(Topic.DEVICE, "Lume Companion App", Page.LINK)
        ui { show(Page.HOME); show(Page.STYLE) }; back(); ui { check(page == Page.HOME) { "Aparência voltou para $page" } }
        ui { show(Page.MENU); tap("Aparência") }; back(); ui { check(page == Page.MENU) }
        ui { show(Page.MENU); tap("Ajustes"); check(page == Page.SETTINGS && settingsTopic == null) }; back(); ui { check(page == Page.MENU) }
        // What needs the person goes straight to its topic.
        ui { vault.set(""); show(Page.HOME); openSettings(); check(root.locate("Falta a chave do Gemini") != null) }
        capture("ajustes-0-sem-chave") {}
        capture("ajustes-5-privacy-sem-chave") { app.openSettings(Topic.PRIVACY) }
        whole("sem chave")
        ui { show(Page.HOME); open(Notice.Volume(50, 7, 15)); check(settingsTopic == Topic.SOUND) }

        capture("ajustes-7-voz") { app.openSettings(Topic.SOUND); app.tap("Voz e tom") }; whole("voz e tom")
        capture("ajustes-7-toques") { app.openSettings(Topic.SOUND); app.tap("Notificações") }
        capture("ajustes-7-microfone") { app.openSettings(Topic.CALL); app.tap("Testar o microfone") }; whole("microfone")
        capture("ajustes-7-tempo") { app.openSettings(Topic.REST); app.tap("Aparece depois de") }; whole("tempo")
        ui { closeForm() }
        capture("ajustes-7-dormir") { app.openSettings(Topic.LOOK); app.tap("Dormir depois de") }
        ui { closeForm() }
    } finally {
        runOnMainSync {
            app.vault.set("")
            val edit = app.prefs.edit().clear()
            for ((key, value) in saved) when (value) {
                is Int -> edit.putInt(key, value); is Boolean -> edit.putBoolean(key, value); is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value); is String -> edit.putString(key, value)
            }
            edit.commit()
            volumes.forEach { (stream, level) -> runCatching { audio.setStreamVolume(stream, level, 0) } }
            app.show(Page.HOME)
        }
    }
    return "Ajustes OK" + report.joinToString("") { "\n$it" }
}
