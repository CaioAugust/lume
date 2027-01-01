package br.com.lume

import android.os.SystemClock
import android.view.View
import java.time.LocalDate

/** Today's date on the home screen, every other one from the settings, and the songs the person liked. */
fun ScreenTest.festiveTest(): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val saved = app.prefs.all
    val report = StringBuilder()
    fun view(tag: String) = app.root.findViewWithTag<View>(tag)
    try {
        runOnMainSync {
            app.prefs.edit().putBoolean("festive", true).remove("festive_country").putInt("ambient_delay", 0).putInt("mascot_sleep_delay", 0).commit()
            Festive.asked = null
            app.show(Page.MENU); app.show(Page.HOME)
        }
        SystemClock.sleep(900)
        check(deviceCountry("America/Sao_Paulo") == "BR" && deviceCountry("Asia/Tokyo") == "JP" && deviceCountry("Europe/Lisbon") == "PT") { "O fuso não deu o país" }
        val today = holidayOn(LocalDate.now(), deviceCountry())
        runOnMainSync {
            check((view("festive").visibility == View.VISIBLE) == (today != null)) { "O tema de hoje não apareceu" }
            check((view("greeting") as android.widget.TextView).text.toString() == today?.greeting.orEmpty())
        }
        report.append("hoje: ${today?.greeting}, ")
        capture("festa-00-hoje") {}
        // With a song, the waves in the colours of the cover go behind the ornament.
        fun song(value: Playback?) = PlayerPanel::class.java.getDeclaredField("playback").apply { isAccessible = true }.set(app.player, value)
        val sound = app.player.sound
        app.player.sound = { bars -> for (i in bars.indices) bars[i] = .15f + .5f * kotlin.math.abs(kotlin.math.sin(i * .5f + SystemClock.uptimeMillis() / 200f)); bars.size }
        runOnMainSync { song(Playback(MusicTrack("um", "Noite Feliz", "Coral", "", 301_000), true, 96_000, true, true, true)); app.desk!!.musicChanged(); app.desk!!.shortcuts(false) }
        SystemClock.sleep(1500)
        capture("festa-00-musica") {}
        app.player.sound = sound
        runOnMainSync { song(null); app.show(Page.MENU); app.show(Page.HOME) }
        SystemClock.sleep(300)
        // The pill takes the screen, and gives it back.
        runOnMainSync { app.askWeather(spoken = false) }
        SystemClock.sleep(900)
        runOnMainSync { check(view("festive").visibility != View.VISIBLE) { "O enfeite ficou atrás da janela" } }
        runOnMainSync { app.dismissNotice() }
        val dates = festiveCalendar(LocalDate.now(), "BR")
        dates.forEachIndexed { i, day ->
            runOnMainSync { Festive.preview(day); app.show(Page.MENU); app.show(Page.HOME) }
            SystemClock.sleep(700)
            capture("festa-%02d-${day.theme.name.lowercase()}".format(i + 1)) {}
        }
        report.append("${dates.size} temas, ")
        runOnMainSync { Festive.asked = null; app.openSettings(Topic.LOOK); app.settingsScroll = 330; app.show(Page.SETTINGS) }
        SystemClock.sleep(400)
        capture("festaz-ajustes") {}
        runOnMainSync { app.show(Page.HOME); app.ask("toque minhas músicas curtidas") }
        SystemClock.sleep(900)
        report.append("curtidas: ${(app.notice as? Notice.Message)?.text ?: app.notice}")
        capture("festaz-curtidas") {}
    } finally {
        runOnMainSync {
            Festive.asked = null
            val edit = app.prefs.edit().clear()
            for ((k, v) in saved) when (v) { is Boolean -> edit.putBoolean(k, v); is Int -> edit.putInt(k, v); is Long -> edit.putLong(k, v); is Float -> edit.putFloat(k, v); is String -> edit.putString(k, v); is Set<*> -> edit.putStringSet(k, v.map { it.toString() }.toSet()) }
            edit.commit(); app.show(Page.HOME)
        }
    }
    return report.toString()
}

/** Five seconds of the home screen on every date, as a film and as a picture, for the page that shows them all. */
fun ScreenTest.festiveFilms(from: Int, to: Int): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val dates = festiveCalendar(LocalDate.now())
    val delays = listOf("ambient_delay", "mascot_sleep_delay").associateWith { if (app.prefs.contains(it)) app.prefs.getInt(it, 0) else null }
    try {
        runOnMainSync { app.prefs.edit().putInt("ambient_delay", 0).putInt("mascot_sleep_delay", 0).commit() }
        for ((n, day) in dates.withIndex()) if (n in from..to) {
            runOnMainSync { Festive.preview(day); app.show(Page.MENU); app.show(Page.HOME); app.desk!!.shortcuts(false) }
            SystemClock.sleep(700)
            val name = "filme-%02d-${day.theme.name.lowercase()}".format(n)
            uiAutomation.executeShellCommand("screenrecord --time-limit 5 --bit-rate 800000 /sdcard/$name.mp4").use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
            capture(name) {}
        }
        java.io.File(targetContext.cacheDir, "filmes.txt").writeText(dates.withIndex().joinToString("\n") { (n, d) -> listOf(n, d.theme.name.lowercase(), d.name, d.greeting, d.from, d.to, "%06X".format(d.theme.tint)).joinToString("|") })
    } finally {
        runOnMainSync {
            Festive.asked = null
            app.prefs.edit().apply { for ((k, v) in delays) if (v == null) remove(k) else putInt(k, v) }.commit()
            app.show(Page.MENU); app.show(Page.HOME)
        }
    }
    return "filmes $from a $to de ${dates.size}"
}
