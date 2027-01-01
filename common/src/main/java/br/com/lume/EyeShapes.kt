package br.com.lume

import android.graphics.Path
import kotlin.math.*

/**
 * The outlines of the eyes. Every shape has the same number of points, from the top and clockwise, so one turns
 * into another point by point. tools/motor/acting.js draws the same shapes on the Open Avatars.
 */
class EyeShapes {
    companion object {
        const val STEPS = 44
        private const val Q = (PI / 2).toFloat()
    }
    private var points = FloatArray(256)
    private var count = 0
    private val along = FloatArray(129)
    private val out = FloatArray(STEPS * 2)

    private fun add(x: Float, y: Float) { points[count++] = x; points[count++] = y }
    private fun sweep(cx: Float, cy: Float, r: Float, from: Float, to: Float, steps: Int) {
        for (i in 0..steps) { val a = from + (to - from) * i / steps; add(cx + cos(a) * r, cy + sin(a) * r) }
    }
    private fun pill(w: Float, h: Float, corner: Float) {
        val r = min(corner, min(w, h))
        val fx = w - r
        val fy = h - r
        add(0f, -h)
        sweep(fx, -fy, r, -Q, 0f, 6); sweep(fx, fy, r, 0f, Q, 6); sweep(-fx, fy, r, Q, 2 * Q, 6); sweep(-fx, -fy, r, 2 * Q, 3 * Q, 6)
    }
    /** A stroke along a curve from (-hw, y) to (hw, y) that bends towards [bend]. */
    private fun ribbon(hw: Float, y: Float, bend: Float, r: Float) {
        fun point(s: Float, use: (Float, Float, Float, Float) -> Unit) {
            val m = 1 - s
            val tx = 2 * hw
            val ty = 2 * (2 * s - 1) * (y - bend)
            val len = hypot(tx, ty)
            use(hw * (2 * s - 1), (m * m + s * s) * y + 2 * m * s * bend, ty / len, -tx / len)
        }
        fun edge(a: Float, b: Float, side: Int) { for (i in 0..8) point(a + (b - a) * i / 8) { x, py, nx, ny -> add(x + nx * r * side, py + ny * r * side) } }
        fun end(s: Float) = point(s) { x, py, nx, ny ->
            val up = atan2(ny, nx) + if (s > 0) 0f else PI.toFloat()
            sweep(x, py, r, up, up + PI.toFloat(), 8)
        }
        edge(.5f, 1f, 1); end(1f); edge(1f, 0f, -1); end(0f); edge(0f, .5f, 1)
    }
    private inline fun lidded(down: Float, line: (Float) -> Float) {
        for (i in 0 until count step 2) points[i + 1] = max(points[i + 1], line(points[i])) + down
    }
    private fun shape(eye: Eye, side: Int, w: Float, h: Float, corner: Float, lids: Float) {
        count = 0
        val l = max(.09f, lids)
        when (eye) {
            Eye.OPEN -> pill(w, max(.3f * w, h * l), corner)
            Eye.HAPPY -> ribbon(1.14f * w, .25f * h, -.98f * h, .3f * w)
            Eye.SHUT -> ribbon(1.05f * w, -.02f * h, .52f * h, .19f * w)
            Eye.HEART -> for (i in 0 until 48) {
                val a = i / 48f * 4 * Q
                val k = h * 1.02f / 16
                add(16 * sin(a).pow(3) * k, -(13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a) + 2.5f) * k)
            }
            Eye.STAR -> for (i in 0 until 10) { val a = i * 2 * Q / 5; val r = h * if (i % 2 == 1) .58f else 1.1f; add(sin(a) * r, -cos(a) * r) }
            Eye.SAD -> { pill(1.12f * w, .8f * h * l, corner * 1.12f); lidded(.08f * h) { l * (-.3f * h + .5f * side * it) } }
            Eye.ANGRY -> { pill(1.12f * w, .8f * h * l, corner * 1.12f); lidded(0f) { l * (-.22f * h - .55f * side * it) } }
            Eye.WIDE -> pill(1.16f * w, 1.14f * h * l, corner * 1.16f)
            Eye.SQUINT -> pill(1.22f * w, max(.2f * w, .42f * h * l), corner)
        }
    }
    private fun mix(weight: Float) {
        val n = count / 2
        along[0] = 0f
        for (i in 0 until n) {
            val j = (i + 1) % n
            along[i + 1] = along[i] + hypot(points[2 * j] - points[2 * i], points[2 * j + 1] - points[2 * i + 1])
        }
        var i = 0
        for (k in 0 until STEPS) {
            val s = k / STEPS.toFloat() * along[n]
            while (i < n - 1 && along[i + 1] < s) i++
            val j = (i + 1) % n
            val u = if (along[i + 1] > along[i]) (s - along[i]) / (along[i + 1] - along[i]) else 0f
            out[2 * k] += (points[2 * i] + (points[2 * j] - points[2 * i]) * u) * weight
            out[2 * k + 1] += (points[2 * i + 1] + (points[2 * j + 1] - points[2 * i + 1]) * u) * weight
        }
    }
    /** One eye about (0, 0). [w] and [h] are half the open eye's sizes and [corner] its radius; [side] is -1 for the left. */
    fun draw(into: Path, weights: FloatArray, side: Int, w: Float, h: Float, corner: Float, lids: Float) {
        out.fill(0f)
        for (eye in Eye.entries) if (weights[eye.ordinal] > .001f) { shape(eye, side, w, h, corner, lids); mix(weights[eye.ordinal]) }
        into.rewind()
        fun x(k: Int) = out[2 * (k % STEPS)]
        fun y(k: Int) = out[2 * (k % STEPS) + 1]
        into.moveTo((x(STEPS - 1) + x(0)) / 2, (y(STEPS - 1) + y(0)) / 2)
        for (k in 0 until STEPS) into.quadTo(x(k), y(k), (x(k) + x(k + 1)) / 2, (y(k) + y(k + 1)) / 2)
        into.close()
    }
}
