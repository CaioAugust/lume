package br.com.lume

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.*
import kotlin.random.Random

/**
 * Lume's arrival: it flies across the screen with its body, stops in the middle, and its eyes leap out of the body,
 * which comes apart in light. It ends with the eyes exactly where [Eyes] draws them on the Tour, 516 wide at the top.
 */
class Flight(context: Context, private val color: Int, private val done: () -> Unit) : View(context) {
    private companion object {
        const val FLY = 3500f
        const val HOVER = 3950f
        const val LEAP = 4400f
        const val BURST = 4860f
        const val END = 6250f
        const val MIDDLE = 480f
        const val REST = 236f
    }
    private class Bit(val x: Float, val y: Float, val angle: Float, val speed: Float, val size: Float, val tint: Int, val star: Boolean, val spin: Float)

    private var t = 0f
    private var motion: ValueAnimator? = null
    private val palette = Palette(color)
    private val tints = intArrayOf(color, 0xffffffff.toInt(), 0xff9fc4ff.toInt(), 0xffffb3dc.toInt(), color)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val clear = color and 0xffffff
    private val glow = Paint().apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(clear or 0x78000000, clear or 0x26000000, clear), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
    }
    private val shine = LinearGradient(0f, -76f, 0f, 76f, mix(color, -1, .5f), color, Shader.TileMode.CLAMP)
    private val star = Path().apply {
        moveTo(0f, -1f); quadTo(.12f, -.12f, 1f, 0f); quadTo(.12f, .12f, 0f, 1f); quadTo(-.12f, .12f, -1f, 0f); quadTo(-.12f, -.12f, 0f, -1f); close()
    }
    private val route = PathMeasure(Path().apply {
        moveTo(-140f, 430f)
        cubicTo(120f, 400f, 250f, 40f, 520f, 80f)
        cubicTo(790f, 120f, 960f, 190f, 800f, 300f)
        cubicTo(650f, 400f, 330f, 400f, 250f, 270f)
        cubicTo(180f, 140f, 370f, 60f, MIDDLE, REST)
    }, false)
    private val at = FloatArray(2)
    private val to = FloatArray(2)
    private val luck = Random(7)
    private val sky = List(46) { Bit(luck.nextFloat() * 960, luck.nextFloat() * 480, luck.nextFloat() * 6.28f, .5f + luck.nextFloat(), 1f + luck.nextFloat() * 2f, tints[it % 5], it % 9 == 0, 0f) }
    /** Left along the way, each when Lume passes by. */
    private val dust = List(64) { Bit(0f, 0f, luck.nextFloat() * 6.28f, 8f + luck.nextFloat() * 34f, 2f + luck.nextFloat() * 6f, tints[it % 5], it % 3 == 0, luck.nextFloat() * 180) }
    private val burst = List(90) {
        val a = luck.nextFloat() * 6.28f
        Bit(cos(a) * luck.nextFloat() * 90, sin(a) * luck.nextFloat() * 90, a + (luck.nextFloat() - .5f) * .7f, 130f + luck.nextFloat() * 430f, 2.5f + luck.nextFloat() * 9f, tints[it % 5], it % 3 == 0, (luck.nextFloat() - .5f) * 400)
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; setOnClickListener { motion?.end() } }

    fun play() {
        motion = ValueAnimator.ofFloat(0f, END).apply {
            duration = END.toLong()
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) { if (motion != null) { motion = null; done() } }
            })
            start()
        }
    }
    override fun onDetachedFromWindow() {
        motion?.let { motion = null; it.cancel() }
        super.onDetachedFromWindow()
    }

    private fun part(from: Float, until: Float) = ((t - from) / (until - from)).coerceIn(0f, 1f)
    private fun soft(x: Float) = x * x * (3 - 2 * x)
    private fun mix(a: Float, b: Float, x: Float) = a + (b - a) * x
    private fun mix(a: Int, b: Int, x: Float): Int {
        fun one(shift: Int) = mix((a ushr shift and 255).toFloat(), (b ushr shift and 255).toFloat(), x).toInt().coerceIn(0, 255) shl shift
        return one(24) or one(16) or one(8) or one(0)
    }
    private fun spring(x: Float) = 1 - exp(-6f * x) * cos(11f * x)
    /** How far along the way, from 0 to 1: quick in the open, slow on arriving. */
    private fun way(time: Float) = (time / FLY).coerceIn(0f, 1f).let { x -> 1 - (1 - x).pow(1.9f) }
    private fun size(s: Float) = .34f + .94f * soft(s) + .16f * sin(s * 9.4f) * (1 - s)

    private fun Canvas.bit(x: Float, y: Float, size: Float, tint: Int, alpha: Float, star: Boolean, spin: Float) {
        if (alpha <= .02f) return
        paint.shader = null
        paint.color = tint
        paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        if (!star) return drawCircle(x, y, size * .5f, paint)
        save(); translate(x, y); rotate(spin); scale(size * 1.5f, size * 1.5f); drawPath(this@Flight.star, paint); restore()
    }
    private fun Canvas.halo(x: Float, y: Float, radius: Float, alpha: Float) {
        glow.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        save(); translate(x, y); scale(radius, radius); drawCircle(0f, 0f, 1f, glow); restore()
    }

    override fun onDraw(c: Canvas) {
        val leave = 1 - part(BURST + 700, END)
        // The sky drifts against the flight, and rushes outwards when the eyes leap.
        val rush = soft(part(LEAP, BURST + 500))
        for (b in sky) {
            val twinkle = .35f + .65f * abs(sin(t / 700f * b.speed + b.angle))
            val x = (b.x - t * .03f * b.speed + 960) % 960
            c.bit(x + (x - MIDDLE) * rush * b.speed * .5f, b.y + (b.y - REST) * rush * b.speed * .5f, b.size * if (b.star) 3f else 1.4f, b.tint, twinkle * part(0f, 500f) * leave * .8f, b.star, 0f)
        }
        val length = route.length
        if (t < BURST) trail(c, length)
        body(c, length)
        // Light gathers into the body before the leap.
        if (t in FLY..BURST) for ((i, b) in burst.withIndex()) {
            if (i % 2 == 1) continue
            val x = part(FLY + i * 6, FLY + i * 6 + 700)
            if (x <= 0f || x >= 1f) continue
            val d = 330 * (1 - x * x)
            c.bit(MIDDLE + cos(b.angle + x) * d, REST + sin(b.angle + x) * d * .8f, b.size * (1.1f - .5f * x), b.tint, sin(x * PI.toFloat()), b.star, b.spin * x)
        }
        if (t >= LEAP) leap(c)
    }

    private fun trail(c: Canvas, length: Float) {
        val s = way(t)
        val fade = 1 - part(FLY - 200, HOVER)
        if (fade > 0) for (i in 26 downTo 1) {
            val back = way(t - i * 21f)
            if (back <= 0f || back >= s) continue
            route.getPosTan(back * length, at, null)
            val near = 1 - i / 27f
            c.halo(at[0], at[1], 96f * size(back) * (.35f + .65f * near), .5f * near * fade)
        }
        for ((i, b) in dust.withIndex()) {
            val born = (i + 1f) / (dust.size + 1)
            // The moment it passed by, from the inverse of the way.
            val age = (t - FLY * (1 - (1 - born).pow(1 / 1.9f))) / 1000f
            if (age !in 0f..1.3f) continue
            route.getPosTan(born * length, at, null)
            val d = b.speed * (1 - exp(-2.5f * age)) * 1.7f
            c.bit(at[0] + cos(b.angle) * d, at[1] + sin(b.angle) * d + 26 * age * age, b.size * (1.2f - age * .6f), b.tint, 1 - age / 1.3f, b.star, b.spin + age * 90)
        }
    }

    private fun body(c: Canvas, length: Float) {
        if (t >= BURST) return
        val s = way(t)
        route.getPosTan(s * length, at, to)
        val pace = (1 - s).coerceIn(0f, 1f) * part(0f, 200f)
        val hover = part(FLY - 300, HOVER)
        val y = at[1] + sin(t / 210f) * 5 * hover
        val charge = soft(part(HOVER, LEAP))
        val out = part(LEAP, LEAP + 260)
        // It crouches before the leap, stretches with it, and swells until it comes apart.
        val squash = .13f * charge * (1 - out) - .1f * sin(out * PI.toFloat())
        val swell = .1f * soft(part(LEAP + 220, BURST))
        val z = size(s) + .02f * sin(t / 14f) * part(LEAP + 180, BURST)
        c.halo(at[0], y, 190f * z * (1 + .35f * charge), .75f + .25f * charge)
        c.save()
        c.translate(at[0], y + LumeBody.SIZE / 2 * z)
        val lean = atan2(to[1], abs(to[0]) + .4f) * 24 * (if (to[0] < 0) -1 else 1) + to[0] * 13
        c.rotate(lean * pace.coerceAtMost(.8f) * 1.25f)
        c.scale(z * (1 + squash + swell - .07f * pace), z * (1 - squash + swell + .09f * pace))
        paint.shader = null
        paint.color = mix(color, -1, .75f * soft(part(LEAP + 200, BURST)))
        c.drawPath(LumeBody.outline, paint)
        if (t < LEAP) {
            paint.color = palette.background
            val blink = when { t in 3750f..3900f -> abs(t - 3825f) / 75f; else -> 1f }.coerceAtLeast(.08f)
            val dx = to[0] * 13 * pace; val dy = to[1] * 8 * pace
            for (side in -1..1 step 2) c.drawRoundRect(side * LumeBody.APART + dx - 13.5f, LumeBody.EYES + dy - 26 * blink, side * LumeBody.APART + dx + 13.5f, LumeBody.EYES + dy + 26 * blink, 13.5f, 13.5f * blink.coerceAtLeast(.3f), paint)
        }
        c.restore()
    }

    /** From here on, only the eyes: out of the body one after the other, then lit and large. */
    private fun leap(c: Canvas) {
        val after = t - BURST
        if (after >= 0) {
            val flash = 1 - part(BURST, BURST + 420)
            c.halo(MIDDLE, REST, 340f + 420f * (1 - flash), flash)
            for (i in 0..2) {
                val r = part(BURST + i * 110, BURST + 850 + i * 110)
                if (r <= 0f || r >= 1f) continue
                line.color = tints[i + (if (i == 0) 0 else 1)]
                line.alpha = ((1 - r) * 190).toInt()
                line.strokeWidth = 16 * (1 - r) + 1
                c.drawCircle(MIDDLE, REST, 90 + 560 * (1 - (1 - r).pow(2.4f)), line)
            }
            val age = after / 1000f
            for (b in burst) {
                val life = 1 - age / (.75f + b.size * .07f)
                if (life <= 0) continue
                val d = b.speed * (1 - exp(-3.2f * age)) * .8f
                c.bit(MIDDLE + b.x + cos(b.angle) * d, REST + b.y + sin(b.angle) * d + 90 * age * age, b.size * (.5f + .7f * life), b.tint, life.coerceAtMost(1f), b.star, b.spin * age)
            }
        }
        val fromY = REST + (LumeBody.SIZE / 2 + LumeBody.EYES) * 1.28f
        for (side in -1..1 step 2) {
            val start = LEAP + if (side > 0) 90 else 0
            val x = part(start, start + 1150)
            val go = spring(x)
            val arc = sin(part(start, start + 520) * PI.toFloat()) * 46
            val grow = mix(.34f, 1f, go)
            c.save()
            c.translate(MIDDLE + side * mix(LumeBody.APART * 1.28f, 119.6f, go), mix(fromY, 151.5f, go) - arc)
            c.halo(0f, 0f, 142f * grow, .5f * part(start, start + 300))
            c.rotate(side * 9f * sin(part(start, start + 620) * PI.toFloat()))
            val blink = if (t in 5600f..5760f) (abs(t - 5680f) / 80f).coerceAtLeast(.09f) else 1f
            c.scale(grow, grow)
            paint.shader = shine
            paint.alpha = 255
            c.drawRoundRect(-50f, -76f * blink, 50f, 76f * blink, 50f, min(50f, 76f * blink), paint)
            paint.shader = null
            c.restore()
        }
    }
}
