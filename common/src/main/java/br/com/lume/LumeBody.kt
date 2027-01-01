package br.com.lume

import android.graphics.*
import kotlin.math.*

/**
 * Lume's body, as in design/logo/mascote.py: the two curves of the logo's "m" above, and the same curves mirrored as
 * its feet. The feet stand at y = 0 and the middle is at x = 0.
 */
object LumeBody {
    const val SIZE = 172f
    /** How far the eyes are from the feet, and from the middle. */
    const val EYES = -113f
    const val APART = 28f
    /** Its size where Lume's eyes alone take 440 × 260. */
    const val ZOOM = 1.2f

    val outline = Path().apply {
        val half = SIZE / 2
        moveTo(-half, -half)
        // Above: two curves of radius 45, joined by one of 24. Below: 43 and 9.
        curves(45f, 24f, half - 46f, true)
        curves(43f, 9f, half - 46f, false)
        close()
    }
    private fun Path.curves(r: Float, joint: Float, inner: Float, top: Boolean) {
        val half = SIZE / 2
        val y = if (top) -SIZE + r else -r
        val up = if (top) -1f else 1f
        val outer = half - r
        // Where the small curve touches the two big ones.
        val reach = r + joint
        val lift = sqrt(reach * reach - inner * inner)
        val lean = Math.toDegrees(atan2(lift, inner).toDouble()).toFloat()
        fun arc(x: Float, cy: Float, radius: Float, from: Float, sweep: Float) =
            arcTo(x - radius, cy - radius, x + radius, cy + radius, from, sweep, false)
        val jointY = y + up * lift
        if (top) {
            arc(-outer, y, r, 180f, 90f)
            arc(-inner, y, r, 270f, 90f - lean)
            arc(0f, jointY, joint, 180f - lean, -(180f - 2 * lean))
            arc(inner, y, r, 180f + lean, 90f - lean)
            arc(outer, y, r, 270f, 90f)
        } else {
            arc(outer, y, r, 0f, 90f)
            arc(inner, y, r, 90f, 90f - lean)
            arc(0f, jointY, joint, -lean, -(180f - 2 * lean))
            arc(-inner, y, r, lean, 90f - lean)
            arc(-outer, y, r, 90f, 90f)
        }
    }

    /** The body standing still, about (0, 0), as wide and tall as [size]. */
    fun draw(c: Canvas, size: Float, shape: Int, color: Int, paint: Paint) {
        c.save()
        c.scale(size / SIZE, size / SIZE)
        c.translate(0f, SIZE / 2)
        paint.color = color
        c.drawPath(outline, paint)
        paint.color = Palette(color).background
        val w = when (shape) { 1 -> 18f; 2 -> 17f; 3 -> 9f; else -> 13.5f }
        val h = if (shape == 1) w else 26f
        val r = if (shape == 2) 6f else w
        for (side in -1..1 step 2) c.drawRoundRect(side * APART - w, EYES - h, side * APART + w, EYES + h, r, r, paint)
        c.restore()
    }
}
