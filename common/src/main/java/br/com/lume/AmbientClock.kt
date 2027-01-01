package br.com.lume

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.min

/** [LIVE] clocks move all the time, [ART] are drawings and [BASIC] are just the time. */
enum class ClockGroup(val title: String) { LIVE("Animados"), ART("Arte"), BASIC("Essenciais") }

// Ordinals are persisted on the Lume Device and sent to Companion. Append new styles only.
/** [pace]: milliseconds between two drawings while nothing changes. 0 only draws when the minute turns, and 1000
 *  moves once a second. */
enum class ClockFace(val title: String, val group: ClockGroup = ClockGroup.BASIC, val pace: Int = 0) {
    CLASSIC("Clássico"), FLIP("Blocos"), DIAL("Analógico", pace = 1000), LED("Segmentos"),
    DOTS("Matriz"), RINGS("Órbitas"), OUTLINE("Contorno"), SERIF("Serifado"),
    SATURN("Saturno", ClockGroup.ART), AURORA("Aurora", ClockGroup.ART), MOSAIC("Mosaico", ClockGroup.ART),
    SUNSET("Horizonte", ClockGroup.ART), PRISM("Prisma", ClockGroup.ART), ECLIPSE("Eclipse", ClockGroup.ART),
    ROLL("Rolagem", ClockGroup.LIVE), LIQUID("Líquido", ClockGroup.LIVE, 50), PARTICLES("Partículas", ClockGroup.LIVE, 66),
    FLUID("Fluido", ClockGroup.LIVE, 66), PERIMETER("Perímetro", ClockGroup.LIVE, 1000), LAYERS("Camadas", ClockGroup.LIVE, 80),
    WORDS("Por extenso", ClockGroup.LIVE), DAY("Céu do dia", ClockGroup.LIVE, 100);
    val art get() = group == ClockGroup.ART
}

/** One renderer for the live clock, the gallery and the small previews. Only a [live] clock moves. */
class AmbientClock(context: Context, private val style: ClockFace, private val live: Boolean = false) : View(context) {
    private val primary = 0xffe2e3e8.toInt()
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(resources.getFont(br.com.lume.common.R.font.manrope), 730, false)
        textAlign = Paint.Align.CENTER
        strokeCap = Paint.Cap.ROUND
    }
    private val digits = arrayOf("0e11111111110e","040c040404040e","0e11010204081f","1e01010e01011e",
        "02060a121f0202","1f10101e01011e","0e10101e11110e","1f010204080808","0e11110e11110e","0e11110f01010e")
        .map { glyph -> glyph.chunked(2).map { it.toInt(16) } }
    private val masks = intArrayOf(0x3f,0x06,0x5b,0x4f,0x66,0x6d,0x7d,0x07,0x7f,0x6f)
    private val bars = floatArrayOf(10f,0f,81f,0f, 91f,10f,91f,78f, 91f,99f,91f,167f,
        10f,177f,81f,177f, 0f,99f,0f,167f, 0f,10f,0f,78f, 10f,88f,81f,88f)
    private var time = ""
    private var hour = ""
    private var minute = ""
    private var before = ""
    private var changed = 0L
    private var seconds = 38f
    private val artwork = if (style.art) ClockArt(style, ink.typeface) else null
    private val moving = if (style.group == ClockGroup.LIVE) LiveClock(style, resources.getFont(br.com.lume.common.R.font.manrope)) else null
    // A small device draws these slow movements fewer times.
    private val pace = if (smallDevice && style.pace in 1..99) min(100, style.pace * 3 / 2) else style.pace
    private val animated get() = live && android.animation.ValueAnimator.areAnimatorsEnabled()
    private val formatter = java.time.format.DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.ROOT)
    fun update(at: java.time.LocalTime = java.time.LocalTime.now()) {
        val next = at.format(formatter)
        if (time == next) return
        contentDescription = next
        val turn = animated && time.isNotEmpty() && isLaidOut
        before = if (turn) time else next
        if (!turn || moving != null || style == ClockFace.FLIP || style == ClockFace.DIAL) {
            if (turn) changed = android.os.SystemClock.uptimeMillis()
            return set(next)
        }
        // The other clocks leave upwards and come back with the new minute.
        animate().alpha(0f).translationY(-height * .05f).setDuration(220).withEndAction {
            set(next)
            translationY = height * .06f
            animate().alpha(1f).translationY(0f).setDuration(360).withEndAction(null).start()
        }.start()
    }
    private fun set(next: String) {
        time = next
        hour = time.take(2)
        minute = time.takeLast(2)
        invalidate()
    }
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) invalidate()
    }
    init { update() }
    override fun onDraw(c: Canvas) {
        val dial = style == ClockFace.DIAL
        val ratio = if (dial) min(width,height)/268f else min(width/700f,height/250f)
        c.translate(width/2f, height/2f)
        c.scale(ratio, ratio)
        ink.color = primary
        ink.style = Paint.Style.FILL
        val t = android.os.SystemClock.uptimeMillis()
        val change = if (animated && changed > 0) ((t - changed) / TURN).coerceAtMost(1f) else 1f
        if (animated) {
            seconds = System.currentTimeMillis() % 60000 / 1000f
            val beat = System.currentTimeMillis() % 1000
            val next = if (change < 1f) 16L else if (style.pace == 1000) if (beat < 340) 25L else 1001 - beat else pace.toLong()
            if (next > 0 && isShown) if (next <= 16) postInvalidateOnAnimation() else postInvalidateDelayed(next)
        }
        when (style) {
            ClockFace.ROLL, ClockFace.LIQUID, ClockFace.PARTICLES, ClockFace.FLUID, ClockFace.PERIMETER, ClockFace.LAYERS,
            ClockFace.WORDS, ClockFace.DAY -> requireNotNull(moving).draw(c, Moment(time, before, change, seconds, if (animated) t else 4000))
            ClockFace.SATURN, ClockFace.AURORA, ClockFace.MOSAIC, ClockFace.SUNSET,
            ClockFace.PRISM, ClockFace.ECLIPSE -> requireNotNull(artwork).draw(c, time)
            ClockFace.CLASSIC -> {
                ink.textSize = 186f
                ink.letterSpacing = -.032f
                c.drawText(time, 0f, 65f, ink)
            }
            ClockFace.DOTS -> {
                ink.color = accent
                for (i in time.indices) {
                    if (i == 2) {
                        c.drawCircle(0f,-30f,11f,ink)
                        c.drawCircle(0f,30f,11f,ink)
                        continue
                    }
                    val rows = digits[time[i]-'0']
                    val cx = 161f*(i-2) + if (i<2) 54f else -54f
                    for (r in 0..6) for (j in 0..4) {
                        if (rows[r] and (16 shr j) != 0) c.drawCircle(cx+(j-2)*26f,(r-3)*26f,10.5f,ink)
                    }
                }
            }
            ClockFace.RINGS -> {
                for (side in -1..1 step 2) {
                    val x = side*136f
                    val progress = if (side < 0) (hour.toInt()%12+minute.toInt()/60f)/12f else minute.toInt()/60f
                    ink.style = Paint.Style.STROKE
                    ink.strokeWidth = 9f
                    ink.color = 0xff24252a.toInt()
                    c.drawCircle(x,0f,111f,ink)
                    ink.color = if (side < 0) primary else accent
                    c.drawArc(x-111f,-111f,x+111f,111f,-90f,360f*progress,false,ink)
                    ink.style = Paint.Style.FILL
                    ink.textSize = 104f
                    c.drawText(if (side < 0) hour else minute,x,37f,ink)
                }
            }
            ClockFace.OUTLINE -> {
                ink.textSize = 212f
                ink.letterSpacing = -.05f
                val left = -ink.measureText(hour)-21f
                c.drawText(hour,left+ink.measureText(hour)/2,75f,ink)
                ink.color = accent
                c.drawCircle(0f,38f,8f,ink)
                c.drawCircle(0f,-38f,8f,ink)
                ink.strokeWidth = 4f
                ink.style = Paint.Style.STROKE
                c.drawText(minute,21f+ink.measureText(minute)/2,75f,ink)
            }
            ClockFace.SERIF -> {
                ink.typeface = Typeface.SERIF
                ink.textSize = 202f
                c.drawText(time,0f,60f,ink)
                ink.strokeWidth = 4f
                ink.color = accent
                c.drawLine(-48f,99f,48f,99f,ink)
            }
            ClockFace.FLIP -> {
                ink.textSize = 164f
                for (side in -1..1 step 2) {
                    val x = 150f*side
                    val new = if (side < 0) hour else minute
                    val old = if (side < 0) before.take(2) else before.takeLast(2)
                    // A half of the card, [open] from 1, flat, to 0, seen from its edge.
                    fun half(text: String, top: Boolean, open: Float) {
                        c.save()
                        c.scale(1f, open, x, 0f)
                        c.clipRect(x-142, if (top) -112f else 0f, x+142, if (top) 0f else 112f)
                        ink.color = 0xff191a1e.toInt()
                        c.drawRoundRect(x-141,-111f,x+141,111f,29f,29f,ink)
                        ink.color = if (side < 0) primary else accent
                        c.drawText(text,x,58f,ink)
                        if (open < 1f) {
                            ink.color = Color.argb((130 * (1 - open)).toInt(), 0, 0, 0)
                            c.drawRect(x-141,-111f,x+141,111f,ink)
                        }
                        c.restore()
                    }
                    val fall = if (old == new) 1f else change
                    half(new, true, 1f)
                    half(if (fall < 1f) old else new, false, 1f)
                    if (fall < .5f) half(old, true, kotlin.math.cos(fall * Math.PI).toFloat().coerceAtLeast(.01f))
                    else if (fall < 1f) half(new, false, (-kotlin.math.cos(fall * Math.PI)).toFloat().coerceAtLeast(.01f))
                    ink.color = Color.BLACK
                    c.drawRect(x-142,-1f,x+142,3f,ink)
                }
            }
            ClockFace.DIAL -> {
                for (i in 0 until 60) {
                    val major = i%5 == 0
                    ink.color = if (major) primary else 0xff595962.toInt()
                    ink.strokeWidth = if (major) 6f else 2f
                    c.drawLine(0f,-126f,0f,if (major) -110f else -121f,ink)
                    c.rotate(6f)
                }
                fun hand(deg: Float, length: Float, weight: Float, color: Int) {
                    c.save()
                    c.rotate(deg)
                    ink.strokeWidth = weight
                    ink.color = color
                    c.drawLine(0f, 7f,0f,-length,ink)
                    c.restore()
                }
                hand(hour.toInt()*30f + minute.toInt()*.5f, 62f, 12f, primary)
                val turn = if (change < 1f) settle(change * 1.6f) - 1 else 0f
                hand((minute.toInt() + turn)*6f, 96f, 7f, accent)
                if (animated) {
                    val whole = kotlin.math.floor(seconds)
                    hand((whole - 1 + settle((seconds - whole) * 3))*6f, 106f, 2.5f, 0xffa9abb8.toInt())
                }
                c.drawCircle(0f,0f,10f,ink)
                ink.color = Color.BLACK
                c.drawCircle(0f,0f,4f,ink)
            }
            ClockFace.LED -> {
                ink.strokeWidth = 13f
                ink.color = accent
                c.drawCircle(0f,-37f,10f,ink)
                c.drawCircle(0f,37f,10f,ink)
                for (i in time.indices) {
                    if (i == 2) continue
                    val mask = masks[time[i]-'0']
                    c.save()
                    c.translate(123f*(i-2) - 45f + if (i < 2) 26f else -26f, -88f)
                    for (k in 0..6) {
                        if ((mask and (1 shl k)) == 0) continue
                        val p = k*4
                        c.drawLine(bars[p],bars[p+1],bars[p+2],bars[p+3],ink)
                    }
                    c.restore()
                }
            }
        }
    }
    private companion object { const val TURN = 1150f }
}
