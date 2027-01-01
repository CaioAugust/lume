package br.com.lume

import android.graphics.*
import kotlin.math.*

/** Draws the ornament of a date, in soft colours with a thin line around, and its lights. Colours are 0xRRGGBB, and the strength comes apart. */
internal class Pencil {
    companion object { const val WIDTH = 2.6f; const val LINE = 0xF1EDFA; const val FINE = 1.6f; private val FLAME = intArrayOf(0xFF9A3D, 0xFFCB5C, 0xFFF3CF) }
    lateinit var c: Canvas
    /** The colour of the date. */
    var tint = 0xFFFFFF
    val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val path = Path()
    private val area = RectF()

    fun fill(color: Int, a: Float = 1f) = ink.apply { style = Paint.Style.FILL; this.color = color or (0xff shl 24); alpha = (a * 255).toInt().coerceIn(0, 255) }
    fun edge(color: Int = LINE, a: Float = .9f, w: Float = WIDTH) = fill(color, a).apply {
        style = Paint.Style.STROKE; strokeWidth = w; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    fun dot(x: Float, y: Float, r: Float, color: Int = tint, a: Float = 1f) = c.drawCircle(x, y, r, fill(color, a))
    fun ring(x: Float, y: Float, rx: Float, ry: Float = rx, color: Int = LINE, a: Float = .9f) { area.set(x - rx, y - ry, x + rx, y + ry); c.drawOval(area, edge(color, a)) }
    fun line(x: Float, y: Float, x2: Float, y2: Float, color: Int = LINE, a: Float = .9f, w: Float = WIDTH) = c.drawLine(x, y, x2, y2, edge(color, a, w))
    fun arc(x: Float, y: Float, r: Float, from: Float, sweep: Float, color: Int = LINE, a: Float = .9f, w: Float = WIDTH) {
        area.set(x - r, y - r, x + r, y + r); c.drawArc(area, from, sweep, false, edge(color, a, w))
    }
    inline fun curve(color: Int = LINE, a: Float = .9f, w: Float = WIDTH, draw: Path.() -> Unit) { path.rewind(); path.draw(); c.drawPath(path, edge(color, a, w)) }
    /** The colour of the line around a shape: its own, almost white. */
    fun pale(color: Int): Int {
        fun part(s: Int) = (color shr s and 255).let { it + ((255 - it) * .62f).toInt() } shl s
        return part(16) or part(8) or part(0)
    }
    private val bounds = RectF()
    /** A closed shape: [tone] inside, stronger above, and a light line of the same colour around it. */
    inline fun form(tone: Int = tint, full: Float = .8f, color: Int = pale(tone), draw: Path.() -> Unit) {
        path.rewind(); path.draw(); pour(tone, full); c.drawPath(path, edge(color, .95f))
    }
    fun pour(tone: Int, full: Float) {
        path.computeBounds(bounds, true)
        fun dark(s: Int) = ((tone shr s and 255) * .55f).toInt() shl s
        val top = tone or ((full * 255).toInt() shl 24); val low = dark(16) or dark(8) or dark(0) or ((full * 235).toInt() shl 24)
        ink.shader = LinearGradient(0f, bounds.top, 0f, bounds.bottom, top, low, Shader.TileMode.CLAMP)
        c.drawPath(path, fill(0xFFFFFF)); ink.shader = null
    }
    private val sprites = HashMap<Int, Bitmap>()
    /** Something that moves without changing: drawn once, and then only its picture turns. The box goes around the origin. */
    fun sprite(key: Int, left: Float, top: Float, right: Float, bottom: Float, a: Float = 1f, draw: () -> Unit) {
        val image = sprites.getOrPut(key) {
            Bitmap.createBitmap(((right - left) * FINE).toInt(), ((bottom - top) * FINE).toInt(), Bitmap.Config.ARGB_8888).also {
                val screen = c
                c = Canvas(it).apply { scale(FINE, FINE); translate(-left, -top) }
                draw(); c = screen
            }
        }
        area.set(left, top, right, bottom); c.drawBitmap(image, null, area, fill(0xFFFFFF, a))
    }
    inline fun at(x: Float, y: Float, turn: Float = 0f, size: Float = 1f, draw: () -> Unit) {
        c.save(); c.translate(x, y); c.rotate(turn); c.scale(size, size); draw(); c.restore()
    }

    fun Path.star(x: Float, y: Float, r: Float, points: Int = 5, inner: Float = .46f) {
        for (i in 0 until points * 2) {
            val angle = (i * 180f / points - 90) * PI.toFloat() / 180; val d = if (i % 2 == 0) r else r * inner
            if (i == 0) moveTo(x + cos(angle) * d, y + sin(angle) * d) else lineTo(x + cos(angle) * d, y + sin(angle) * d)
        }
        close()
    }
    /** The tip of the heart is at ([x], [y]). */
    fun Path.heart(x: Float, y: Float, s: Float) {
        moveTo(x, y)
        cubicTo(x - s * 1.5f, y - s, x - s * .8f, y - s * 2.05f, x, y - s * 1.3f)
        cubicTo(x + s * .8f, y - s * 2.05f, x + s * 1.5f, y - s, x, y); close()
    }
    fun Path.leaf(s: Float, wide: Float = .42f) { moveTo(0f, 0f); quadTo(-s * wide, -s * .5f, 0f, -s); quadTo(s * wide, -s * .5f, 0f, 0f); close() }
    fun Path.tongue(x: Float, y: Float, h: Float, lean: Float) {
        moveTo(x + lean, y - h); cubicTo(x + h * .14f, y - h * .66f, x + h * .42f, y - h * .3f, x, y)
        cubicTo(x - h * .42f, y - h * .3f, x - h * .14f, y - h * .66f, x + lean, y - h); close()
    }

    private val glows = HashMap<Long, Bitmap>()
    /** One picture for each kind of light and colour, because there are many of them on every frame. */
    private fun glow(kind: Int, color: Int, draw: (Canvas, Paint) -> Unit) = glows.getOrPut(kind.toLong() shl 32 or color.toLong()) {
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)) }
    }
    private fun put(image: Bitmap, x: Float, y: Float, r: Float, a: Float) { area.set(x - r, y - r, x + r, y + r); c.drawBitmap(image, null, area, fill(0xFFFFFF, a)) }
    private fun Int.at(a: Int) = this or (a shl 24)
    /** A soft halo. */
    fun light(x: Float, y: Float, r: Float, color: Int = tint, a: Float = 1f) = put(glow(0, color) { c, p ->
        p.shader = RadialGradient(32f, 32f, 32f, intArrayOf(color.at(0x70), color.at(0x2C), color), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP); c.drawCircle(32f, 32f, 32f, p)
    }, x, y, r * 3, a)
    fun bulb(x: Float, y: Float, r: Float, color: Int = tint, a: Float = 1f) { light(x, y, r * 1.3f, color, a); dot(x, y, r, pale(color), a) }
    /** A light out of focus: a disc a little brighter at its edge. */
    fun bokeh(x: Float, y: Float, r: Float, color: Int, a: Float) = put(glow(1, color) { c, p ->
        p.shader = RadialGradient(32f, 32f, 31f, intArrayOf(color.at(0x78), color.at(0x88), color.at(0xAE), color), floatArrayOf(0f, .78f, .92f, 1f), Shader.TileMode.CLAMP); c.drawCircle(32f, 32f, 31f, p)
    }, x, y, r, a)
    fun softHeart(x: Float, y: Float, r: Float, color: Int, a: Float) = put(glow(2, color) { c, p ->
        val heart = Path().apply { heart(32f, 58f, 25f) }
        p.shader = RadialGradient(32f, 34f, 34f, color.at(0x70), color.at(0xC0), Shader.TileMode.CLAMP); c.drawPath(heart, p)
    }, x, y, r, a)
    fun bubble(x: Float, y: Float, r: Float, color: Int, a: Float) = put(glow(3, color) { c, p ->
        p.shader = RadialGradient(32f, 32f, 30f, intArrayOf(color.at(0x10), color.at(0x24), color.at(0xD0), color), floatArrayOf(0f, .7f, .94f, 1f), Shader.TileMode.CLAMP); c.drawCircle(32f, 32f, 30f, p)
        p.shader = null; p.color = 0xE0FFFFFF.toInt(); c.drawCircle(22f, 22f, 3.4f, p)
    }, x, y, r, a)
    /** A star with four long tips. */
    fun glint(x: Float, y: Float, r: Float, color: Int, a: Float) { light(x, y, r * .5f, color, a * .8f); c.drawPath(path.apply { rewind(); star(x, y, r, 4, .16f) }, fill(pale(color), a)) }
    fun flame(x: Float, y: Float, h: Float, t: Float, color: Int = 0xFF9A3D) {
        val lean = sin(t * 2.3f + x) * h * .09f; val tall = h * (1 + .06f * sin(t * 3.7f + x))
        light(x, y - h * .45f, minOf(h * .28f, 19f), color)
        for ((k, tone) in FLAME.withIndex()) c.drawPath(path.apply { rewind(); tongue(x, y - k, tall * (1 - k * .3f), lean * (1 - k * .3f)) }, fill(if (k == 0) color else tone, if (k == 0) .9f else 1f))
    }
    fun flag(code: String, x: Float, y: Float, size: Float) {
        fill(0xFFFFFF); ink.textSize = size; ink.textAlign = Paint.Align.LEFT; ink.typeface = Typeface.DEFAULT
        c.drawText(code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString(""), x, y, ink)
    }
}
