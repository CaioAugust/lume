package br.com.lume

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.random.Random

/**
 * The face of Lume Agents: one shape and two eyes like the mascot of Lume, born from the "A" as that one was from the "m".
 * It blinks and looks around now and then, and asks for no frame in between. The same drawing, still, is ic_agent;
 * both come from the measures in design/agentes/gerar.py.
 */
class TeamFace(context: Context, color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val body = Path().apply {
        moveTo(96f, 10f)
        cubicTo(124f, 10f, 137f, 24f, 146f, 48f)
        lineTo(176f, 126f)
        cubicTo(187f, 154f, 168f, 182f, 141f, 182f)
        cubicTo(118f, 182f, 114f, 163f, 96f, 163f)
        cubicTo(78f, 163f, 74f, 182f, 51f, 182f)
        cubicTo(24f, 182f, 5f, 154f, 16f, 126f)
        lineTo(46f, 48f)
        cubicTo(55f, 24f, 68f, 10f, 96f, 10f)
        close()
    }
    private val whole = Path()
    /** How open the eyes are, and how far to the side they look. */
    private var lid = 1f
    private var gaze = 0f
    private var move: ValueAnimator? = null
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    private val life = object : Runnable {
        override fun run() {
            if (!animated) return
            val from = gaze
            // It looks back to the middle after having looked away.
            val to = if (from != 0f || Random.nextInt(3) > 0) 0f else if (Random.nextBoolean()) 9f else -9f
            move = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 260
                addUpdateListener {
                    val t = it.animatedFraction
                    lid = 1f - .9f * (1f - kotlin.math.abs(2 * t - 1))
                    gaze = from + (to - from) * t
                    invalidate()
                }
                start()
            }
            postDelayed(this, 2400L + Random.nextLong(2600))
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); postDelayed(life, 1400) }
    override fun onDetachedFromWindow() { removeCallbacks(life); move?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val scale = minOf(width, height) / 192f
        c.translate((width - 192 * scale) / 2, (height - 192 * scale) / 2)
        c.scale(scale, scale)
        // The eyes are holes, so whatever is behind the face shows through them.
        whole.set(body)
        whole.fillType = Path.FillType.EVEN_ODD
        val h = 23f * lid
        for (x in floatArrayOf(72f, 120f)) whole.addRoundRect(x + gaze - 12, 94 - h, x + gaze + 12, 94 + h, 12f, minOf(12f, h), Path.Direction.CW)
        c.drawPath(whole, paint)
    }
}
