package br.com.lume

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout

/** The light of the date on both sides of the background. It never changes, so it costs nothing while the rest moves. */
internal class FestiveHaze(context: Context) : View(context) {
    private val ink = Paint(Paint.DITHER_FLAG)
    private var picture: Bitmap? = null
    var scene: FestiveScene? = null
        set(value) {
            field = value
            // One picture, because the lights that move over it make it be drawn again and again.
            picture = value?.sides?.let { (left, right) -> Bitmap.createBitmap(960, 480, Bitmap.Config.ARGB_8888).also {
                val c = Canvas(it)
                for (shader in listOf(blob(-20f, 430f, left), blob(980f, 430f, right), blob(150f, -120f, left, 330f, 0x4C), blob(810f, -120f, right, 330f, 0x4C))) { ink.shader = shader; c.drawPaint(ink) }
            } }
            invalidate()
        }
    private fun blob(x: Float, y: Float, color: Int, r: Float = 460f, a: Int = 0x88) =
        RadialGradient(x, y, r, intArrayOf(color or (a shl 24), color or (a * 45 / 100 shl 24), color), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
    override fun onDraw(c: Canvas) { picture?.let { c.drawBitmap(it, 0f, 0f, null) } }
}

/** What moves on one side of the screen: the lights of the date. */
internal class FestiveSide(context: Context, private val right: Boolean) : View(context) {
    private val pencil = Pencil()
    private var art: Bitmap? = null
    var scene: FestiveScene? = null
        set(value) { if (field !== value) { field = value; art = null; invalidate() } }
    var time = 0f
    var plain = false

    override fun onDraw(c: Canvas) {
        val scene = scene ?: return
        val still = art ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { pencil.c = Canvas(it); scene.sideArt(pencil, right); art = it }
        c.drawBitmap(still, 0f, 0f, pencil.fill(0xFFFFFF))
        pencil.c = c
        scene.sideLive(pencil, right, time, plain)
    }
}

/** The ornament, in the corner across from the microphone. */
internal class FestiveMark(context: Context) : View(context) {
    private var pencil = Pencil()
    private var art: Bitmap? = null
    var scene: FestiveScene? = null
        set(value) {
            if (field === value) return
            field = value
            art = null
            pencil = Pencil()
            invalidate()
        }
    var time = 0f

    override fun onDraw(c: Canvas) {
        val scene = scene ?: return
        val size = width / FestiveScene.SIZE.toFloat()
        val still = art ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { pencil.c = Canvas(it).apply { scale(size, size) }; scene.art(pencil); art = it }
        c.drawBitmap(still, 0f, 0f, pencil.fill(0xFFFFFF))
        c.scale(size, size)
        pencil.c = c
        scene.live(pencil, time)
    }
}

/**
 * The date being celebrated on the home screen. It all rests while anything else moves, and on the Lume Device the two sides take
 * turns, so that each frame redraws only a quarter of the screen.
 */
internal class Festive(private val app: MainActivity, root: FrameLayout) {
    companion object {
        const val PREVIEW = 20_000L
        /** A date that the person asked to see, until when, on the clock that counts since the device started. */
        var asked: Holiday? = null
        var until = 0L
        fun preview(day: Holiday) { asked = day; until = SystemClock.elapsedRealtime() + PREVIEW }
        /** Where the ornament stands: right above the shortcuts, or down on the line of the microphone without them. */
        const val MARK = 192
        private const val TOP = 374 - (FestiveScene.FLOOR * MARK / FestiveScene.SIZE).toInt()
        private const val DROP = 82f
    }
    private val haze = root.place(FestiveHaze(app), 0, 0, 960, 480)
    private val lights = mutableListOf<FestiveSide>()
    private lateinit var mark: FestiveMark
    private var checked = ""
    private var turn = 0
    private var shown = false
    private var low = false
    private val begin = SystemClock.uptimeMillis()
    var day: Holiday? = null
        private set
    /** While something else moves. */
    var still = false
    /** While the visualizer is the light. */
    var plain = false
        set(value) { field = value; lights.forEach { it.plain = value; it.invalidate() } }

    /** The lights and the ornament go above the visualizer and below everything that can be touched. */
    fun stand(root: FrameLayout) {
        for (right in listOf(false, true)) lights += root.place(FestiveSide(app, right), if (right) 960 - FestiveScene.SIDE_W else 0, 480 - FestiveScene.SIDE_H, FestiveScene.SIDE_W, FestiveScene.SIDE_H)
        mark = root.place(FestiveMark(app), 20, TOP, MARK, MARK).apply { tag = "festive" }
        for (view in lights + mark) {
            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            view.visibility = View.INVISIBLE
            view.alpha = 0f
        }
        check()
    }

    /** Looks at the calendar when the day, the country or the preview changes. True when the date is another one. */
    fun check(): Boolean {
        val wanted = asked?.takeIf { SystemClock.elapsedRealtime() < until }
        if (wanted == null) asked = null
        val on = app.prefs.getBoolean("festive", true)
        val country = festiveCountry(app.prefs.getString("festive_country", null))
        val now = java.time.LocalDateTime.now()
        val key = "${wanted?.name}${wanted?.country} $on $country ${now.toLocalDate()}"
        if (key == checked) return false
        checked = key
        val next = wanted ?: if (on) holidayOn(now.toLocalDate(), country) else null
        if (next == day) return false
        day = next
        val scene = next?.let { FestiveScene(it, if (wanted != null) it.from else now.toLocalDate()) }
        haze.scene = scene
        lights.forEach { it.scene = scene }
        mark.scene = scene
        return true
    }

    /** What moves leaves while the pill needs the screen, and the light stays. The ornament comes [down] when the shortcuts do. */
    fun show(on: Boolean, down: Boolean, jump: Boolean) {
        val want = on && day != null
        if (want == shown && (down == low || !want) && !jump) return
        val back = want && !shown
        shown = want
        if (want) low = down
        for (view in lights + mark) {
            val y = if (low && view === mark) DROP else 0f
            view.animate().cancel()
            if (jump || !animated) { view.alpha = if (want) 1f else 0f; view.translationY = y; view.visibility = if (want) View.VISIBLE else View.INVISIBLE }
            else {
                if (back) { view.visibility = View.VISIBLE; view.translationY = y }
                view.animate().alpha(if (want) 1f else 0f).translationY(y).setDuration(SCREEN).withEndAction { if (!shown) view.visibility = View.INVISIBLE }.start()
            }
        }
        mark.removeCallbacks(tick)
        if (want) mark.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!shown || !mark.isAttachedToWindow || !animated) return
            if (!still && mark.isShown && MainActivity.current === app) {
                val time = (SystemClock.uptimeMillis() - begin) / 1000f
                val left = turn++ % 2 == 0
                for (side in lights) if (!Visualizer.compact || (side === lights[0]) == left) { side.time = time; side.invalidate() }
                if (!Visualizer.compact || left) { mark.time = time; mark.invalidate() }
            }
            mark.postDelayed(this, if (Visualizer.compact) 50 else 33)
        }
    }
}
