package br.com.lume

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.*

/**
 * What the ear notices in a song, taken from the bars of [MusicBackend.levels]: how strong each part of the sound is,
 * compared with how strong it has been in this song, and the beats of the drum. A quiet song moves as much as a loud one.
 */
class SoundMeter {
    companion object {
        /** Bars asked from the engine, from 23 Hz to 24 kHz. */
        const val BARS = 32
        /** Parts of the sound kept here, from the deepest to the highest. */
        const val PARTS = 12
        private val edges = intArrayOf(0, 2, 4, 6, 8, 10, 13, 16, 19, 22, 25, 28, 31)
        private const val MEMORY = 14f
        private const val APART = .24f
    }
    val parts = FloatArray(PARTS)
    var bass = 0f; private set
    var mid = 0f; private set
    var high = 0f; private set
    /** 1 on a beat, gone in about half a second. */
    var beat = 0f; private set
    // Below these a part is silence, not a quiet song: high sounds carry much less energy.
    private val floors = FloatArray(PARTS) { .10f * .82f.pow(it) }
    private val peaks = floors.copyOf()
    private var usual = 0f
    private var since = 1f

    private fun toward(from: Float, to: Float, seconds: Float, rise: Float, fall: Float) =
        from + (to - from) * (1 - exp(-seconds / if (to > from) rise else fall))

    /** Hears [count] bars after [seconds], or silence when there are none. Returns how strong the beat that starts now is, or 0. */
    fun hear(bars: FloatArray, count: Int, seconds: Float): Float {
        var low = 0f
        for (i in 0 until PARTS) {
            var most = 0f
            var sum = 0f
            for (b in edges[i] until edges[i + 1]) { val v = if (b < count) bars[b] else 0f; most = max(most, v); sum += v }
            val now = (most + sum / (edges[i + 1] - edges[i])) / 2
            peaks[i] = max(floors[i], max(now, peaks[i] * exp(-seconds / MEMORY)))
            val share = now / peaks[i]
            if (i < 3) low += share / 3
            parts[i] = toward(parts[i], share.pow(1.5f), seconds, .045f, .2f)
        }
        bass = (parts[0] + parts[1] + parts[2] + parts[3]) / 4
        mid = (parts[4] + parts[5] + parts[6] + parts[7]) / 4
        high = (parts[8] + parts[9] + parts[10] + parts[11]) / 4
        beat *= exp(-seconds / .22f)
        since += seconds
        val jump = low - usual
        usual = toward(usual, low, seconds, .3f, .3f)
        if (jump < .14f || low < .35f || since < APART) return 0f
        since = 0f
        return (.45f + jump).coerceAtMost(1f).also { beat = it }
    }
}

/** How often to draw: as often as asked while the frames come out on time, less often while the device is busy. */
class Pace(private val best: Long, private val worst: Long = best * 3) {
    var gap = best; private set
    var late = 0f; private set
    /** A frame that was asked for came out [delay] ms later. */
    fun drawn(delay: Long) {
        late += (delay.coerceAtMost(200) - late) * .12f
        gap = when {
            late > 26 -> (gap + 4).coerceAtMost(worst)
            late < 21 -> (gap - 2).coerceAtLeast(best)
            else -> gap
        }
    }
}

/**
 * The three colours a cover is made of, the strongest first. Dark and washed-out parts count little, each colour is
 * brightened to glow on a dark screen, and a cover of one colour gives its neighbours. Nothing is written in them, so
 * they stay purer than the colours of the theme.
 */
fun coverTones(pixels: IntArray): IntArray {
    val weight = FloatArray(24)
    val vivid = FloatArray(24)
    var total = 0f
    for (p in pixels) {
        val (hue, sat) = hueAndVivid(p)
        val w = sat * sat * maxOf(p shr 16 and 255, p shr 8 and 255, p and 255) / 255
        if (w == 0f) continue
        val slot = (hue / 15 + .5f).toInt() % 24
        weight[slot] += w; vivid[slot] += w * sat; total += w
    }
    // Black and white covers glow silver, a little cold and a little warm.
    if (total < pixels.size * .012f) return intArrayOf(0xffc9c7d6.toInt(), 0xff9fb0cc.toInt(), 0xffd6c3b4.toInt())
    val near = FloatArray(24) { weight[it] + .6f * (weight[(it + 1) % 24] + weight[(it + 23) % 24]) }
    val picked = mutableListOf<Int>()
    for (slot in near.indices.filter { weight[it] > total * .035f }.sortedByDescending { near[it] }) {
        if (picked.size < 3 && picked.all { val d = abs(it - slot); min(d, 24 - d) >= 3 }) picked += slot
    }
    val first = picked.first()
    fun tone(slot: Int, turn: Float = 0f) = pure((slot * 15f + turn + 360) % 360, (vivid[slot] / weight[slot]).coerceIn(.62f, .94f))
    return intArrayOf(tone(first), if (picked.size > 1) tone(picked[1]) else tone(first, 34f), if (picked.size > 2) tone(picked[2]) else tone(first, -30f))
}
private fun pure(hue: Float, vivid: Float): Int {
    fun channel(n: Int): Int { val k = (n + hue / 60) % 6; return (255 * (1 - vivid * minOf(k, 4 - k, 1f).coerceAtLeast(0f))).roundToInt() }
    return (255 shl 24) or (channel(5) shl 16) or (channel(3) shl 8) or channel(1)
}
fun coverTones(cover: Bitmap): IntArray {
    val small = Bitmap.createScaledBitmap(cover, 24, 24, true)
    val pixels = IntArray(24 * 24)
    small.getPixels(pixels, 0, 24, 0, 0, 24, 24)
    if (small !== cover) small.recycle()
    return coverTones(pixels)
}

/**
 * The background of the home screen while a song plays: lights in the colours of the cover that grow with the bass, the
 * voice and the cymbals, waves along the floor that follow each part of the sound, and a ring that leaves the face on
 * every beat. It listens to what the engine is sending to the speaker, never to the microphone.
 *
 * It covers the whole screen, so it is made to be cheap: one coarse mesh for the lights, one for the waves and one for
 * the sparks, each drawn at once, without gradients or blur.
 */
class Visualizer(context: Context, private val listen: (FloatArray) -> Int) : View(context) {
    companion object {
        /** The most a light covers the background, and how much of that is left behind the clock and the buttons. */
        const val STRONGEST = .52f
        const val BEHIND_TEXT = .4f
        private const val ENTER = .9f
        private const val TURN = 1.2f
        private const val FACE_Y = 215f
        /** A small device draws less, less often. */
        val compact = smallDevice
    }
    val pace = Pace(if (compact) 40L else 33L)
    private val meter = SoundMeter()

    /** A song is playing: the lights come in, and leave when it stops. */
    var playing = false
        set(value) { if (field != value) { field = value; wake() } }
    /** How much it shows, from 0 to 1: it steps back while someone talks or a window is open. */
    var calm = 1f
    /** Leaves the frames to something else that is moving. */
    var still = false
    /** Called with true when it covers everything behind it. */
    var covers: (Boolean) -> Unit = {}
    private var covering = false
    var presence = 0f; private set

    private var ear: Ear? = null
    private val heard = FloatArray(SoundMeter.BARS)
    private var count = 0
    @Volatile private var asked = 0L
    private var last = 0L
    private var clock = 0f
    private var ease = 1f
    private var rise = 0f

    private var from = tones(accent)
    private var aim = from
    private var turning = 1f
    private var known: Bitmap? = null
    /** Red, green and blue of the three tones now. */
    private val tint = FloatArray(9)

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; visibility = INVISIBLE; tag = "visualizer" }

    private fun tones(color: Int) = coverTones(intArrayOf(color))
    private fun mix(i: Int, shift: Int) = (from[i] shr shift and 255) + ((aim[i] shr shift and 255) - (from[i] shr shift and 255)) * Acting.ease(turning)

    /** Takes the colours of a cover. Between two songs, while there is none, the last ones stay. */
    fun follow(cover: Bitmap?) {
        if (cover == null || cover === known) return
        val first = known == null && presence == 0f
        known = cover
        from = IntArray(3) { i -> Color.rgb(mix(i, 16).toInt(), mix(i, 8).toInt(), mix(i, 0).toInt()) }
        aim = coverTones(cover)
        turning = if (first || !animated) 1f else 0f
        invalidate()
    }
    /** Shows it as it will be, for a screen that opens with the song already playing. */
    fun jump() { presence = if (playing) 1f else 0f; wake() }

    private fun wake() {
        if (!isAttachedToWindow) return
        if (playing || presence > 0f) {
            visibility = VISIBLE
            if (animated && ear == null && windowVisibility == VISIBLE) ear = Ear().also { it.start() }
            if (!animated) { presence = if (playing) 1f else 0f; if (!playing) rest() }
            invalidate()
        } else rest()
    }
    private fun rest() {
        ear?.on = false
        ear = null
        last = 0L
        visibility = INVISIBLE
        cover(false)
    }
    private fun cover(on: Boolean) { if (covering != on) { covering = on; covers(on) } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); wake() }
    override fun onDetachedFromWindow() { ear?.on = false; ear = null; super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(state: Int) {
        super.onWindowVisibilityChanged(state)
        if (state == VISIBLE) wake() else { ear?.on = false; ear = null; last = 0L; asked = 0L }
    }

    /** The engine shares its sound under the lock of the audio thread, so it is asked away from the screen's thread. */
    private inner class Ear : Thread("lume-visualizer") {
        @Volatile var on = true
        private val bars = FloatArray(SoundMeter.BARS)
        override fun run() {
            while (on) {
                val n = runCatching { listen(bars) }.getOrDefault(0)
                synchronized(heard) { bars.copyInto(heard); count = n }
                if (!still) {
                    if (asked == 0L) asked = SystemClock.uptimeMillis()
                    postInvalidateOnAnimation()
                }
                try { sleep(pace.gap) } catch (_: InterruptedException) { return }
            }
        }
    }

    // ---------- What it draws ----------

    private val columns = if (compact) 24 else 32
    private val rows = columns / 2
    private val meshAt = FloatArray((columns + 1) * (rows + 1) * 2) { i -> if (i % 2 == 0) i / 2 % (columns + 1) * 960f / columns else i / 2 / (columns + 1) * 480f / rows }
    /** From each corner of the mesh to the face. */
    private val away = FloatArray(meshAt.size / 2) { hypot(meshAt[2 * it] - 480, meshAt[2 * it + 1] - FACE_Y) }
    private val meshColor = IntArray(meshAt.size / 2)
    private val meshOrder = grid(columns, rows)
    private fun grid(across: Int, down: Int, copies: Int = 1) = ShortArray(across * down * 6 * copies) {
        val copy = it / (across * down * 6)
        val cell = it % (across * down * 6) / 6
        val corner = cell / across * (across + 1) + cell % across + copy * (across + 1) * (down + 1)
        (corner + intArrayOf(0, 1, across + 1, 1, across + 2, across + 1)[it % 6]).toShort()
    }
    private val lights = FloatArray(4 * 4)
    private val ringAt = FloatArray(2) { 9f }
    private val ringPower = FloatArray(2)
    private var ring = 0

    private val steps = if (compact) 40 else 60
    private val waveAt = FloatArray((steps + 1) * 3 * WAVES * 2)
    private val waveColor = IntArray(waveAt.size / 2)
    private val waveOrder = grid(steps, 2, WAVES)

    private val sparkAt = FloatArray(SPARKS * 8)
    private val sparkFrom = FloatArray(SPARKS * 8) { if (it % 2 == 0) (it / 2 % 2) * 16f else (it / 2 % 4 / 2) * 16f }
    private val sparkColor = IntArray(SPARKS * 4)
    private val sparkOrder = ShortArray(SPARKS * 6) { (it / 6 * 4 + intArrayOf(0, 1, 2, 1, 3, 2)[it % 6]).toShort() }
    private val plain = Paint().apply { color = Color.WHITE }
    private val spark = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        val dot = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        Canvas(dot).drawCircle(8f, 8f, 7f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(8f, 8f, 7f, intArrayOf(-1, 0xb0ffffff.toInt(), 0xffffff), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP)
        })
        shader = BitmapShader(dot, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    private fun chance(i: Int) = (sin(i * 127.1) * 43758.5453).let { (it - floor(it)).toFloat() }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        if (asked > 0) { pace.drawn(now - asked); asked = 0 }
        val dt = if (last == 0L) .033f else ((now - last) / 1000f).coerceIn(0f, .25f)
        last = now
        advance(dt)
        if (presence <= 0f && !playing) { post { if (!playing && presence <= 0f) rest() }; return }
        val k = width / 960f
        c.save()
        c.scale(k, k)
        mesh(c)
        waves(c)
        if (animated) sparks(c)
        c.restore()
        (presence >= 1f).let { if (it != covering) post { cover(it && presence >= 1f) } }
    }

    private fun advance(dt: Float) {
        if (!animated) { for (i in 0 until 9) tint[i] = mix(i / 3, 16 - i % 3 * 8); return }
        clock += dt
        presence = (presence + if (playing) dt / ENTER else -dt / ENTER).coerceIn(0f, 1f)
        turning = (turning + dt / TURN).coerceAtMost(1f)
        ease += (calm - ease) * (1 - exp(-dt / .25f))
        for (i in 0 until 9) tint[i] = mix(i / 3, 16 - i % 3 * 8)
        val hit = synchronized(heard) { meter.hear(heard, if (playing) count else 0, dt) }
        for (i in 0..1) ringAt[i] += dt
        if (hit > 0) { ring = 1 - ring; ringAt[ring] = 0f; ringPower[ring] = hit }
        rise += dt * (.05f + .16f * meter.mid + .22f * meter.beat)
    }

    private fun light(i: Int, x: Float, y: Float, radius: Float, strength: Float) {
        lights[4 * i] = x; lights[4 * i + 1] = y; lights[4 * i + 2] = 1 / (radius * radius); lights[4 * i + 3] = strength
    }
    private fun mesh(c: Canvas) {
        val t = clock
        val bass = meter.bass; val mid = meter.mid; val high = meter.high; val beat = meter.beat
        light(0, 480 + 370 * sin(t / 11), 420 + 40 * cos(t / 13), 430 + 170 * bass, (.28f + .5f * bass) * ease)
        light(1, 480 - 390 * sin(t / 9 + .7f), 300 + 130 * cos(t / 12 + 1), 390 + 150 * mid, (.24f + .46f * mid) * ease)
        light(2, 480 + 330 * cos(t / 14 + 2), 110 + 80 * sin(t / 8), 350 + 150 * high, (.18f + .44f * high) * ease)
        light(3, 480f, FACE_Y, 210 + 90 * bass + 120 * beat, (.12f + .16f * bass + .42f * beat) * ease)
        val base = bg
        val r0 = Color.red(base).toFloat(); val g0 = Color.green(base).toFloat(); val b0 = Color.blue(base).toFloat()
        val a = (255 * presence).roundToInt() shl 24
        val reach = FloatArray(2) { 90 + 640 * (1 - exp(-ringAt[it] / .55f)) }
        val push = FloatArray(2) { ringPower[it] * .5f * exp(-ringAt[it] / .32f) * ease }
        for (i in meshColor.indices) {
            val x = meshAt[2 * i]; val y = meshAt[2 * i + 1]
            var rest = 1f
            var sum = 0f; var r = 0f; var g = 0f; var b = 0f
            for (l in 0 until 6) {
                val w: Float
                val tone: Int
                if (l < 4) {
                    val dx = x - lights[4 * l]; val dy = y - lights[4 * l + 1]
                    val near = 1 - (dx * dx + dy * dy) * lights[4 * l + 2]
                    if (near <= 0) continue
                    w = near * near * lights[4 * l + 3]
                    tone = l % 3 * 3
                } else {
                    if (push[l - 4] < .01f) continue
                    val near = 1 - abs(away[i] - reach[l - 4]) / 110
                    if (near <= 0) continue
                    w = near * near * push[l - 4]
                    tone = 3
                }
                rest *= 1 - w.coerceAtMost(.95f)
                // Squared, so that where two meet the stronger keeps its colour instead of both turning brown.
                val own = w * w
                sum += own; r += own * tint[tone]; g += own * tint[tone + 1]; b += own * tint[tone + 2]
            }
            if (sum <= 0) { meshColor[i] = a or (base and 0xffffff); continue }
            val top = BEHIND_TEXT + (1 - BEHIND_TEXT) * ((y - 60) / 120).coerceIn(0f, 1f)
            val part = (1 - rest) * STRONGEST * top
            meshColor[i] = a or ((r0 + (r / sum - r0) * part).toInt() shl 16) or ((g0 + (g / sum - g0) * part).toInt() shl 8) or (b0 + (b / sum - b0) * part).toInt()
        }
        c.drawVertices(Canvas.VertexMode.TRIANGLES, meshAt.size, meshAt, 0, null, 0, meshColor, 0, meshOrder, 0, meshOrder.size, plain)
    }

    /** The parts of the sound rounded by their neighbours, so that a wave has no steps. */
    private val smooth = FloatArray(SoundMeter.PARTS)
    private fun soften() {
        val p = meter.parts
        for (i in smooth.indices) {
            fun at(n: Int) = p[n.coerceIn(0, SoundMeter.PARTS - 1)]
            smooth[i] = .3f * at(i) + .22f * (at(i - 1) + at(i + 1)) + .13f * (at(i - 2) + at(i + 2))
        }
    }
    private fun part(at: Float): Float {
        val p = at.coerceIn(0f, SoundMeter.PARTS - 1f)
        val i = p.toInt().coerceAtMost(SoundMeter.PARTS - 2)
        return smooth[i] + (smooth[i + 1] - smooth[i]) * (p - i)
    }
    /** The deep sounds rise at both sides and the high ones in the middle, so that the pill stays clear. */
    private fun waves(c: Canvas) {
        val t = clock
        soften()
        var v = 0
        for (j in 0 until WAVES) {
            val tone = 3 * j
            fun lifted(i: Int) = (tint[tone + i] + (255 - tint[tone + i]) * .08f).toInt()
            val color = (lifted(0) shl 16) or (lifted(1) shl 8) or lifted(2)
            val strong = presence * (.35f + .65f * ease) * (.34f - .05f * j)
            val crest = ((255 * strong).toInt() shl 24) or color
            val foot = ((255 * strong * .16f).toInt() shl 24) or color
            for (row in 0..2) for (s in 0..steps) {
                val x = 960f * s / steps
                val q = abs(x - 480) / 480
                val sway = sin(x / 150 + t * (.8f + .25f * j) + j * 2f)
                val sound = part((1 - q) * (SoundMeter.PARTS - 1) + .8f * sway + .7f * j)
                val height = ease * (18 + 10 * j + 9 * sway + (170 - 34 * j) * (.42f + .58f * q) * sound)
                waveAt[2 * v] = x
                waveAt[2 * v + 1] = when (row) { 0 -> 480 - height - 30 - .3f * height; 1 -> 480 - height; else -> 484f }
                waveColor[v] = when (row) { 0 -> color; 1 -> crest; else -> foot }
                v++
            }
        }
        c.drawVertices(Canvas.VertexMode.TRIANGLES, waveAt.size, waveAt, 0, null, 0, waveColor, 0, waveOrder, 0, waveOrder.size, plain)
    }

    /** Sparks that climb with the voice and shine with the cymbals. */
    private fun sparks(c: Canvas) {
        for (i in 0 until SPARKS) {
            val p = (rise * (.5f + chance(i)) + chance(i + 60)) % 1f
            val x = 960 * chance(i + 5) + 16 * sin(clock * (.6f + chance(i + 30)) + i)
            val y = 490 - 400 * p
            val size = (3f + 5f * chance(i + 9)) * (1 + .5f * meter.high)
            val bright = (.12f + .88f * meter.high) * (.55f + .45f * sin(clock * (2 + 3 * chance(i + 80)) + i)) * min(1f, p * 7) * (1 - p) * presence * ease
            val tone = i % 3 * 3
            val tinted = ((255 * bright.coerceIn(0f, 1f)).toInt() shl 24) or ((150 + .41f * tint[tone]).toInt() shl 16) or ((150 + .41f * tint[tone + 1]).toInt() shl 8) or (150 + .41f * tint[tone + 2]).toInt()
            for (v in 0..3) {
                sparkAt[8 * i + 2 * v] = x + if (v % 2 == 0) -size else size
                sparkAt[8 * i + 2 * v + 1] = y + if (v < 2) -size else size
                sparkColor[4 * i + v] = tinted
            }
        }
        c.drawVertices(Canvas.VertexMode.TRIANGLES, sparkAt.size, sparkAt, 0, sparkFrom, 0, sparkColor, 0, sparkOrder, 0, sparkOrder.size, spark)
    }
}
private const val WAVES = 3
private const val SPARKS = 34
