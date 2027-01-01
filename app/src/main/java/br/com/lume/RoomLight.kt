package br.com.lume

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

// Lux and how bright the clock is with it, in %. By day it follows the curve that Android has for the Lume Device, whose sensor
// sits behind glass and reads 28 lux in a room at noon. In the dark it stays above it, because the veil dims it again.
private val lightCurve = listOf(0f to 6, 2f to 8, 5f to 11, 10f to 18, 20f to 35, 30f to 50, 60f to 70, 120f to 85, 300f to 95, 650f to 100)

/** The brightness of the screen that stays on, in %, for the light in the room. The eye counts light in ratios. */
fun roomPercent(measured: Float): Int {
    val lux = measured.coerceAtLeast(0f)
    val i = lightCurve.indexOfLast { it.first <= lux }
    val (low, dim) = lightCurve[i]
    val (high, bright) = lightCurve.getOrNull(i + 1) ?: return dim
    return (dim + (bright - dim) * (ln(1 + lux) - ln(1 + low)) / (ln(1 + high) - ln(1 + low))).roundToInt()
}

/**
 * Follows the light of the room, and not each shadow that passes: a change counts when it is large enough to be seen
 * and lasts, a moment to brighten and longer to darken. That also keeps the screen from answering to its own light.
 */
class RoomLight(private val brighten: Long = 1000, private val darken: Long = 4000) {
    /** In %, before the taste of the person; -1 while there is nothing to go by. */
    var percent = -1; private set
    private var lux = -1f
    private var rising = false
    private var since = 0L

    fun read(value: Float) { lux = value }
    /** Called now and then: a sensor that sees no change says nothing. True when the brightness changed. */
    fun settle(at: Long): Boolean {
        if (lux < 0) return false
        val aim = roomPercent(lux)
        if (percent < 0) { percent = aim; return true }
        if (abs(aim - percent) < maxOf(2f, percent * .18f)) { since = 0; return false }
        val up = aim > percent
        if (since == 0L || up != rising) { since = at; rising = up; return false }
        if (at - since < if (up) brighten else darken) return false
        percent = aim; since = 0
        return true
    }
}

/** Reads the light sensor only while the screen that stays on is showing and asks for it. */
class LightSensor(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_LIGHT)
    val room = RoomLight()
    val exists get() = sensor != null
    var on = false; private set

    fun follow(wanted: Boolean) {
        val next = wanted && exists
        if (next == on) return
        on = next
        if (next) manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL) else manager.unregisterListener(this)
    }
    fun settle() = on && room.settle(SystemClock.elapsedRealtime())
    override fun onSensorChanged(event: SensorEvent) { room.read(event.values[0]) }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
