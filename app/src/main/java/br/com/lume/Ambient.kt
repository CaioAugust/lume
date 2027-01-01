package br.com.lume

import android.view.View
import android.view.WindowManager
import kotlin.math.roundToInt
import kotlin.math.sqrt

val MainActivity.ambientSeconds get() = prefs.getInt("ambient_delay", 60)
val MainActivity.mascotSleepSeconds get() = prefs.getInt("mascot_sleep_delay", 60)
private val MainActivity.dimLevel get() = prefs.getInt("ambient_light", 20)
val MainActivity.ambientMascot get() = prefs.getBoolean("ambient_mascot", true)
val MainActivity.ambientFacts get() = prefs.getBoolean("ambient_facts", true)
val MainActivity.backdrop get() = Backdrop.entries.getOrElse(prefs.getInt("ambient_back", Backdrop.GLOW.ordinal)) { Backdrop.GLOW }
/** From ten at night to six in the morning the screen gets darker, with the same look. */
fun nightHour(hour: Int) = hour >= 22 || hour < 6
val MainActivity.ambientNight get() = !ambientPreview && prefs.getBoolean("ambient_night", true) && nightHour(java.time.LocalTime.now().hour)
/** The brightness follows the light of the room. Off unless the person asks, and only where there is a sensor. */
val MainActivity.ambientAuto get() = prefs.getBoolean("ambient_auto", false) && lightSensor.exists
/** How bright it is for the same light: darker, as measured, brighter. */
val lightTastes = listOf("Mais escura" to .6f, "Normal" to 1f, "Mais clara" to 1.6f)
val MainActivity.lightTaste get() = prefs.getInt("ambient_taste", 1).coerceIn(lightTastes.indices)
/** In %, or 0 for the brightness of Android. At night the fixed one is halved; the sensor already knows it is dark. */
val MainActivity.ambientLevel: Int get() {
    val room = lightSensor.room.percent
    if (ambientAuto && room >= 0) return (room * lightTastes[lightTaste].second).roundToInt().coerceIn(3, 100)
    val fixed = if (ambientAuto && dimLevel == 0) 20 else dimLevel
    return if (fixed > 0 && ambientNight) (fixed / 2).coerceAtLeast(3) else fixed
}

fun intervalLabel(seconds: Int) = when {
    seconds == 0 -> "Desativado"
    seconds % 3600 == 0 -> (seconds / 3600).toString() + " h"
    seconds % 60 == 0 -> (seconds / 60).toString() + " min"
    else -> "$seconds s"
}

fun parseIdleTime(raw: String): Int? {
    val match = Regex("""(\d{1,5})\s*(s|seg|segundos?|m|min|minutos?|h|horas?)?""").matchEntire(raw.simple()) ?: return null
    val factor = when (match.groupValues[2].firstOrNull()) {
        'm' -> 60
        'h' -> 3600
        else -> 1
    }
    return (match.groupValues[1].toInt() * factor).takeIf { it in 5..86400 }
}

fun shouldMascotSleep(page: Page, ambientEnabled: Boolean, delaySeconds: Int, idleMs: Long, active: Boolean): Boolean =
    delaySeconds > 0 && !active && idleMs >= delaySeconds * 1000L &&
        (page == Page.AMBIENT || page == Page.HOME && !ambientEnabled)

fun MainActivity.bindMascotSleep(face: Eyes, letters: View) {
    face.tag = "restingMascot"
    letters.tag = "sleepLetters"
    // Awake until told otherwise: a ringing alarm builds this screen without ever asking.
    letters.visibility = View.INVISIBLE
    updateMascotSleep()
}

fun MainActivity.showMascotSleep(sleeping: Boolean) {
    root.findViewWithTag<Eyes>("restingMascot")?.let {
        val woke = it.sleeping && !sleeping
        it.sleeping = sleeping
        if (woke && !it.listening) it.gesture(Gesture.STRETCH)
    }
    root.findViewWithTag<View>("sleepLetters")?.visibility = if (sleeping) View.VISIBLE else View.INVISIBLE
}

fun MainActivity.previewAmbient() { ambientPreview = true; show(Page.AMBIENT) }

// Keep the clock readable on ROMs that clamp or ignore the window backlight.
fun ambientShade(percent: Int): Int = if (percent <= 0) 0 else
    (255 * (1 - sqrt(percent.coerceAtMost(100) / 100.0))).roundToInt()

fun MainActivity.applyAmbientLight(active: Boolean) {
    lightSensor.follow(active && ambientAuto)
    val level = if (active) ambientLevel else 0
    val desired = if (level > 0) level / 100f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    if (window.attributes.screenBrightness == desired) return
    window.attributes = WindowManager.LayoutParams().apply {
        copyFrom(window.attributes)
        screenBrightness = desired
    }
}

// Independent of the renderer so both the original eyes and WebView bots keep sleeping.
class SleepLetters(context: android.content.Context) : View(context) {
    private val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        color = accent
    }
    override fun onDraw(canvas: android.graphics.Canvas) {
        val animate = android.animation.ValueAnimator.areAnimatorsEnabled()
        val time = if (animate) android.os.SystemClock.uptimeMillis() % 4200 / 4200f else .2f
        for (i in 0..2) {
            val phase = (time+i/3f)%1f
            ink.alpha = (210f*kotlin.math.sin(phase*Math.PI)).toInt().coerceIn(0,210)
            ink.textSize = 16f+15f*phase
            val x = 8f+61f*phase+7f*kotlin.math.sin(phase*7f)
            val y = height-5f-phase*(height-33f)
            canvas.drawText("Z",x,y,ink)
        }
        if (animate) postInvalidateDelayed(80)
    }
}
