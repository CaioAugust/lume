package br.com.lume

import android.graphics.*
import kotlin.math.*

/** What a clock shows at one moment. [change] goes from 0 to 1 after a minute turns, and [before] is the time it left. */
internal class Moment(val time: String, val before: String, val change: Float, val seconds: Float, val t: Long) {
    val turning get() = change < 1f
    val hour get() = time.take(2).toInt()
    val minute get() = time.takeLast(2).toInt()
}
internal fun glide(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
/** Passes the end by a little and comes back. */
internal fun settle(x: Float) = if (x >= 1f) 1f else if (x <= 0f) 0f else 1 - exp(-6.2f * x) * cos(8.2f * x)

private val units = listOf("zero", "um", "dois", "três", "quatro", "cinco", "seis", "sete", "oito", "nove", "dez", "onze", "doze",
    "treze", "quatorze", "quinze", "dezesseis", "dezessete", "dezoito", "dezenove")
private val tens = listOf("", "", "vinte", "trinta", "quarenta", "cinquenta")
/** The time as people say it: an opening, the hour and the minutes. */
fun timeInWords(hour: Int, minute: Int): Triple<String, String, String> {
    val h = hour % 12
    val name = when { hour == 0 -> "meia-noite"; hour == 12 -> "meio-dia"; h == 1 -> "uma"; h == 2 -> "duas"; else -> units[h] }
    val rest = when {
        minute == 0 -> "em ponto"
        minute == 30 -> "e meia"
        minute < 20 -> "e " + units[minute]
        minute % 10 == 0 -> "e " + tens[minute / 10]
        else -> "e " + tens[minute / 10] + " e " + units[minute % 10]
    }
    return Triple(if (hour == 0 || hour == 12 || h == 1) "É" else "São", name, rest)
}

/** The clocks that never stand still, in the same 700 × 250 viewport as [ClockArt]. */
internal class LiveClock(private val style: ClockFace, face: Typeface) {
    private val pearl = 0xfff1f0f7.toInt()
    private val dim = 0xff24252c.toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        typeface = face
        // Water, grains and glass need a body to show in.
        fontVariationSettings = if (this@LiveClock.style in setOf(ClockFace.LIQUID, ClockFace.PARTICLES, ClockFace.LAYERS, ClockFace.WORDS)) "'wght' 800" else "'wght' 640"
        textAlign = Paint.Align.CENTER
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private fun fill(tint: Int, alpha: Float = 1f, gradient: Shader? = null) = paint.apply {
        style = Paint.Style.FILL
        shader = gradient
        color = tint
        this.alpha = (Color.alpha(tint) * alpha.coerceIn(0f, 1f)).roundToInt()
    }
    private fun line(tint: Int, weight: Float, alpha: Float = 1f, gradient: Shader? = null) = fill(tint, alpha, gradient).apply {
        style = Paint.Style.STROKE
        strokeWidth = weight
    }
    private fun Canvas.digit(value: String, size: Float, x: Float, y: Float) {
        paint.textSize = size
        drawText(value, x, y + size * .355f, paint)
    }
    /** Where digit [i] of "HH:MM" goes, by the distance between digits. */
    private fun column(i: Int, step: Float) = (i - 2) * step + if (i < 2) step * .28f else -step * .28f

    fun draw(c: Canvas, now: Moment) = with(c) {
        when (style) {
            ClockFace.ROLL -> roll(now)
            ClockFace.LIQUID -> liquid(now)
            ClockFace.PARTICLES -> particles(now)
            ClockFace.FLUID -> fluid(now)
            ClockFace.PERIMETER -> perimeter(now)
            ClockFace.LAYERS -> layers(now)
            ClockFace.WORDS -> words(now)
            ClockFace.DAY -> day(now)
            else -> error("Unknown clock $style")
        }
    }

    // ---------- Rolagem: four wheels, the last one turns first ----------

    private val wheel = LinearGradient(0f, -125f, 0f, 125f, intArrayOf(0, 0x1cf1f0f7, pearl, pearl, 0x1cf1f0f7, 0),
        floatArrayOf(0f, .17f, .27f, .73f, .83f, 1f), Shader.TileMode.CLAMP)
    private fun Canvas.roll(now: Moment) {
        fill(accent)
        drawCircle(0f, -27f, 9f, paint)
        drawCircle(0f, 27f, 9f, paint)
        for (i in intArrayOf(0, 1, 3, 4)) {
            val new = now.time[i] - '0'
            val old = now.before[i] - '0'
            val order = if (i > 2) 4 - i else 3 - i
            val e = if (old == new || !now.turning) 1f else settle((now.change * 1.5f - order * .14f))
            fill(pearl, 1f, wheel)
            for (k in -2..1) {
                val value = when (k) { 0 -> new; -1 -> if (now.turning && old != new) old else (new + 9) % 10; -2 -> (old + 9) % 10; else -> (new + 1) % 10 }
                val y = (k + 1 - e) * 168f
                if (abs(y) < 210) digit(value.toString(), 196f, column(i, 150f), y)
            }
        }
    }

    // ---------- Líquido: the minute fills the digits ----------

    private var water = 0
    private lateinit var front: BitmapShader
    private lateinit var back: BitmapShader
    private val shift = Matrix()
    private fun pour(tint: Int) {
        if (water == tint) return
        water = tint
        fun wave(alpha: Int): BitmapShader {
            val tile = Bitmap.createBitmap(240, 128, Bitmap.Config.ARGB_8888)
            path.rewind()
            path.moveTo(-2f, 128f)
            for (x in -2..242 step 4) path.lineTo(x.toFloat(), 40f + 11f * sin(x / 240f * 2 * PI.toFloat()))
            path.lineTo(242f, 128f)
            path.close()
            Canvas(tile).drawPath(path, fill((tint and 0xffffff) or (alpha shl 24)))
            return BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP)
        }
        front = wave(255)
        back = wave(110)
    }
    private fun Canvas.liquid(now: Moment) {
        pour(accent)
        paint.letterSpacing = -.03f
        fill(dim)
        digit(now.time, 214f, 0f, 0f)
        // When the minute turns, the water runs out before it starts to rise again.
        val level = if (now.turning) 1 - glide(now.change) * (1 - now.seconds / 60) else now.seconds / 60
        val y = 84f - 172f * level
        val swell = 1f + if (now.turning) 1.6f * sin(now.change * PI.toFloat()) else 0f
        for ((shader, speed, lift) in listOf(Triple(back, -34f, -7f), Triple(front, 52f, 0f))) {
            shift.setScale(1f, swell, 0f, 40f)
            shift.postTranslate(now.t / 1000f * speed % 240, y - 40 + lift)
            shader.setLocalMatrix(shift)
            fill(pearl, 1f, shader)
            digit(now.time, 214f, 0f, 0f)
        }
        paint.letterSpacing = 0f
    }

    // ---------- Partículas: grains that fly from one number to the next ----------

    private val grains = 190
    // Every grain is a square with the picture of a dot: the 760 of them go to the GPU as a single drawing. One by
    // one they take the processor 50 times longer, which on the Lume Device was most of a frame.
    private val corners = FloatArray(grains * 4 * 8)
    private val tints = IntArray(grains * 4 * 4)
    private val picture = FloatArray(corners.size) { if (it % 8 in intArrayOf(2, 5, 6, 7)) DOT else 0f }
    private val order = ShortArray(grains * 4 * 6) { (it / 6 * 4 + intArrayOf(0, 1, 2, 2, 1, 3)[it % 6]).toShort() }
    private val dot by lazy {
        // Close to the size it has on the screen: a bigger picture would come out with hard edges.
        val b = Bitmap.createBitmap(DOT.toInt(), DOT.toInt(), Bitmap.Config.ARGB_8888)
        Canvas(b).drawCircle(DOT / 2, DOT / 2, 5.4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    /** From pearl to the theme's colour and back, along the light that crosses the digits. */
    private val glint = IntArray(64)
    private var glinted = 0
    private fun polish() {
        if (glinted == accent) return
        glinted = accent
        for (k in glint.indices) {
            val p = 1 - abs(k / 32f - 1)
            fun part(shift: Int) = ((pearl shr shift and 255) * (1 - p) + (accent shr shift and 255) * p).roundToInt() shl shift
            glint[k] = (255 shl 24) or part(16) or part(8) or part(0)
        }
    }
    private val spots = arrayOfNulls<FloatArray>(10)
    /** Places inside a number for every grain, in the same shuffled order each time. */
    private fun spots(value: Int): FloatArray = spots[value] ?: run {
        val b = Bitmap.createBitmap(160, 200, Bitmap.Config.ARGB_8888)
        fill(pearl)
        paint.textSize = 216f
        Canvas(b).drawText(value.toString(), 80f, 100 + 216 * .355f, paint)
        val step = 7.6f
        val found = mutableListOf<Pair<Float, Float>>()
        var y = 4f
        var row = 0
        while (y < 200) {
            var x = 2f + row % 2 * step / 2
            while (x < 160) { if (Color.alpha(b.getPixel(x.toInt(), y.toInt())) > 140) found += x - 80 to y - 100; x += step }
            y += step * .87f
            row++
        }
        b.recycle()
        found.shuffle(kotlin.random.Random(7))
        FloatArray(grains * 2) { found[it / 2 % found.size].let { p -> if (it % 2 == 0) p.first else p.second } }
    }.also { spots[value] = it }
    private fun chance(i: Int) = (sin(i * 127.1) * 43758.5453).let { (it - floor(it)).toFloat() }
    private fun Canvas.particles(now: Moment) {
        polish()
        val light = now.t / 20f % 700
        val half = 4f
        var n = 0
        for (i in intArrayOf(0, 1, 3, 4)) {
            val from = spots(now.before[i] - '0')
            val to = spots(now.time[i] - '0')
            val x = column(i, 150f)
            for (g in 0 until grains) {
                val luck = chance(g + i * grains)
                val e = if (now.turning && from !== to) glide(now.change * 1.55f - luck * .55f) else 1f
                val away = sin(e * PI.toFloat()) * (18 + 40 * luck)
                val turn = luck * 40f + e * 3
                val breath = now.t / 900f + luck * 20
                val gx = x + from[2 * g] + (to[2 * g] - from[2 * g]) * e + away * cos(turn) + .9f * sin(breath)
                val gy = from[2 * g + 1] + (to[2 * g + 1] - from[2 * g + 1]) * e + away * sin(turn) + .9f * cos(breath * 1.3f)
                val k = n * 8
                corners[k] = gx - half; corners[k + 1] = gy - half
                corners[k + 2] = gx + half; corners[k + 3] = gy - half
                corners[k + 4] = gx - half; corners[k + 5] = gy + half
                corners[k + 6] = gx + half; corners[k + 7] = gy + half
                val tint = glint[((gx + .17f * gy + 1750 - light) % 700 / 700 * 64).toInt() and 63]
                for (v in 0..3) tints[n * 4 + v] = tint
                n++
            }
        }
        paint.isFilterBitmap = true
        drawVertices(Canvas.VertexMode.TRIANGLES, corners.size, corners, 0, picture, 0, tints, 0, order, 0, order.size, fill(-1, 1f, dot))
        line(accent, 15f)
        drawPoint(0f, -28f, paint)
        drawPoint(0f, 28f, paint)
    }
    /** A light that crosses the digits from side to side. */
    private var swept = 0
    private lateinit var light: LinearGradient
    private fun sweep(now: Moment): Shader {
        if (swept != accent) {
            swept = accent
            light = LinearGradient(-350f, -60f, 350f, 60f, intArrayOf(pearl, accent, pearl), null, Shader.TileMode.REPEAT)
        }
        shift.setTranslate(now.t / 20f % 700, 0f)
        light.setLocalMatrix(shift)
        return light
    }

    // ---------- Fluido: one line that bends into the next number ----------

    private val strokes: List<FloatArray> by lazy {
        // A 100 × 160 box. Each number is a single stroke, so that every point has where to go.
        listOf("M50,0 C88,0 100,40 100,80 C100,120 88,160 50,160 C12,160 0,120 0,80 C0,40 12,0 50,0",
            "M24,32 L62,0 L62,160",
            "M6,44 C6,14 26,0 50,0 C78,0 96,18 96,46 C96,78 60,104 4,160 L100,160",
            "M8,20 C18,6 32,0 50,0 C76,0 92,16 92,40 C92,64 74,76 46,76 C78,76 98,92 98,118 C98,144 78,160 50,160 C28,160 12,152 2,136",
            "M72,160 L72,0 L0,112 L104,112",
            "M90,0 L20,0 L12,70 C24,60 36,57 50,57 C80,57 98,78 98,108 C98,140 78,160 48,160 C28,160 12,152 2,138",
            "M84,12 C74,4 64,0 52,0 C18,0 2,36 2,92 C2,136 20,160 50,160 C80,160 98,138 98,110 C98,80 80,62 52,62 C26,62 6,80 3,104",
            "M2,0 L98,0 L36,160",
            "M50,76 C22,76 8,58 8,38 C8,14 26,0 50,0 C74,0 92,14 92,38 C92,58 78,76 50,76 C18,76 2,94 2,118 C2,144 22,160 50,160 C78,160 98,144 98,118 C98,94 82,76 50,76",
            "M97,56 C94,80 74,98 48,98 C20,98 2,80 2,50 C2,22 20,0 50,0 C80,0 98,26 98,70 C98,124 82,160 48,160 C36,160 26,156 16,148").map { data ->
            val p = Path()
            for (part in data.split(' ')) {
                if (part[0].isLetter()) open = part[0]
                val (x, y) = part.trimStart('M', 'L', 'C').split(',').map { it.toFloat() }
                when (open) {
                    'M' -> p.moveTo(x, y)
                    'L' -> p.lineTo(x, y)
                    else -> { bend += x; bend += y; if (bend.size == 6) { p.cubicTo(bend[0], bend[1], bend[2], bend[3], bend[4], bend[5]); bend.clear() } }
                }
            }
            val measure = PathMeasure(p, false)
            val at = FloatArray(2)
            FloatArray(POINTS * 2).also { for (k in 0 until POINTS) { measure.getPosTan(measure.length * k / (POINTS - 1), at, null); it[2 * k] = at[0]; it[2 * k + 1] = at[1] } }
        }
    }
    private var open = 'M'
    private val bend = mutableListOf<Float>()
    private val inkLines = Array(4) { Path() }
    private val drawn = arrayOfNulls<String>(4)
    private fun Canvas.fluid(now: Moment) {
        for ((slot, i) in intArrayOf(0, 1, 3, 4).withIndex()) {
            val from = strokes[now.before[i] - '0']
            val to = strokes[now.time[i] - '0']
            val e = if (now.turning) settle(now.change * 1.3f - slot * .06f) else 1f
            // Between two minutes the line is the same, so its drawing is kept.
            val key = if (now.turning && from !== to) null else now.time[i].toString()
            if (key == null || drawn[slot] != key) {
                drawn[slot] = key
                val p = inkLines[slot]
                p.rewind()
                for (k in 0 until POINTS) {
                    val x = from[2 * k] + (to[2 * k] - from[2 * k]) * e
                    val y = from[2 * k + 1] + (to[2 * k + 1] - from[2 * k + 1]) * e
                    if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
            }
            save()
            translate(column(i, 152f) - 50, -80f)
            shift.setTranslate(-column(i, 152f), 0f)
            line(pearl, 19f, 1f, sweep(now).also { shift.postTranslate(now.t / 20f % 700, 0f); it.setLocalMatrix(shift) })
            drawPath(inkLines[slot], paint)
            restore()
        }
        fill(accent)
        val beat = 1 + .22f * exp(-(now.t % 1000) / 240f)
        drawCircle(0f, -30f, 9.5f * beat, paint)
        drawCircle(0f, 30f, 9.5f * beat, paint)
    }

    // ---------- Perímetro: the seconds run around the time ----------

    private val frame = PathMeasure()
    private val run = Path()
    private val head = FloatArray(2)
    private fun Canvas.perimeter(now: Moment) {
        if (frame.length == 0f) {
            path.rewind()
            // From the top centre, clockwise.
            path.moveTo(0f, -112f); path.lineTo(244f, -112f); path.arcTo(172f, -112f, 316f, 32f, -90f, 90f, false)
            path.lineTo(316f, 40f); path.arcTo(172f, -32f, 316f, 112f, 0f, 90f, false); path.lineTo(-244f, 112f)
            path.arcTo(-316f, -32f, -172f, 112f, 90f, 90f, false); path.lineTo(-316f, -40f); path.arcTo(-316f, -112f, -172f, 32f, 180f, 90f, false)
            path.close()
            frame.setPath(path, false)
        }
        val whole = floor(now.seconds)
        val tick = whole + glide((now.seconds - whole) * 3.2f)
        val part = (if (now.turning) 1 - glide(now.change) else tick / 60).coerceIn(0f, 1f)
        run.rewind(); frame.getSegment(0f, frame.length, run, true)
        drawPath(run, line(dim, 7f))
        if (part > .001f) {
            run.rewind(); frame.getSegment(0f, frame.length * part, run, true)
            drawPath(run, line(accent, 7f))
            frame.getPosTan(frame.length * part, head, null)
            val beat = exp(-(now.seconds - whole) * 4.5f)
            fill(accent, .22f + .2f * beat)
            drawCircle(head[0], head[1], 13f + 6 * beat, paint)
            fill(pearl)
            drawCircle(head[0], head[1], 7f, paint)
        }
        paint.letterSpacing = -.03f
        for ((text, alpha, y) in swap(now)) { fill(pearl, alpha); digit(text, 158f, 0f, y) }
        paint.letterSpacing = 0f
    }
    /** The old text leaves upwards while the new one comes. */
    private fun swap(now: Moment, way: Float = 26f) = if (!now.turning) listOf(Triple(now.time, 1f, 0f))
        else listOf(Triple(now.before, 1 - glide(now.change * 2.6f), -way * glide(now.change * 2.6f)),
            Triple(now.time, glide(now.change * 2.4f - .45f), way * (1 - glide(now.change * 1.8f - .5f))))

    // ---------- Camadas: big glass digits, one over the other ----------

    private val screen = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    private val hsv = FloatArray(3)
    private fun turned(tint: Int, degrees: Float): Int {
        Color.colorToHSV(tint, hsv)
        hsv[0] = (hsv[0] + degrees + 360) % 360
        hsv[1] = max(hsv[1], .5f)
        hsv[2] = 1f
        return Color.HSVToColor(hsv)
    }
    private fun Canvas.layers(now: Moment) {
        val tints = intArrayOf(turned(accent, -38f), accent, turned(accent, 34f), turned(accent, 68f))
        for ((slot, i) in intArrayOf(0, 1, 3, 4).withIndex()) {
            val sway = now.t / 1700f + slot * 1.5f
            val x = (slot - 1.5f) * 138 + (slot / 2 - .5f) * 26 + 4f * sin(sway)
            val y = 5f * cos(sway * .8f)
            val same = now.before[i] == now.time[i] || !now.turning
            val e = if (same) 1f else settle(now.change * 1.35f - slot * .08f)
            paint.xfermode = screen
            if (!same) { fill(tints[slot], .74f * (1 - glide(now.change * 2.4f))); digit(now.before[i].toString(), 292f, x, y + 130 * glide(now.change * 2.2f)) }
            fill(tints[slot], .74f * if (same) 1f else glide(now.change * 3 - .3f))
            digit(now.time[i].toString(), 292f, x, y - 140 * (1 - e))
            paint.xfermode = null
        }
    }

    // ---------- Por extenso ----------

    private fun Canvas.words(now: Moment) {
        val new = timeInWords(now.hour, now.minute)
        val old = timeInWords(now.before.take(2).toInt(), now.before.takeLast(2).toInt())
        paint.textAlign = Paint.Align.LEFT
        fun say(i: Int, from: String, to: String, tint: Int, most: Float, y: Float) {
            for (text in if (from != to && now.turning) listOf(from, to) else listOf(to)) {
                paint.textSize = most
                paint.letterSpacing = -.03f
                val width = paint.measureText(text)
                val size = min(most, most * 640 / width)
                val out = text !== to
                val e = if (from == to || !now.turning) 1f else if (out) 1 - glide(now.change * 2.8f - i * .12f) else glide(now.change * 2.2f - .8f - i * .16f)
                fill(tint, e)
                paint.textSize = size
                drawText(text, LEFT, y + (if (out) -22 else 22) * (1 - e), paint)
            }
        }
        say(0, old.first, new.first, 0xff8a8b96.toInt(), 38f, -78f)
        say(1, old.second, new.second, pearl, 96f, 10f)
        say(2, old.third, new.third, accent, 78f, 96f)
        paint.textAlign = Paint.Align.CENTER
        paint.letterSpacing = 0f
    }

    // ---------- Céu do dia: the sun and the moon cross the hours ----------

    private val glow = RadialGradient(0f, 0f, 74f, intArrayOf(-1, 0x66ffffff, 0), floatArrayOf(0f, .3f, 1f), Shader.TileMode.CLAMP)
    private fun Canvas.day(now: Moment) {
        val hour = now.hour + now.minute / 60f
        val sun = hour in 6f..18f
        val way = if (sun) (hour - 6) / 12 else ((hour + 6) % 24) / 12
        fun x(p: Float) = -318 + 636 * p
        fun y(p: Float) = 72 - 172 * sin(p * PI.toFloat())
        val low = sin(way * PI.toFloat())
        val tint = if (!sun) 0xffc9ccff.toInt() else if (low > .5f) 0xffffd46b.toInt() else 0xffff9d6e.toInt()
        if (!sun) for (i in 0 until 26) {
            val a = .25f + .75f * abs(sin(now.t / (900f + 700 * chance(i)) + i))
            fill(pearl, a)
            drawCircle(-330 + 660 * chance(i + 40), -118 + 80 * chance(i + 90), 1.3f + 1.4f * chance(i + 7), paint)
        }
        for ((from, to, color) in listOf(Triple(0f, 1f, dim), Triple(0f, way, tint))) {
            path.rewind()
            val n = max(1, (48 * (to - from)).roundToInt())
            for (k in 0..n) { val p = from + (to - from) * k / n; if (k == 0) path.moveTo(x(p), y(p)) else path.lineTo(x(p), y(p)) }
            drawPath(path, line(color, 4f))
        }
        line(dim, 4f)
        drawLine(-344f, 72f, 344f, 72f, paint)
        save()
        translate(x(way), y(way))
        val pulse = 1 + .07f * sin(now.t / 1100f)
        paint.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.MULTIPLY)
        save(); scale(pulse, pulse)
        drawCircle(0f, 0f, 74f, fill(-1, .8f, glow))
        restore()
        paint.colorFilter = null
        drawCircle(0f, 0f, 17f, fill(tint))
        if (!sun) { drawCircle(8f, -5f, 14f, fill(Color.BLACK, .82f)) }
        restore()
        paint.letterSpacing = -.03f
        for ((text, alpha, dy) in swap(now, 18f)) { fill(pearl, alpha); digit(text, 128f, 0f, 14f + dy) }
        paint.letterSpacing = 0f
        paint.textSize = 24f
        val name = when { hour < 6 -> "madrugada"; hour < 12 -> "manhã"; hour < 18 -> "tarde"; else -> "noite" }
        fill(tint, .9f)
        drawText(name, 0f, 110f, paint)
    }
    private companion object { const val POINTS = 76; const val DOT = 14f; const val LEFT = -316f }
}
