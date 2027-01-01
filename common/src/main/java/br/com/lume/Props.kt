package br.com.lume

import android.graphics.*
import kotlin.math.*

/**
 * What goes around the mascot: the thing it is busy with, such as notes, an hourglass or a newspaper, and
 * what it feels, such as hearts or tears. Sizes are in hundredths of the face height, so it fits every face.
 */
class Props(private val color: Int) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val mound = Path()
    private val glass = 0xd9ffffff.toInt()

    private var strength = 1f

    /** [t] is the time since [fx] came, in milliseconds; [still] draws one calm frame for reduced motion. [shown] goes
     *  from 0 to 1 as it comes and back as it leaves. */
    fun draw(c: Canvas, fx: Fx, w: Float, h: Float, bot: Boolean, t: Long, still: Boolean, shown: Float = 1f) {
        if (shown <= 0f) return
        strength = ease(shown)
        val u = h / 100f
        // Half the width of what is drawn in the middle: a mascot is about a square, the eyes are wide.
        val body = if (bot) 44f * u else minOf(w * .36f, 70f * u)
        val side = (w / 2 + body + 15f * u).coerceAtMost(w - 5f * u)
        val mid = h / 2
        val saved = c.save()
        // Beside the mascot it grows out of its own place. Around it, it only fades.
        if (fx.beside && shown < 1f) (.6f + .4f * strength).let { c.scale(it, it, side, mid) }
        paint.style = Paint.Style.FILL
        when (fx) {
            Fx.NOTES -> notes(c, w, h, u, if (bot) body * .75f else body, t, still)
            Fx.HOURGLASS -> hourglass(c, side + (if (bot) 0f else 5f * u), mid + 4f * u, u, t, still)
            Fx.STOPWATCH -> stopwatch(c, side, mid + 5f * u, u, t, still)
            Fx.BELL -> bell(c, side, mid - 4f * u, u, t, still)
            Fx.RINGING -> { bell(c, side, mid - 4f * u, u, t % 900, still); bell(c, w - side, mid - 4f * u, u, (t + 450) % 900, still) }
            Fx.NOTE -> note(c, side, mid - 2f * u, u, t, still)
            Fx.DOTS -> dots(c, side - 4f * u, mid - 20f * u, u, t, still)
            Fx.CHECKS -> checks(c, side, mid - 2f * u, u, t, still)
            Fx.PAPER -> paper(c, side, mid + 6f * u, u, t, still)
            Fx.BALL -> ball(c, side, mid + 18f * u, u, t, still)
            Fx.SPEAKER -> speaker(c, side, mid, u, t, still)
            Fx.UMBRELLA -> umbrella(c, side - 3f * u, mid + 5f * u, u, t, still)
            Fx.SPARKLES -> sparkles(c, w, mid, body, u, t, still)
            Fx.HEARTS -> hearts(c, w, mid, if (bot) body * .8f else body, u, t, still)
            Fx.TEARS -> tears(c, w, mid, if (bot) 15f * u else minOf(w / 440f, h / 260f) * 102f, if (bot) 11f else 24f, u, t, still)
            Fx.SWEAT -> sweat(c, w / 2 + if (bot) body * .8f else body * .86f, mid - (if (bot) 24f else 30f) * u, u, t, still)
            Fx.BANG -> mark(c, "!", side - 4f * u, mid - 16f * u, u, t, still)
            Fx.QUESTION -> mark(c, "?", side - 4f * u, mid - 16f * u, u, t, still)
            Fx.GLINT -> glint(c, side - 6f * u, mid - 22f * u, u, t, still)
            Fx.STEAM -> steam(c, w, mid, if (bot) body * .8f else body * .9f, u, t, still)
            Fx.CONFETTI -> confetti(c, w, h, u, t, still)
        }
        c.restoreToCount(saved)
    }

    private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    private fun tone(alpha: Float) = tint(color, alpha)
    private fun tint(color: Int, alpha: Float) { paint.color = color; paint.alpha = (alpha.coerceIn(0f, 1f) * strength * 255).toInt() }
    private fun white(alpha: Int) { paint.color = glass; paint.alpha = (alpha * strength).toInt() }

    // Four notes take turns on each side, rising and drifting outward as they fade.
    private fun notes(c: Canvas, w: Float, h: Float, u: Float, from: Float, t: Long, still: Boolean) {
        val life = 2600L
        for (i in 0 until if (still) 2 else 4) {
            val p = if (still) .45f else ((t + i * life / 4) % life) / life.toFloat()
            val dir = if (i % 2 == 0) 1 else -1
            val x = w / 2 + dir * (from + 10f * u * p) + 3.5f * u * sin(p * 7.5f)
            val y = h / 2 - 4f * u - 28f * u * p
            val alpha = if (still) 1f else minOf(p / .15f, (1 - p) / .35f)
            glyph(c, x.coerceIn(9f * u, w - 9f * u), y, u * (.75f + .3f * p), i == 1 || i == 2, alpha, dir * (8f - 16f * p))
        }
    }
    private fun glyph(c: Canvas, x: Float, y: Float, s: Float, beamed: Boolean, alpha: Float, tilt: Float) {
        if (alpha <= 0f) return
        c.save()
        c.translate(x, y)
        c.rotate(tilt)
        tone(alpha)
        paint.style = Paint.Style.FILL
        paint.strokeWidth = 1.6f * s
        fun head(at: Float) {
            c.save(); c.translate(at, 0f); c.rotate(-22f)
            c.drawOval(-4.2f * s, -3f * s, 4.2f * s, 3f * s, paint)
            c.restore()
        }
        if (beamed) {
            head(-5f * s); head(7f * s)
            c.drawLine(-1.4f * s, -1f * s, -1.4f * s, -14f * s, paint)
            c.drawLine(10.6f * s, -1f * s, 10.6f * s, -16.5f * s, paint)
            path.rewind()
            path.moveTo(-2.2f * s, -16f * s); path.lineTo(11.4f * s, -18.5f * s)
            path.lineTo(11.4f * s, -15f * s); path.lineTo(-2.2f * s, -12.5f * s); path.close()
            c.drawPath(path, paint)
        } else {
            head(0f)
            c.drawLine(3.6f * s, -1f * s, 3.6f * s, -16f * s, paint)
            paint.style = Paint.Style.STROKE
            path.rewind()
            path.moveTo(3.6f * s, -16f * s)
            path.cubicTo(4.6f * s, -12f * s, 9.6f * s, -11f * s, 7.6f * s, -5.5f * s)
            c.drawPath(path, paint)
        }
        paint.style = Paint.Style.FILL
        c.restore()
    }

    // The sand runs for 3.4 s, then the glass turns over and it starts again.
    private fun hourglass(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        val cycle = 4200L
        val flow = 3400f
        val age = if (still) 1500f else (t % cycle).toFloat()
        val sand = (age / flow).coerceIn(0f, 1f)
        val turn = if (age < flow) 0f else 180f * ease((age - flow) / (cycle - flow))
        val hw = 8.5f * u
        val hh = 13f * u
        val neck = 1.3f * u
        c.save()
        c.translate(x, y + if (still) 0f else 1.2f * u * sin(t / 700f))
        c.rotate(turn)
        path.rewind()
        path.moveTo(-hw, -hh); path.lineTo(hw, -hh)
        path.cubicTo(hw, -hh * .3f, neck, -neck * 1.6f, neck, 0f)
        path.cubicTo(neck, neck * 1.6f, hw, hh * .3f, hw, hh)
        path.lineTo(-hw, hh)
        path.cubicTo(-hw, hh * .3f, -neck, neck * 1.6f, -neck, 0f)
        path.cubicTo(-neck, -neck * 1.6f, -hw, -hh * .3f, -hw, -hh)
        path.close()
        c.save()
        c.clipPath(path)
        white(40)
        c.drawPath(path, paint)
        tone(.95f)
        val full = hh * .82f
        if (sand < 1f) c.drawRect(-hw, -full * (1 - sand), hw, 0f, paint)
        val level = full * sand
        if (level > 0f) {
            mound.rewind()
            mound.moveTo(-hw, hh); mound.lineTo(-hw, hh - level * .55f)
            mound.quadTo(0f, hh - level * 1.3f, hw, hh - level * .55f)
            mound.lineTo(hw, hh); mound.close()
            c.drawPath(mound, paint)
        }
        if (sand in 0.001f..0.999f && turn == 0f) {
            paint.strokeWidth = .9f * u
            c.drawLine(0f, 0f, 0f, hh - level * .9f, paint)
        }
        c.restore()
        white(210)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f * u
        c.drawPath(path, paint)
        paint.style = Paint.Style.FILL
        tone(.75f)
        paint.strokeWidth = 1.1f * u
        c.drawLine(-hw - 1.4f * u, -hh, -hw - 1.4f * u, hh, paint)
        c.drawLine(hw + 1.4f * u, -hh, hw + 1.4f * u, hh, paint)
        tone(1f)
        c.drawRoundRect(-hw - 2.6f * u, -hh - 2.8f * u, hw + 2.6f * u, -hh + .4f * u, 1.4f * u, 1.4f * u, paint)
        c.drawRoundRect(-hw - 2.6f * u, hh - .4f * u, hw + 2.6f * u, hh + 2.8f * u, 1.4f * u, 1.4f * u, paint)
        c.restore()
    }

    // The hand jumps a twelfth of a turn every second and fills the ring behind it.
    private fun stopwatch(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        val r = 10.5f * u
        val beat = if (still) 1f else (t % 1000) / 1000f
        val hop = if (still) 0f else exp(-beat * 6f)
        val angle = ((t / 1000) % 12) * 30f + 30f * ease(beat * 5f)
        c.save()
        c.translate(x, y - 1.2f * u * hop)
        tone(1f)
        c.drawRoundRect(-1.8f * u, -r - 4f * u, 1.8f * u, -r + .5f * u, .8f * u, .8f * u, paint)
        c.drawRoundRect(-3.6f * u, -r - 5.8f * u, 3.6f * u, -r - 3.6f * u, 1.1f * u, 1.1f * u, paint)
        c.save(); c.rotate(42f)
        c.drawRoundRect(-1.4f * u, -r - 3f * u, 1.4f * u, -r + .5f * u, .7f * u, .7f * u, paint)
        c.restore()
        white(40)
        c.drawCircle(0f, 0f, r, paint)
        tone(.35f)
        c.drawArc(-r, -r, r, r, -90f, angle, true, paint)
        white(215)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.6f * u
        c.drawCircle(0f, 0f, r, paint)
        paint.strokeWidth = .9f * u
        for (i in 0 until 12) {
            val a = i * PI.toFloat() / 6
            val inner = if (i % 3 == 0) r * .7f else r * .8f
            c.drawLine(sin(a) * inner, -cos(a) * inner, sin(a) * r * .9f, -cos(a) * r * .9f, paint)
        }
        paint.style = Paint.Style.FILL
        tone(1f)
        paint.strokeWidth = 1.5f * u
        val a = Math.toRadians(angle.toDouble())
        c.drawLine(0f, 0f, (sin(a) * r * .74f).toFloat(), (-cos(a) * r * .74f).toFloat(), paint)
        c.drawCircle(0f, 0f, 1.6f * u, paint)
        c.restore()
    }

    // Rests with a slight sway and gives a short ring every few seconds.
    private fun bell(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        val cycle = 5200L
        val age = if (still) cycle.toFloat() else (t % cycle).toFloat()
        val ringing = age < 1300f
        val fade = 1 - age / 1300f
        val swing = when {
            still -> 0f
            ringing -> 20f * sin(age / 1300f * 2 * PI.toFloat() * 3) * fade
            else -> 2.5f * sin(t / 900f)
        }
        c.save()
        c.translate(x, y)
        c.save()
        c.rotate(swing, 0f, -13f * u)
        tone(1f)
        path.rewind()
        path.moveTo(-9.5f * u, 7f * u)
        path.cubicTo(-7.5f * u, 4f * u, -7f * u, 0f, -7f * u, -3f * u)
        path.cubicTo(-7f * u, -9f * u, -3.5f * u, -12f * u, 0f, -12f * u)
        path.cubicTo(3.5f * u, -12f * u, 7f * u, -9f * u, 7f * u, -3f * u)
        path.cubicTo(7f * u, 0f, 7.5f * u, 4f * u, 9.5f * u, 7f * u)
        path.close()
        c.drawPath(path, paint)
        c.drawRoundRect(-10.5f * u, 6f * u, 10.5f * u, 9f * u, 1.5f * u, 1.5f * u, paint)
        c.drawCircle(0f, -13f * u, 1.9f * u, paint)
        white(230)
        c.drawCircle(-swing * .12f * u, 11f * u, 2.3f * u, paint)
        white(70)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * u
        c.drawArc(-4.5f * u, -9f * u, 4.5f * u, 0f, 200f, 70f, false, paint)
        c.restore()
        if (ringing) for (k in 1..2) {
            white((200 * fade * (if (k == 1) 1f else .7f)).toInt())
            val reach = 11f * u + 3.5f * u * k
            c.drawArc(-reach, -reach - 2f * u, reach, reach - 2f * u, -28f, 56f, false, paint)
            c.drawArc(-reach, -reach - 2f * u, reach, reach - 2f * u, 152f, 56f, false, paint)
        }
        paint.style = Paint.Style.FILL
        c.restore()
    }

    // A pinned note that floats and gives a small wiggle every six seconds.
    private fun note(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        val bob = if (still) 0f else sin(t / 700f)
        val age = (t % 6000).toFloat()
        val wiggle = if (still || age > 900f) 0f else 8f * sin(age / 900f * 4 * PI.toFloat()) * (1 - age / 900f)
        val s = 10f * u
        c.save()
        c.translate(x, y + 1.6f * u * bob)
        c.rotate(-6f + 2f * bob + wiggle)
        tone(1f)
        path.rewind()
        path.moveTo(-s, -s); path.lineTo(s, -s); path.lineTo(s, s * .45f); path.lineTo(s * .45f, s); path.lineTo(-s, s); path.close()
        c.drawPath(path, paint)
        tint(Color.BLACK, .24f)
        path.rewind()
        path.moveTo(s, s * .45f); path.lineTo(s * .45f, s * .45f); path.lineTo(s * .45f, s); path.close()
        c.drawPath(path, paint)
        tint(Color.BLACK, .33f)
        paint.strokeWidth = 1.4f * u
        c.drawLine(-s * .6f, -s * .3f, s * .6f, -s * .3f, paint)
        c.drawLine(-s * .6f, s * .08f, s * .6f, s * .08f, paint)
        c.drawLine(-s * .6f, s * .46f, s * .1f, s * .46f, paint)
        white(240)
        c.drawCircle(0f, -s, 2.3f * u, paint)
        c.restore()
    }

    // ---------- What it is doing ----------

    // Three dots rise one after the other, as in the conversation.
    private fun dots(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        for (i in 0..2) {
            val rise = if (still) 0f else sin(t / 190f - i * .8f).coerceAtLeast(0f)
            tone(.55f + .45f * rise)
            c.drawCircle(x + (i - 1) * 9.5f * u, y - 4.5f * u * rise, (2.7f + .5f * rise) * u, paint)
        }
    }

    // A sheet whose three lines are ticked one by one.
    private fun checks(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        val at = if (still) 3f else t % 3400 / 760f
        c.save()
        c.translate(x, y + if (still) 0f else 1.2f * u * sin(t / 700f))
        c.rotate(5f)
        tone(1f)
        c.drawRoundRect(-10.5f * u, -13f * u, 10.5f * u, 13f * u, 3f * u, 3f * u, paint)
        paint.strokeWidth = 1.7f * u
        for (i in 0..2) {
            val line = (-7f + 7f * i) * u
            tint(Color.BLACK, .3f)
            c.drawLine(-1f * u, line, 6.5f * u, line, paint)
            val k = ease((at - i) * 2.2f)
            if (k <= 0f) continue
            tint(Color.BLACK, .8f)
            paint.style = Paint.Style.STROKE
            path.rewind()
            path.moveTo(-7f * u, line)
            path.lineTo(-5.4f * u, line + 1.8f * u * min(1f, k * 2))
            if (k > .5f) path.lineTo((-5.4f + 2.8f * (k * 2 - 1)) * u, line + (1.8f - 3.8f * (k * 2 - 1)) * u)
            c.drawPath(path, paint)
            paint.style = Paint.Style.FILL
        }
        c.restore()
    }

    // An open newspaper whose page turns.
    private fun paper(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        val turn = if (still) 0f else ease((t % 3200 - 2500) / 600f)
        fun page(side: Int, open: Float) {
            c.save()
            c.scale(side * open, 1f)
            white(235)
            path.rewind()
            path.moveTo(0f, -9f * u); path.lineTo(12f * u, -12f * u); path.lineTo(12f * u, 9f * u); path.lineTo(0f, 12f * u); path.close()
            c.drawPath(path, paint)
            tone(.95f)
            path.rewind()
            path.moveTo(2f * u, -6.8f * u); path.lineTo(10f * u, -8.8f * u); path.lineTo(10f * u, -4.4f * u); path.lineTo(2f * u, -2.4f * u); path.close()
            c.drawPath(path, paint)
            tint(Color.BLACK, .35f)
            paint.strokeWidth = 1f * u
            for (i in 0..2) c.drawLine(2f * u, (1.2f + 3f * i) * u, 10f * u, (-.8f + 3f * i) * u, paint)
            c.restore()
        }
        c.save()
        c.translate(x, y + if (still) 0f else .9f * u * sin(t / 800f))
        c.rotate(-4f)
        page(-1, 1f); page(1, 1f)
        if (turn in .01f..0.99f) page(if (turn < .5f) 1 else -1, abs(1 - 2 * turn).coerceAtLeast(.04f))
        c.restore()
    }

    // It bounces, squashes on the floor and turns.
    private fun ball(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        val p = if (still) .5f else t % 1100 / 1100f
        val air = 4 * p * (1 - p)
        val land = if (still) 0f else (1 - min(p, 1 - p) / .09f).coerceIn(0f, 1f)
        val r = 9f * u
        white((60 * (1 - .6f * air)).toInt())
        c.drawOval(x - r * (1 - .4f * air), y + r * .86f, x + r * (1 - .4f * air), y + r * 1.12f, paint)
        c.save()
        c.translate(x, y - 34f * u * air)
        c.scale(1 + .16f * land, 1 - .18f * land, 0f, r)
        c.rotate(if (still) 0f else t * .16f)
        white(245)
        c.drawCircle(0f, 0f, r, paint)
        tone(1f)
        path.rewind()
        for (i in 0..4) { val a = i * 2 * PI.toFloat() / 5; val px = sin(a) * r * .42f; val py = -cos(a) * r * .42f; if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }
        path.close()
        c.drawPath(path, paint)
        paint.strokeWidth = 1.2f * u
        for (i in 0..4) { val a = i * 2 * PI.toFloat() / 5; c.drawLine(sin(a) * r * .42f, -cos(a) * r * .42f, sin(a) * r * .94f, -cos(a) * r * .94f, paint) }
        c.restore()
    }

    // The cone pushes with the beat and two waves leave it.
    private fun speaker(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        val beat = if (still) 0f else exp(-(t % 760) / 180f)
        c.save()
        c.translate(x - 4f * u, y)
        c.scale(1 + .1f * beat, 1 + .1f * beat)
        tone(1f)
        path.rewind()
        path.moveTo(-8f * u, -3.6f * u); path.lineTo(-3.4f * u, -3.6f * u); path.lineTo(3f * u, -9.5f * u)
        path.lineTo(3f * u, 9.5f * u); path.lineTo(-3.4f * u, 3.6f * u); path.lineTo(-8f * u, 3.6f * u); path.close()
        c.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f * u
        for (k in 1..2) {
            white(((if (still) 1f else (.35f + .65f * sin(t / 760f * 2 * PI.toFloat() - k).coerceAtLeast(0f))) * 235).toInt())
            val reach = (3.6f + 4.2f * k) * u
            c.drawArc(2f * u - reach, -reach, 2f * u + reach, reach, -42f, 84f, false, paint)
        }
        paint.style = Paint.Style.FILL
        c.restore()
    }

    private fun umbrella(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        c.save()
        c.translate(x, y + if (still) 0f else 1.2f * u * sin(t / 640f))
        c.rotate(if (still) 9f else 9f + 3f * sin(t / 900f), 0f, 16f * u)
        white(220)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.7f * u
        path.rewind()
        path.moveTo(0f, -16f * u); path.lineTo(0f, 15f * u); path.quadTo(0f, 19f * u, 3.4f * u, 19f * u); path.quadTo(6f * u, 19f * u, 6f * u, 16f * u)
        c.drawPath(path, paint)
        paint.style = Paint.Style.FILL
        tone(1f)
        path.rewind()
        path.moveTo(-17f * u, 0f)
        path.cubicTo(-16f * u, -18f * u, 16f * u, -18f * u, 17f * u, 0f)
        for (i in 0..2) { val from = 17f - i * 34f / 3; path.quadTo((from - 34f / 6) * u, -5f * u, (from - 34f / 3) * u, 0f) }
        path.close()
        c.drawPath(path, paint)
        tint(Color.BLACK, .16f)
        path.rewind()
        path.moveTo(-5.7f * u, 0f); path.quadTo(-5f * u, -11f * u, 0f, -13.6f * u); path.quadTo(5f * u, -11f * u, 5.7f * u, 0f); path.quadTo(0f, -5f * u, -5.7f * u, 0f); path.close()
        c.drawPath(path, paint)
        c.restore()
    }

    // ---------- What it feels ----------

    private fun star(c: Canvas, x: Float, y: Float, r: Float) {
        path.rewind()
        path.moveTo(x, y - r); path.quadTo(x, y, x + r, y); path.quadTo(x, y, x, y + r); path.quadTo(x, y, x - r, y); path.quadTo(x, y, x, y - r)
        path.close()
        c.drawPath(path, paint)
    }
    // Places around the head: across, up, size.
    private val places = arrayOf(floatArrayOf(1.12f, -26f, 5.4f), floatArrayOf(-1.1f, -14f, 4.4f), floatArrayOf(1.24f, 4f, 3.6f), floatArrayOf(-1.24f, 14f, 5f), floatArrayOf(.94f, 24f, 3.8f))
    private fun sparkles(c: Canvas, w: Float, mid: Float, body: Float, u: Float, t: Long, still: Boolean) {
        for ((i, at) in places.withIndex()) {
            val p = if (still) .5f else ((t + i * 380) % 1900) / 1900f
            val size = sin(p * PI.toFloat())
            if (i % 2 == 0) tone(1f) else white(235)
            star(c, w / 2 + at[0] * body, mid + at[1] * u, at[2] * u * size)
        }
    }
    private fun glint(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        val p = if (still) .5f else (t % 2600) / 900f
        if (p >= 1f) return
        white(245)
        c.save()
        c.rotate(50f * p, x, y)
        star(c, x, y, 9f * u * sin(p * PI.toFloat()))
        c.restore()
        tone(1f)
        star(c, x + 8f * u, y + 7f * u, 4f * u * sin((p * 1.4f - .3f).coerceIn(0f, 1f) * PI.toFloat()))
    }
    private fun heart(c: Canvas, x: Float, y: Float, s: Float) {
        path.rewind()
        path.moveTo(x, y + s)
        path.cubicTo(x - .3f * s, y + .75f * s, x - 1.2f * s, y + .1f * s, x - 1.2f * s, y - .42f * s)
        path.cubicTo(x - 1.2f * s, y - 1.1f * s, x - .4f * s, y - 1.25f * s, x, y - .6f * s)
        path.cubicTo(x + .4f * s, y - 1.25f * s, x + 1.2f * s, y - 1.1f * s, x + 1.2f * s, y - .42f * s)
        path.cubicTo(x + 1.2f * s, y + .1f * s, x + .3f * s, y + .75f * s, x, y + s)
        path.close()
        c.drawPath(path, paint)
    }
    // As the notes: they take turns on each side and grow as they rise.
    private fun hearts(c: Canvas, w: Float, mid: Float, from: Float, u: Float, t: Long, still: Boolean) {
        val life = 2700L
        for (i in 0 until if (still) 2 else 5) {
            val p = if (still) .5f else ((t + i * life / 5) % life) / life.toFloat()
            val side = if (i % 2 == 0) 1 else -1
            val alpha = if (still) 1f else min(p / .14f, (1 - p) / .4f).coerceIn(0f, 1f)
            tint(if (i % 3 == 1) 0xffffffff.toInt() else color, alpha * if (i % 3 == 1) .85f else 1f)
            heart(c, w / 2 + side * (from + 9f * u * p) + 2.6f * u * sin(p * 8 + i), mid + 14f * u - 46f * u * p, (2.6f + 2.4f * p) * u * if (i % 2 == 0) 1.15f else .9f)
        }
    }
    private fun tears(c: Canvas, w: Float, mid: Float, eye: Float, under: Float, u: Float, t: Long, still: Boolean) {
        for (side in intArrayOf(-1, 1)) {
            val p = if (still) .35f else ((t + if (side > 0) 900 else 0) % 1900) / 1900f
            val grow = ease(p / .3f)
            val fall = ((p - .3f) / .7f).coerceAtLeast(0f)
            val s = 3.1f * u * grow
            val x = w / 2 + side * eye * 1.12f
            drop(c, x, mid + under * u + 34f * u * fall * fall, s, min(1f, (1 - fall) * 2.4f))
        }
    }
    private fun drop(c: Canvas, x: Float, y: Float, s: Float, alpha: Float) {
        tint(0xff8fd6ff.toInt(), alpha)
        path.rewind()
        path.moveTo(x, y - 1.7f * s); path.cubicTo(x + .5f * s, y - .7f * s, x + s, y - .2f * s, x + s, y + .3f * s)
        path.cubicTo(x + s, y + 1.4f * s, x - s, y + 1.4f * s, x - s, y + .3f * s); path.cubicTo(x - s, y - .2f * s, x - .5f * s, y - .7f * s, x, y - 1.7f * s)
        c.drawPath(path, paint)
    }
    // One drop runs down the forehead.
    private fun sweat(c: Canvas, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        val p = if (still) .3f else t % 2300 / 2300f
        drop(c, x + 1.5f * u * p, y + 24f * u * ease((p - .3f) / .7f), 4f * u * ease(p / .25f), min(1f, (1 - p) * 4))
    }
    private fun mark(c: Canvas, text: String, x: Float, y: Float, u: Float, t: Long, still: Boolean) {
        // It lands with a bounce, then sways.
        val land = if (still) 1f else 1 + .45f * exp(-t / 130f) * cos(t / 60f)
        c.save()
        c.translate(x, y)
        c.rotate(12f + if (still) 0f else 6f * sin(t / 420f))
        c.scale(land, land)
        tone(1f)
        paint.typeface = Typeface.create(Typeface.DEFAULT, 800, false)
        paint.textSize = 34f * u
        paint.textAlign = Paint.Align.CENTER
        c.drawText(text, 0f, 12f * u, paint)
        c.restore()
    }
    private fun steam(c: Canvas, w: Float, mid: Float, from: Float, u: Float, t: Long, still: Boolean) {
        for (side in intArrayOf(-1, 1)) for (i in 0..2) {
            val p = if (still) .3f + .15f * i else ((t + i * 300 + if (side > 0) 150 else 0) % 900) / 900f
            white((200 * min(p / .1f, 1 - p)).toInt())
            c.drawCircle(w / 2 + side * (from + 17f * u * p), mid - 26f * u - 9f * u * p, (2.2f + 4f * p) * u, paint)
        }
    }
    private val scraps = intArrayOf(0xffffcb54.toInt(), 0xffff7d9c.toInt(), 0xff70caff.toInt(), 0xff8fdb98.toInt(), 0xffffffff.toInt())
    private fun confetti(c: Canvas, w: Float, h: Float, u: Float, t: Long, still: Boolean) {
        for (i in 0 until 26) {
            val seed = (i * 89 % 100) / 100f
            val p = if (still) seed else (t / (1700f + 900f * seed) + seed) % 1f
            val x = w * ((i * 37 % 100) / 100f) + 7f * u * sin(p * 9 + i)
            tint(if (i % 6 == 5) color else scraps[i % scraps.size], min(1f, (1 - p) * 3))
            c.save()
            c.translate(x, -4f * u + (h + 4f * u) * p)
            c.rotate(i * 40f + 420f * p)
            c.scale(1f, cos(p * 14 + i))
            c.drawRoundRect(-2.1f * u, -1.2f * u, 2.1f * u, 1.2f * u, .5f * u, .5f * u, paint)
            c.restore()
        }
    }
}
