package br.com.lume

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.*

// The pill: one rounded rectangle at the bottom of the home screen that hears, answers and follows
// what is going on. DESIGN.md, "Pílula dinâmica", has the sizes and what each state means.

const val PILL = 72
const val WINDOW_W = 720
const val WINDOW_H = 240
/** Where everything at the bottom of the home screen ends: with the shortcuts hidden, and above them. */
const val FLOOR = 456
const val ABOVE_STRIP = 372

// ---------- Springs ----------

enum class Motion(val w: Double, val z: Double) { OPEN(13.0, .74), CLOSE(18.0, 1.0), FADE(30.0, 1.0) }

/**
 * A damped spring in closed form. Interrupted, it goes on from its current position and speed, so nothing
 * jumps back. It rests once it is within [unit] of the target.
 */
class Spring(start: Float, private val unit: Float = .4f) {
    var x = start
        private set
    var to = start
        private set
    var moving = false
        private set
    private var v = 0.0
    private var x0 = 0.0
    private var v0 = 0.0
    private var t0 = 0L
    private var motion = Motion.OPEN

    fun jump(value: Float) { x = value; to = value; v = 0.0; moving = false }
    /** Follows a finger: no target until [go]. */
    fun hold(value: Float) { x = value; to = Float.NaN; v = 0.0; moving = false }
    fun go(target: Float, now: Long, how: Motion) {
        if (abs(target - to) < unit / 100) return
        sample(now)
        motion = how
        x0 = x.toDouble(); v0 = v; t0 = now; to = target; moving = true
    }
    fun sample(now: Long) {
        if (!moving) return
        val t = (now - t0).coerceAtLeast(0) / 1000.0
        val a = x0 - to
        val w = motion.w
        val z = motion.z
        val d: Double
        if (z < 1) {
            val q = w * sqrt(1 - z * z)
            val b = (v0 + z * w * a) / q
            val e = exp(-z * w * t)
            d = e * (a * cos(q * t) + b * sin(q * t))
            v = e * ((b * q - z * w * a) * cos(q * t) - (a * q + z * w * b) * sin(q * t))
        } else {
            val b = v0 + w * a
            val e = exp(-w * t)
            d = (a + b * t) * e
            v = (b - w * (a + b * t)) * e
        }
        x = (to + d).toFloat()
        if (t > .1 && abs(d) < unit && abs(v) < unit * 12) jump(to)
    }
}

// ---------- What is going on ----------

enum class LiveKind(val title: String, val icon: Int) {
    MUSIC("Música", R.drawable.ic_music), TIMER("Timer", R.drawable.ic_hourglass), WATCH("Cronômetro", R.drawable.ic_timer),
    ALARM("Alarme", R.drawable.ic_alarm), REMINDER("Lembrete", R.drawable.ic_notifications_none),
    AGENT("Agente", R.drawable.ic_agent)
}
/** Something the pill follows. [soon]: a running timer with less than ten seconds left, or an agent that waits for an answer. */
data class Live(val id: String, val kind: LiveKind, val soon: Boolean = false)

/** The pill takes the first, the bubbles the rest: a timer about to ring, the one last picked or created, then by kind. */
fun liveOrder(items: List<Live>, picked: String?): List<Live> =
    items.withIndex().sortedWith(compareBy({ if (it.value.soon) -2 else if (it.value.id == picked) -1 else it.value.kind.ordinal }, { it.index }))
        .map { it.value }

/** Time left, as short as it can be read: 08:42, or 1:08:42. */
fun span(ms: Long): String {
    val sec = (ms.coerceAtLeast(0) + 999) / 1000
    return if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%02d:%02d".format(sec / 60, sec % 60)
}
/** The same for a bubble, which has room for five characters. */
fun shortSpan(ms: Long): String {
    val sec = (ms.coerceAtLeast(0) + 999) / 1000
    return if (sec >= 3600) "%dh%02d".format(sec / 3600, sec / 60 % 60) else "%d:%02d".format(sec / 60, sec % 60)
}

/** What the outline says. Every shape uses it the same way; see "O contorno fala" in DESIGN.md. */
sealed interface Ring {
    object None : Ring
    /** A share from 0 to 1: the song's position, the time left, the stopwatch's minute. */
    data class Part(val value: Float) : Ring
    /** Listening: whole, stronger with the voice. */
    data class Voice(val level: Float) : Ring
    /** Thinking: a stretch of light that goes around. */
    data class Run(val at: Float) : Ring
}

// ---------- The shape ----------

enum class Anchor { BOTTOM, CENTER }

/**
 * What a shape shows. [layer] is laid out at [w] × [h] once and never measured again: the shape grows around
 * it. The [hero] number and the cover stay in place when the [subject] does, and only change size.
 */
class PillContent(val key: String, val subject: String, val layer: FrameLayout, val w: Int, val h: Int,
                  val anchor: Anchor = Anchor.BOTTOM, val cover: Boolean = false, val hero: (() -> String)? = null,
                  val right: View? = null, val refresh: () -> Unit = {})

/**
 * The rounded rectangle itself: pill, bubble or window. Its bounds change on every frame without a layout
 * pass, so its children keep fixed sizes and only move.
 */
class PillShape(context: Context) : FrameLayout(context) {
    private class Slot(context: Context, val w: Int, val h: Int, val anchor: Anchor, val right: View?) : FrameLayout(context)

    val cx = Spring(480f)
    val bottom = Spring(FLOOR.toFloat())
    val w = Spring(PILL.toFloat())
    val h = Spring(PILL.toFloat())
    val size = Spring(.3f, .004f)
    val shown = Spring(0f, .01f)
    private val coverAlpha = Spring(0f, .01f)
    private val springs = listOf(cx, bottom, w, h, size, shown, coverAlpha)
    val moving get() = springs.any { it.moving }

    var content: PillContent? = null
        private set
    private var slot: Slot? = null
    private var hero: TextView? = null
    var fill = 0
        set(value) { if (field != value) { field = value; background = tile(value, 36) } }
    var ring: Ring = Ring.None
        set(value) { if (field != value) { field = value; invalidate() } }
    var artwork: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            art = value?.let(::square)
            invalidate()
        }
    private var art: BitmapShader? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; strokeCap = Paint.Cap.ROUND }
    private val outline = Path()
    private val piece = Path()
    private val measure = PathMeasure()
    private val matrix = Matrix()
    private var outlined = 0L
    private val note = context.getDrawable(R.drawable.ic_music)!!.mutate()

    init {
        fill = panel
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) = o.setRoundRect(0, 0, view.width, view.height, 36f)
        }
        visibility = INVISIBLE
        setWillNotDraw(false)
    }

    /** Aims every part at once. Null leaves a part as it is. */
    fun go(now: Long, how: Motion?, cx: Float? = null, bottom: Float? = null, w: Float? = null, h: Float? = null, size: Float? = null, shown: Float? = null) {
        fun Spring.aim(value: Float?, motion: Motion?) { if (value != null) { if (motion == null) jump(value) else go(value, now, motion) } }
        this.cx.aim(cx, how); this.bottom.aim(bottom, how); this.w.aim(w, how); this.h.aim(h, how); this.size.aim(size, how)
        this.shown.aim(shown, if (how == null) null else Motion.FADE)
    }

    /** Moves to where the springs are now. */
    fun place(now: Long) {
        springs.forEach { it.sample(now) }
        val wide = w.x.roundToInt().coerceAtLeast(1)
        val high = h.x.roundToInt().coerceAtLeast(1)
        val left = (cx.x - w.x / 2).roundToInt()
        val end = bottom.x.roundToInt()
        setLeftTopRightBottom(left, end - high, left + wide, end)
        pivotX = wide / 2f
        pivotY = high / 2f
        scaleX = size.x.coerceAtLeast(0f)
        scaleY = scaleX
        alpha = shown.x.coerceIn(0f, 1f)
        visibility = if (shown.x < .01f && !shown.moving) INVISIBLE else VISIBLE
        for (i in 0 until childCount) (getChildAt(i) as? Slot)?.let { settle(it) }
        hero?.let { number ->
            val p = (h.x - PILL) / (WINDOW_H - PILL)
            val scale = (.25f + .75f * p).coerceAtLeast(.1f)
            number.scaleX = scale
            number.scaleY = scale
            number.translationX = 72 - 50 * p
            number.translationY = h.x - 96 - (36 + 40 * p)
        }
        invalidateOutline()
        invalidate()
    }
    private fun settle(slot: Slot) {
        slot.translationY = if (slot.anchor == Anchor.BOTTOM) h.x - slot.h else (h.x - slot.h) / 2
        slot.right?.translationX = w.x - slot.w
    }

    /** Swaps what is inside: the old fades out before the shape gets there, the new comes in after it. */
    fun show(next: PillContent, enter: Boolean = true) {
        val before = content
        if (before?.key == next.key) return
        content = next
        slot?.let(::leave)
        val same = before != null && before.subject == next.subject
        val number = hero
        if (number != null && (!same || next.hero == null)) { leave(number); hero = null }
        if (next.hero != null && hero == null) {
            hero = label("", Type.NUMBER, 0, 0, 480).apply {
                pivotX = 0f
                // The line box is 96 px; the view is taller, so no digit is cut.
                pivotY = 96f - (layoutParams as LayoutParams).topMargin
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                if (enter && animated) { alpha = 0f; animate().alpha(1f).setStartDelay(80).setDuration(ENTER).start() }
            }
        }
        val now = SystemClock.uptimeMillis()
        val cover = if (next.cover) 1f else 0f
        if (enter && animated && same) coverAlpha.go(cover, now, Motion.FADE) else if (next.cover && enter && animated) {
            coverAlpha.jump(0f); coverAlpha.go(1f, now, Motion.FADE)
        } else coverAlpha.jump(cover)
        val holder = Slot(context, next.w, next.h, next.anchor, next.right)
        place(holder, 0, 0, next.w, next.h)
        holder.place(next.layer, 0, 0, next.w, next.h)
        slot = holder
        settle(holder)
        if (enter) next.layer.enter(80)
        refresh()
    }
    /** Nothing to show any more. What was there fades with the shape. */
    fun empty() {
        if (content == null) return
        content = null
        slot?.let(::leave)
        hero?.let(::leave)
        slot = null
        hero = null
        ring = Ring.None
        coverAlpha.jump(0f)
    }
    private fun leave(view: View) {
        fun quiet(v: View) {
            v.isClickable = false
            v.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if (v is FrameLayout) for (i in 0 until v.childCount) quiet(v.getChildAt(i))
        }
        quiet(view)
        view.animate().cancel()
        if (animated && shown.x > .05f) view.animate().alpha(0f).setStartDelay(0).setDuration(EXIT).withEndAction { removeView(view) }.start()
        else removeView(view)
    }
    fun refresh() {
        val current = content ?: return
        current.hero?.let { value -> val text = value(); hero?.let { if (it.text != text) it.text = text } }
        current.refresh()
    }

    // The cover is a 48 px disc in the pill and a 216 px picture in the window: always the height minus 24.
    private fun square(source: Bitmap): BitmapShader? = runCatching {
        val side = minOf(source.width, source.height)
        val soft = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
        val out = Bitmap.createBitmap(216, 216, Bitmap.Config.ARGB_8888)
        val from = Rect((source.width - side) / 2, (source.height - side) / 2, (source.width + side) / 2, (source.height + side) / 2)
        Canvas(out).drawBitmap(soft, from, Rect(0, 0, 216, 216), Paint(Paint.FILTER_BITMAP_FLAG))
        out.setHasMipMap(true)
        BitmapShader(out, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }.getOrNull()

    override fun dispatchDraw(c: Canvas) {
        if (coverAlpha.x > .01f) {
            val side = h.x - 24
            val shader = art
            if (shader != null) {
                matrix.setScale(side / 216f, side / 216f)
                matrix.postTranslate(12f, 12f)
                shader.setLocalMatrix(matrix)
                paint.color = white
                paint.shader = shader
            } else { paint.shader = null; paint.color = raised }
            val alpha = (255 * coverAlpha.x.coerceIn(0f, 1f)).toInt()
            paint.alpha = alpha
            c.drawRoundRect(12f, 12f, 12 + side, 12 + side, 24f, 24f, paint)
            if (shader == null) {
                val half = side * .25f
                val at = 12 + side / 2
                note.setTint(accent)
                note.alpha = alpha
                note.setBounds((at - half).toInt(), (at - half).toInt(), (at + half).toInt(), (at + half).toInt())
                note.draw(c)
            }
            paint.shader = null
        }
        super.dispatchDraw(c)
        val ring = ring
        if (ring == Ring.None) return
        trace()
        val length = measure.length
        fun segment(from: Float, to: Float) {
            piece.rewind()
            if (from >= 0) measure.getSegment(from * length, minOf(to, 1f) * length, piece, true)
            if (to > 1f) measure.getSegment(0f, (to - 1f) * length, piece, from < 0)
            c.drawPath(piece, stroke)
        }
        when (ring) {
            is Ring.Part -> {
                stroke.color = raised
                c.drawPath(outline, stroke)
                stroke.color = accent
                if (ring.value > .998f) c.drawPath(outline, stroke) else if (ring.value > .002f) segment(0f, ring.value)
            }
            is Ring.Voice -> {
                stroke.color = accent
                stroke.alpha = (255 * (.3f + .7f * ring.level.coerceIn(0f, 1f))).toInt()
                c.drawPath(outline, stroke)
            }
            is Ring.Run -> {
                stroke.color = accent
                val at = ring.at - floor(ring.at)
                segment(at, at + .17f)
            }
            Ring.None -> Unit
        }
    }
    /** The outline starts in the middle of the top edge and runs clockwise. */
    private fun trace() {
        val key = width.toLong() shl 32 or height.toLong()
        if (outlined == key) return
        outlined = key
        val o = 1.5f
        val r = minOf(36f, minOf(width, height) / 2f) - o
        val x = width - o
        val y = height - o
        outline.rewind()
        outline.moveTo(width / 2f, o)
        outline.lineTo(x - r, o)
        outline.arcTo(x - 2 * r, o, x, o + 2 * r, -90f, 90f, false)
        outline.lineTo(x, y - r)
        outline.arcTo(x - 2 * r, y - 2 * r, x, y, 0f, 90f, false)
        outline.lineTo(o + r, y)
        outline.arcTo(o, y - 2 * r, o + 2 * r, y, 90f, 90f, false)
        outline.lineTo(o, o + r)
        outline.arcTo(o, o, o + 2 * r, o + 2 * r, 180f, 90f, false)
        outline.close()
        measure.setPath(outline, false)
    }

    // ---------- Dragging: down closes a window, up opens the pill ----------

    /** Called with the vertical distance while the finger moves, and once more when it lifts. */
    var drag: ((Float, Boolean) -> Unit)? = null
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (drag == null) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                val dy = e.rawY - downY
                if (!dragging && abs(dy) > 12 * factor && abs(dy) > abs(e.rawX - downX)) dragging = true
            }
        }
        return dragging
    }
    // The stage is scaled on screens that are not 960 × 480.
    private val factor get() = (rootView.width / 960f).coerceAtLeast(.1f).let { minOf(it, rootView.height / 480f) }
    @android.annotation.SuppressLint("ClickableViewAccessibility") // Every drag has a button that does the same.
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val move = drag ?: return content != null
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(e.rawY - downY) > 12 * factor) dragging = true
                if (dragging) move((e.rawY - downY) / factor, false)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) move(if (e.actionMasked == MotionEvent.ACTION_UP) (e.rawY - downY) / factor else 0f, true)
                dragging = false
            }
        }
        return content != null
    }
}

// ---------- Speech ----------

/**
 * What the Lume hears: five bars that follow the voice and the words as they are recognized. A new word rises
 * 6 px into place. The last one stays dimmer until the next arrives, because it can still change. Up to two
 * lines show; older ones scroll away.
 */
class Hearing(context: Context, private val icon: Int? = null) : View(context) {
    companion object { const val W = 684; const val H = 108; private const val WRAP = 576f; private const val LINE = 32 }
    private class Word(val text: String, var born: Long) { var x = 0f; var line = 0 }
    private var words = emptyList<Word>()
    private val text = TextView(context).apply { type(Type.HEADLINE) }.paint.apply { isAntiAlias = true }
    private val space = text.measureText(" ")
    private val rise = text.fontMetrics.let { (LINE - (it.descent - it.ascent)) / 2 - it.ascent }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val picture = icon?.let { context.getDrawable(it)!!.mutate().apply { setTint(accent) } }
    private val scroll = Spring(0f)
    var level = 0f
    /** No words yet, or words still being understood: shown dimmer. */
    var dim = true
        set(value) { if (field != value) { field = value; changed = SystemClock.uptimeMillis(); invalidate() } }
    var thinking = false
        set(value) { if (field != value) { field = value; invalidate() } }
    var guessing = false
    private var changed = 0L
    var wide = 0
        private set
    var lines = 1
        private set
    var said = ""
        private set
    val moving get() = scroll.moving || SystemClock.uptimeMillis() - changed < ENTER + 40

    fun say(value: String, enter: Boolean = true) {
        if (value == said) return
        said = value
        contentDescription = value
        val now = SystemClock.uptimeMillis()
        changed = now
        val old = words
        words = value.split(" ").filter { it.isNotEmpty() }.mapIndexed { i, word ->
            Word(word, if (!enter) 0 else old.getOrNull(i)?.takeIf { it.text == word || i < old.lastIndex }?.born ?: now)
        }
        var x = 0f
        var line = 0
        var widest = 0f
        for (word in words) {
            val w = text.measureText(word.text)
            if (x > 0 && x + w > WRAP) { x = 0f; line++ }
            word.x = x
            word.line = line
            widest = maxOf(widest, minOf(x + w, WRAP))
            x += w + space
        }
        wide = ceil(widest).toInt()
        lines = line + 1
        val up = maxOf(0, lines - 2) * LINE.toFloat()
        if (animated && enter) scroll.go(up, now, Motion.CLOSE) else scroll.jump(up)
        invalidate()
    }
    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val middle = height / 2f
        if (picture != null) {
            picture.setBounds(20, (middle - 16).toInt(), 52, (middle + 16).toInt())
            picture.draw(c)
        } else for (i in 0..4) {
            val swing = if (animated) sin(now / 95.0 + i * 1.7).toFloat() else 0f
            val high = 32 * (if (thinking) .125f else level * (.55f + .45f * swing) * floatArrayOf(.55f, .85f, 1f, .8f, .5f)[i]).coerceAtLeast(.125f)
            val x = 18f + i * 8
            c.drawRoundRect(x, middle - high / 2, x + 4, middle + high / 2, 2f, 2f, bar)
        }
        scroll.sample(now)
        val shown = minOf(lines, 2)
        val top = middle - shown * LINE / 2f
        c.save()
        c.clipRect(PILL.toFloat(), top - 4, width.toFloat(), top + shown * LINE + 4)
        val settled = if (animated) ((now - changed) / ENTER.toFloat()).coerceIn(0f, 1f) else 1f
        words.forEachIndexed { i, word ->
            val age = if (animated && word.born > 0) ((now - word.born) / EXIT.toFloat()).coerceIn(0f, 1f) else 1f
            val ease = 1 - (1 - age) * (1 - age)
            text.color = if (dim) blend(white, muted, settled) else if (guessing && i == words.lastIndex) muted else white
            text.alpha = (255 * ease).toInt()
            c.drawText(word.text, PILL + word.x, top + rise + word.line * LINE - scroll.x + 6 * (1 - ease), text)
        }
        c.restore()
        if (moving) postInvalidateOnAnimation()
    }
}

/** Fifteen rising steps, dragged to set the volume. */
class VolumeSteps(context: Context, lit: Int, private val pick: (Int) -> Unit) : View(context) {
    companion object { const val COUNT = 15 }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shown = lit
    private var target = lit
    /** Each step the volume passes, while it climbs. */
    var passing: (Int) -> Unit = {}
    private val climb = object : Runnable {
        override fun run() {
            if (shown == target) return
            shown += if (target > shown) 1 else -1
            invalidate()
            passing(shown)
            if (shown != target) postDelayed(this, 28)
        }
    }
    init { contentDescription = "Volume"; isFocusable = true }
    fun set(value: Int, delay: Long = 0) {
        target = value.coerceIn(0, COUNT)
        removeCallbacks(climb)
        if (animated) postDelayed(climb, delay) else { shown = target; invalidate(); passing(shown) }
    }
    override fun onDraw(c: Canvas) {
        for (i in 0 until COUNT) {
            val high = 10 + 32f * (i + 1) / COUNT
            paint.color = if (i < shown) accent else raised
            c.drawRoundRect(4f + i * 16, 50 - high, 14f + i * 16, 50f, 5f, 5f, paint)
        }
    }
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
        if (e.actionMasked == MotionEvent.ACTION_CANCEL) return true
        val value = (e.x / width * COUNT).roundToInt().coerceIn(0, COUNT)
        if (value != shown || value != target) {
            removeCallbacks(climb)
            shown = value
            target = value
            invalidate()
            passing(value)
            pick(value)
        }
        return true
    }
}

/** Behind a ringing window: its shape grows and fades, over and over. */
class Halo(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private var since = 0L
    /** Waits for the window to finish opening. */
    fun beat(on: Boolean) {
        if (on == (visibility == VISIBLE)) return
        since = SystemClock.uptimeMillis() + 420
        visibility = if (on) VISIBLE else INVISIBLE
    }
    override fun onDraw(c: Canvas) {
        if (!animated) return
        if (SystemClock.uptimeMillis() < since) { postInvalidateDelayed(since - SystemClock.uptimeMillis()); return }
        val p = ((SystemClock.uptimeMillis() - since) % 1400) / 1400f
        val out = 1 - (1 - p) * (1 - p)
        val w = WINDOW_W * (1 + .05f * out) / 2
        val h = WINDOW_H * (1 + .16f * out) / 2
        paint.alpha = (127 * (1 - p)).toInt()
        c.drawRoundRect(width / 2f - w, height / 2f - h, width / 2f + w, height / 2f + h, 36f, 36f, paint)
        postInvalidateOnAnimation()
    }
}
