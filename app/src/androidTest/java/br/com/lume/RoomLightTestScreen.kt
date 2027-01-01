package br.com.lume

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.View

/**
 * The clock follows the light sensor of the emulator, moved from outside with "sensor set light", or fed here: the
 * backlight and the veil change together, and the sensor rests when the clock leaves or the option is off.
 */
fun ScreenTest.lightTest(): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val saved = app.prefs.all
    val report = StringBuilder()
    fun window() = app.window.attributes.screenBrightness
    fun veil(): Int {
        var alpha = -1
        app.root.each { if (it.contentDescription == "Sair do repouso") (it.foreground as? ColorDrawable)?.let { v -> alpha = Color.alpha(v.color) } }
        return alpha
    }
    fun follow(lux: Float, name: String) {
        val sensor = app.lightSensor
        val before = window()
        val start = SystemClock.elapsedRealtime()
        val aim = roomPercent(lux) / 100f
        // What the emulator's own sensor says would undo it: only this reading counts.
        while (true) {
            var there = false
            runOnMainSync { sensor.room.read(lux); there = window() == aim }
            if (there) break
            check(SystemClock.elapsedRealtime() - start < 9000) { "$name: ficou em ${window()}, esperava $aim" }
            SystemClock.sleep(50)
        }
        val took = SystemClock.elapsedRealtime() - start
        val until = SystemClock.elapsedRealtime() + 1300
        while (SystemClock.elapsedRealtime() < until) { runOnMainSync { sensor.room.read(lux) }; SystemClock.sleep(50) }
        runOnMainSync { check(veil() == ambientShade(app.ambientLevel)) { "$name: véu ${veil()}, esperava ${ambientShade(app.ambientLevel)}" } }
        capture("luz-$name") {}
        report.append("$name %.0f%% → %.0f%% em %.1f s, ".format(before * 100, aim * 100, took / 1000f))
    }
    try {
        runOnMainSync {
            check(app.lightSensor.exists) { "Emulador sem sensor de luz" }
            app.prefs.edit().putBoolean("ambient_auto", true).putInt("ambient_taste", 1).putInt("ambient_light", 20).putInt("ambient_delay", 600)
                .putInt("mascot_sleep_delay", 0).putBoolean("ambient_night", false).putInt("clockFace", 0).commit()
            check(!app.lightSensor.on) { "Leu o sensor fora do repouso" }
            app.show(Page.AMBIENT)
            check(app.lightSensor.on)
        }
        // The first reading comes from the sensor itself.
        val end = SystemClock.elapsedRealtime() + 4000
        while (app.lightSensor.room.percent < 0) { check(SystemClock.elapsedRealtime() < end) { "O sensor não respondeu" }; SystemClock.sleep(100) }
        report.append("sensor respondeu ${app.lightSensor.room.percent}%, ")
        follow(60f, "sala"); follow(1f, "escuro"); follow(300f, "janela")
        runOnMainSync {
            app.prefs.edit().putInt("ambient_taste", 0).commit()
            check(app.ambientLevel == (.6f * app.lightSensor.room.percent).toInt()) { "Intensidade: ${app.ambientLevel}" }
            app.show(Page.HOME)
            check(!app.lightSensor.on && window() == -1f) { "Continuou lendo no início" }
            app.prefs.edit().putBoolean("ambient_auto", false).commit()
            app.show(Page.AMBIENT)
            check(!app.lightSensor.on && window() == .2f) { "O brilho fixo não voltou: ${window()}" }
        }
        return "Brilho automático OK: ${report}sensor parado fora do repouso"
    } finally {
        runOnMainSync {
            val edit = app.prefs.edit()
            for (key in listOf("ambient_auto", "ambient_taste", "ambient_light", "ambient_delay", "mascot_sleep_delay", "ambient_night", "clockFace"))
                when (val v = saved[key]) { is Int -> edit.putInt(key, v); is Boolean -> edit.putBoolean(key, v); else -> edit.remove(key) }
            edit.commit(); app.show(Page.HOME)
        }
    }
}
