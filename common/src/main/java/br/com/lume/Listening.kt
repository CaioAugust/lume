package br.com.lume

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.sin

/**
 * The bottom of the screen while the Lume listens: a glow in the theme color that follows the voice.
 * In Conversa, where there is no pill to say what is going on, it also has a [line] along the edge that
 * opens from the middle; while the request is being understood, a brighter light runs along it.
 * Placed over the lower 200 px of the stage.
 */
class ListeningGlow(context: Context, color: Int, private val line: Boolean = true) : View(context) {
    /** The voice against the room, 0 to 1, as the capture reports it. */
    var level = 0f
    /** True once the speech has ended and the words are being understood. */
    var thinking = false
    private val since = SystemClock.uptimeMillis()
    private var shown = 0f
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val base = Paint()
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val spark = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val rgb = color and 0xffffff
    private fun tint(alpha: Int) = (alpha.coerceIn(0, 255) shl 24) or rgb
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        glow.shader = RadialGradient(0f, 0f, 1f, intArrayOf(tint(235), tint(115), 0), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        base.shader = LinearGradient(0f, h * .3f, 0f, h.toFloat(), 0, tint(105), Shader.TileMode.CLAMP)
        bar.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, intArrayOf(tint(220), 0xffffffff.toInt(), tint(220)),
            floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val animate = android.animation.ValueAnimator.areAnimatorsEnabled()
        val time = SystemClock.uptimeMillis() - since
        val w = width.toFloat()
        val h = height.toFloat()
        // Quick to rise with the voice, slower to settle.
        val target = if (thinking) .35f else level
        shown += (target - shown) * if (target > shown) .45f else .12f
        val breath = if (animate) .5f + .5f * sin(time / 520.0).toFloat() else .5f
        val strength = (.7f + .12f * breath + .4f * shown).coerceAtMost(1.1f)

        canvas.drawRect(0f, 0f, w, h, base.apply { alpha = (255 * strength.coerceAtMost(1f)).toInt() })
        canvas.save()
        canvas.translate(w / 2, h + 12)
        canvas.scale(w * (.62f + .1f * shown), h * (.78f + .45f * shown))
        glow.alpha = (255 * strength.coerceAtMost(1f)).toInt()
        canvas.drawCircle(0f, 0f, 1f, glow)
        canvas.restore()

        if (!line) {
            if (animate) postInvalidateDelayed(33)
            return
        }
        // The bar opens from the middle in 0.65 s.
        val open = if (animate) (time / 650f).coerceIn(0f, 1f) else 1f
        val half = w / 2 * (1 - (1 - open) * (1 - open) * (1 - open))
        val thick = 6f + 3f * shown
        rect.set(w / 2 - half, h - thick, w / 2 + half, h)
        canvas.drawRoundRect(rect, thick / 2, thick / 2, bar)
        if (thinking && animate) {
            val x = (time % 1300) / 1300f * (w + 240) - 120
            spark.shader = RadialGradient(x, h - thick / 2, 120f, intArrayOf(0xffffffff.toInt(), 0x00ffffff), null, Shader.TileMode.CLAMP)
            canvas.drawRect(maxOf(0f, x - 120), h - thick - 4, minOf(w, x + 120), h, spark)
        }
        if (animate) postInvalidateDelayed(33)
    }
}
