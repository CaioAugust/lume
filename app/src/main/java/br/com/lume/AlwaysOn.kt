package br.com.lume

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import kotlin.math.*

/**
 * The screen that stays on. The clock and the mascot take the middle; a song or a timer opens a place at the right
 * and the two make room for it. Everything drifts a few pixels every minute, so that nothing marks the display.
 */
class AlwaysOn(private val app: MainActivity, wake: () -> Unit) {
    /** How long the evening takes to fall, and the morning to come. */
    private companion object { const val DUSK = 6000L }
    private val root = app.root
    private val surface: FrameLayout
    private val scenery: Scenery?
    private val drift: FrameLayout
    private val main: FrameLayout
    private val clock: AmbientClock
    private val eyes: Eyes?
    private val facts: FrameLayout
    private val side: FrameLayout
    private var badge: LiveBadge? = null
    private var shown = ""
    private var minute = -1L
    private var night = app.ambientNight
    private val veil = ColorDrawable()
    private var veiling: ValueAnimator? = null
    private val spring = PathInterpolator(.3f, 1.3f, .4f, 1f)
    private val soft = PathInterpolator(.2f, .7f, .3f, 1f)

    private val ticker = object : Runnable {
        override fun run() {
            if (!drift.isAttachedToWindow || app.page != Page.AMBIENT) return
            tick()
            drift.postDelayed(this, 1000 - now() % 1000)
        }
    }

    init {
        (root.parent as Stage).setBackgroundColor(Color.BLACK)
        surface = root.box(0, 0, 960, 480, Color.BLACK, 0)
        surface.contentDescription = "Sair do repouso"
        surface.setOnClickListener { wake() }
        val back = app.backdrop
        scenery = if (back == Backdrop.BLACK) null else surface.place(Scenery(app, back, accent) { app.weather }, 0, 0, 960, 480)
        drift = surface.box(0, 0, 960, 480)
        main = drift.box(65, 0, 830, 408)
        val dial = app.clockFace == ClockFace.DIAL
        clock = AmbientClock(app, app.clockFace, live = true)
        if (app.ambientMascot) {
            eyes = Eyes(app, app.look().copy(smile = false, blush = false), Mood.CALM)
            if (dial) main.place(eyes, 305, 8, 220, 124) else main.place(eyes, 272, 8, 286, 164)
            // They don't touch: where one overlaps the other, a blink has the whole clock drawn again.
            if (dial) main.place(clock, 0, 136, 830, 268) else main.place(clock, 0, 174, 830, 232)
            app.bindMascotSleep(eyes, main.place(SleepLetters(app), if (dial) 487 else 519, 8, 119, if (dial) 104 else 134))
        } else {
            eyes = null
            main.place(clock, 0, 60, 830, 288)
        }
        facts = drift.box(0, 420, 960, 32)
        side = drift.box(628, 36, 300, 408)
        side.visibility = View.INVISIBLE
        shade()
        tick(first = true)
        if (animated) arrive()
        drift.post(ticker)
    }

    private fun arrive() {
        fun View.rise(delay: Long, from: Float) {
            alpha = 0f
            translationY += from
            animate().alpha(1f).translationYBy(-from).setStartDelay(delay).setDuration(620).setInterpolator(soft).start()
        }
        clock.rise(60, 30f)
        eyes?.let { it.scaleX = .7f; it.scaleY = .7f; it.alpha = 0f
            it.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(180).setDuration(700).setInterpolator(spring).start() }
        facts.rise(320, 16f)
    }

    private fun shade() {
        app.applyAmbientLight(true)
        // Foreground covers every child, including animated avatars, but never intercepts touches.
        veil.color = Color.argb(ambientShade(app.ambientLevel), 0, 0, 0)
        if (surface.foreground !== veil) surface.foreground = veil
        scenery?.alpha = calm
    }

    /** How much of the backdrop shows. The night is the same screen, only softer: it never swaps one look for another. */
    private val calm get() = if (night) .7f else 1f

    /** The light of the room or the hour changed: the backlight goes by itself, and the veil goes along with it. */
    private fun relight(time: Long = 900) {
        val from = Color.alpha(veil.color)
        val to = ambientShade(app.ambientLevel)
        app.applyAmbientLight(true)
        veiling?.cancel()
        if (!animated || from == to) { veil.color = Color.argb(to, 0, 0, 0); return }
        veiling = ValueAnimator.ofInt(from, to).apply {
            duration = time
            addUpdateListener { veil.color = Color.argb(it.animatedValue as Int, 0, 0, 0) }
            start()
        }
    }

    private fun tick(first: Boolean = false) {
        val time = now()
        if (app.lightSensor.settle()) relight()
        clock.update()
        if (time / 60000 != minute) {
            minute = time / 60000
            turn(first)
        }
        live(time, first)
    }

    /** Once a minute. */
    private fun turn(first: Boolean) {
        if (app.ambientNight != night) {
            night = !night
            relight(DUSK)
            if (animated) scenery?.animate()?.alpha(calm)?.setDuration(DUSK)?.start() else scenery?.alpha = calm
        }
        if (app.weather == null || now() - (app.weather?.at ?: 0) > 900_000) app.loadWeather()
        val x = ((minute * 7 % 29) - 14).toFloat()
        val y = ((minute * 3 % 17) - 8).toFloat()
        if (first || !animated) { drift.translationX = x; drift.translationY = y }
        else drift.animate().translationX(x).translationY(y).setDuration(1400).setInterpolator(soft).start()
        tell()
        if (eyes == null || eyes.sleeping) return
        // With the sky behind it, the mascot lives the weather for a while, on arriving and every five minutes.
        if (app.backdrop == Backdrop.SKY && !night && (first || minute % 5 == 0L)) app.weather?.let { weather ->
            eyes.postDelayed({ eyes.sky = weather.sky() }, 1500)
            eyes.postDelayed({ eyes.sky = null }, 14_000)
            return
        }
        if (first) return
        // It notices the time passing, and jumps for a new hour.
        if (minute % 60 == java.time.ZonedDateTime.now().offset.totalSeconds / 60L % 60) { eyes.mood = Mood.HAPPY; eyes.postDelayed({ eyes.mood = Mood.CALM }, 3200) }
        else eyes.gesture(Gesture.DOWN)
    }

    /** The line under the clock: the date, the weather and what comes next. */
    private fun tell() {
        facts.removeAllViews()
        if (!app.ambientFacts) return
        val time = now()
        val alarm = app.agenda.entries().filter { it.kind == Kind.ALARM && !it.done && it.due > time }.minByOrNull { it.due }?.takeIf { it.due - time < 86_400_000 }
        val items = listOfNotNull(
            Triple(null, today(), muted),
            app.weather?.takeIf { time - it.at < 7_200_000 }?.let { Triple(symbol(it.code, it.night), "${it.current}°", white) },
            alarm?.let { Triple(R.drawable.ic_alarm, it.due.fmt("HH:mm"), white) })
        val widths = items.map { (icon, text, _) -> textWidth(app, text, Type.STRONG) + if (icon != null) 30 else 0 }
        var x = 480 - (widths.sum() + 32 * (items.size - 1)) / 2
        items.forEachIndexed { i, (icon, text, tint) ->
            if (icon != null) facts.icon(icon, x, 4, 24, accent)
            facts.label(text, Type.STRONG, x + if (icon != null) 30 else 0, 0, widths[i] + 4, 32, tint)
            x += widths[i] + 32
        }
    }

    /** What is playing or running, and what the mascot does about it. */
    private fun live(time: Long, first: Boolean) {
        val playback = app.player.playback?.takeIf { it.playing }
        val timers = app.agenda.entries().filter { it.kind == Kind.TIMER && !it.done && it.paused == 0L && it.due > time }.sortedBy { it.due }
        val timer = timers.firstOrNull()
        val soon = app.agenda.entries().any { !it.done && it.due - time in 1..10_000 }
        eyes?.act = when {
            soon -> Act.SOON
            playback != null -> Act.MUSIC
            timer != null -> Act.TIMER
            app.prefs.getLong("started", 0L) > 0 -> Act.WATCH
            else -> Act.REST
        }
        // A timer about to ring comes before the song.
        val showTimer = timer != null && (playback == null || timer.due - time < 60_000)
        val key = if (showTimer) "timer:" + timer!!.id else if (playback != null) "music:" + playback.track.id else ""
        if (key != shown) {
            val before = shown
            shown = key
            if (key.isNotEmpty()) fill(if (showTimer) timer else null, playback)
            if (before.isEmpty() || key.isEmpty() || first) makeRoom(key.isNotEmpty(), first)
        }
        badge?.apply {
            if (showTimer) {
                text = span(timer!!.left())
                part = (timer.left() / timer.total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
            } else if (playback != null) {
                cover = app.player.artwork
                part = if (playback.track.durationMs > 0) (playback.position() / playback.track.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                scenery?.follow(app.player.artwork)
            }
        }
        if (playback == null) scenery?.follow(null)
    }

    private fun fill(timer: Entry?, playback: Playback?) {
        side.removeAllViews()
        badge = side.place(LiveBadge(app, round = timer != null), 40, 24, 220, 220)
        val (title, about) = if (timer != null) (timer.title.ifBlank { "Timer" }) to "termina às " + timer.due.fmt("HH:mm")
            else playback!!.track.title to playback.track.artist
        side.label(title, Type.HEADLINE, 0, 268, 300, align = center)
        side.label(about, Type.BODY, 0, 304, 300, tint = muted, align = center)
        if (animated && side.visibility == View.VISIBLE) { side.alpha = 0f; side.animate().alpha(1f).setDuration(420).start() }
    }

    /** The clock steps aside for the panel at its right, or comes back to the middle. */
    private fun makeRoom(open: Boolean, jump: Boolean) {
        val scale = if (open) .66f else 1f
        val x = if (open) -160f else 0f
        val y = if (open) 24f else 0f
        if (jump || !animated) {
            main.scaleX = scale; main.scaleY = scale; main.translationX = x; main.translationY = y
            facts.translationX = x
            side.visibility = if (open) View.VISIBLE else View.INVISIBLE
            return
        }
        main.animate().scaleX(scale).scaleY(scale).translationX(x).translationY(y).setDuration(720).setInterpolator(if (open) spring else soft).start()
        facts.animate().translationX(x).setDuration(720).setInterpolator(soft).start()
        side.animate().cancel()
        if (open) {
            side.visibility = View.VISIBLE
            side.alpha = 0f; side.translationX = 70f; side.scaleX = .86f; side.scaleY = .86f
            side.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f).setStartDelay(120).setDuration(680).setInterpolator(spring).withEndAction(null).start()
        } else side.animate().alpha(0f).translationX(70f).setStartDelay(0).setDuration(360).withEndAction { side.visibility = View.INVISIBLE; badge = null }.start()
    }
}

/** The cover of a song or the time left of a timer, with the outline that tells how far it is, as in the pill. */
class LiveBadge(context: Context, private val round: Boolean) : View(context) {
    var part = 0f
        set(value) { if (abs(field - value) > .0005f) { field = value; invalidate() } }
    var text = ""
        set(value) { if (field != value) { field = value; invalidate() } }
    var cover: Bitmap? = null
        set(value) { if (field !== value) { field = value; picture = value?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }; invalidate() } }
    private var picture: BitmapShader? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        textAlign = Paint.Align.CENTER
        typeface = resources.getFont(br.com.lume.common.R.font.manrope)
        fontVariationSettings = "'wght' 730"
        fontFeatureSettings = "tnum"
    }
    private val edge = PathMeasure()
    private val whole = Path()
    private val run = Path()
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val r = if (round) w / 2f - 6 else 44f
        val a = 6f
        val b = w - 6f
        whole.rewind()
        whole.moveTo(w / 2f, a); whole.lineTo(b - r, a); whole.arcTo(b - 2 * r, a, b, a + 2 * r, -90f, 90f, false)
        whole.lineTo(b, b - r); whole.arcTo(b - 2 * r, b - 2 * r, b, b, 0f, 90f, false); whole.lineTo(a + r, b)
        whole.arcTo(a, b - 2 * r, a + 2 * r, b, 90f, 90f, false); whole.lineTo(a, a + r); whole.arcTo(a, a, a + 2 * r, a + 2 * r, 180f, 90f, false)
        whole.close()
        edge.setPath(whole, false)
    }
    override fun onDraw(c: Canvas) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        val inset = 17f
        if (!round) {
            val art = cover
            val shader = picture
            paint.color = panel
            if (art != null && shader != null) {
                val side = min(art.width, art.height).toFloat()
                val k = (width - 2 * inset) / side
                shader.setLocalMatrix(Matrix().apply { setTranslate(-(art.width - side) / 2, -(art.height - side) / 2); postScale(k, k); postTranslate(inset, inset) })
                paint.shader = shader
            }
            c.drawRoundRect(inset, inset, width - inset, height - inset, 34f, 34f, paint)
            paint.shader = null
            if (art == null) {
                paint.color = accent
                resources.getDrawable(R.drawable.ic_music, null).apply { setTint(accent); setBounds(width / 2 - 36, height / 2 - 36, width / 2 + 36, height / 2 + 36) }.draw(c)
            }
        } else {
            paint.color = white
            paint.textSize = if (text.length > 5) 42f else 56f
            c.drawText(text, width / 2f, height / 2f + paint.textSize * .355f, paint)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 7f
        paint.color = 0x2effffff
        c.drawPath(whole, paint)
        if (part > .002f) {
            run.rewind()
            edge.getSegment(0f, edge.length * part, run, true)
            paint.color = accent
            c.drawPath(run, paint)
        }
    }
}

enum class Backdrop(val title: String) { BLACK("Preto"), GLOW("Luz"), SKY("Céu") }

/** What moves behind the clock: a slow light in the colour of the theme or of the song, or the sky of this hour. */
class Scenery(context: Context, private val kind: Backdrop, private val tint: Int, private val weather: () -> Forecast?) : View(context) {
    private val paint = Paint(Paint.DITHER_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val compact = smallDevice
    private val hsv = FloatArray(3)
    private var aim = tint
    private var from = tint
    private var since = 0L
    private var drawn = 0
    private var lights = emptyList<RadialGradient>()
    private var heard: Bitmap? = null
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** Takes the colour of a cover, or gives the theme's back. */
    fun follow(cover: Bitmap?) {
        if (cover === heard) return
        heard = cover
        val next = cover?.let(::toneOf) ?: tint
        from = current()
        aim = next
        since = SystemClock.uptimeMillis()
    }
    private fun current() = android.animation.ArgbEvaluator().evaluate(glide((SystemClock.uptimeMillis() - since) / 1600f), from, aim) as Int
    private fun glide(x: Float) = Acting.ease(x)
    private fun chance(i: Int) = (sin(i * 127.1) * 43758.5453).let { (it - floor(it)).toFloat() }
    private fun turned(color: Int, degrees: Float): Int {
        Color.colorToHSV(color, hsv)
        hsv[0] = (hsv[0] + degrees + 360) % 360
        return Color.HSVToColor(hsv)
    }

    override fun onDraw(c: Canvas) {
        val t = if (animated) SystemClock.uptimeMillis() / 1000f else 40f
        val fast = if (kind == Backdrop.GLOW) glow(c, t) else sky(c, t)
        if (animated && isShown) postInvalidateDelayed(if (fast) if (compact) 80 else 50 else if (compact) if (kind == Backdrop.GLOW) 320 else 160 else 100)
    }
    private fun glow(c: Canvas, t: Float): Boolean {
        val color = current()
        if (color != drawn) {
            drawn = color
            lights = listOf(color, turned(color, 42f), turned(color, -36f)).map {
                RadialGradient(0f, 0f, 1f, intArrayOf((it and 0xffffff) or 0x4d000000, (it and 0xffffff) or 0x1c000000, it and 0xffffff), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
            }
        }
        for ((i, light) in lights.withIndex()) {
            c.save()
            c.translate(width * (.5f + .38f * sin(t / (19f + 5 * i) + i * 2.1f)), height * (.5f + .42f * cos(t / (23f + 4 * i) + i * 1.7f)))
            val r = width * (.44f + .06f * sin(t / 9f + i))
            c.scale(r, r)
            paint.shader = light
            c.drawCircle(0f, 0f, 1f, paint)
            c.restore()
        }
        paint.shader = null
        return false
    }

    private var painted = -1
    private var air: LinearGradient? = null
    private val puff = RadialGradient(0f, 0f, 1f, intArrayOf(0x3ab9c6dc, 0x20b9c6dc, 0x00b9c6dc), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
    /** Dark versions of the colours of the day, from the top to the horizon. */
    private val hours = listOf(0f to (0xff070a1c to 0xff0d1230), 5f to (0xff0d1029 to 0xff2b1b40), 6.5f to (0xff1c2147 to 0xff6a3542), 8.5f to (0xff123458 to 0xff2f5a78),
        15f to (0xff0f2f55 to 0xff2b5a80), 17.3f to (0xff2a2350 to 0xff7a4231), 19f to (0xff101433 to 0xff3a2145), 21f to (0xff070a1c to 0xff0d1230), 24f to (0xff070a1c to 0xff0d1230))
    private fun sky(c: Canvas, t: Float): Boolean {
        val time = java.time.LocalTime.now()
        val hour = time.hour + time.minute / 60f
        if (painted != time.minute) {
            painted = time.minute
            val i = hours.indexOfLast { it.first <= hour }.coerceIn(0, hours.size - 2)
            val (a, b) = hours[i] to hours[i + 1]
            val k = (hour - a.first) / (b.first - a.first)
            val mix = android.animation.ArgbEvaluator()
            air = LinearGradient(0f, 0f, 0f, height.toFloat(), mix.evaluate(k, a.second.first.toInt(), b.second.first.toInt()) as Int,
                mix.evaluate(k, a.second.second.toInt(), b.second.second.toInt()) as Int, Shader.TileMode.CLAMP)
        }
        paint.shader = air
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        val k = width / 960f
        val now = weather()?.sky()
        val night = hour < 6 || hour >= 18.5f
        if (night && now !in setOf(Sky.RAIN, Sky.STORM, Sky.SNOW, Sky.MIST)) for (i in 0 until 46) {
            paint.color = Color.WHITE
            paint.alpha = (30 + 190 * abs(sin(t / (1.2f + 2 * chance(i)) + i))).toInt()
            c.drawCircle(width * chance(i + 40), height * .56f * chance(i + 90), k * (1f + 1.6f * chance(i + 7)), paint)
        }
        if (now in setOf(Sky.CLOUD, Sky.RAIN, Sky.STORM, Sky.MIST, Sky.WIND, Sky.SNOW)) for (i in 0 until 6) {
            val speed = (if (now == Sky.WIND) 34f else 7f) * (1 + chance(i))
            c.save()
            c.translate(((chance(i + 11) * 1500 + t * speed) % 1500 - 270) * k, height * (.1f + .55f * chance(i + 23)))
            c.scale(k * (230 + 90 * chance(i)), k * (70 + 34 * chance(i + 3)))
            paint.shader = puff
            paint.alpha = 255
            c.drawCircle(0f, 0f, 1f, paint)
            c.restore()
        }
        paint.shader = null
        if (now == Sky.RAIN || now == Sky.STORM) {
            paint.color = 0xff8fc9f2.toInt()
            paint.strokeWidth = 2f * k
            for (i in 0 until 54) {
                val p = (t * (.8f + .5f * chance(i)) + chance(i + 60)) % 1f
                paint.alpha = (110 * (1 - .4f * p)).toInt()
                val x = width * (1.05f * chance(i + 5)) - 26 * k * p
                val y = height * 1.1f * p - 20
                c.drawLine(x, y, x - 4 * k, y + 20 * k, paint)
            }
            if (now == Sky.STORM && t % 11 < .5f) c.drawColor(Color.argb((70 * abs(sin(t * 19))).toInt(), 214, 226, 255))
            return true
        }
        if (now == Sky.SNOW) {
            paint.color = Color.WHITE
            for (i in 0 until 48) {
                val p = (t * (.07f + .06f * chance(i)) + chance(i + 60)) % 1f
                paint.alpha = 170
                c.drawCircle(width * chance(i + 5) + 18 * k * sin(t / 2 + i), height * 1.05f * p, k * (1.6f + 2.4f * chance(i + 9)), paint)
            }
            return true
        }
        return false
    }
}

/** The colour a cover is remembered by: its most vivid parts weigh more, and it is never too dark or too pale. */
fun toneOf(cover: Bitmap): Int {
    val small = Bitmap.createScaledBitmap(cover, 12, 12, true)
    val hsv = FloatArray(3)
    var x = 0.0; var y = 0.0; var weight = 0.0; var vivid = 0.0
    for (i in 0 until 144) {
        Color.colorToHSV(small.getPixel(i % 12, i / 12), hsv)
        val w = (hsv[1] * hsv[1] * hsv[2]).toDouble()
        x += cos(Math.toRadians(hsv[0].toDouble())) * w; y += sin(Math.toRadians(hsv[0].toDouble())) * w
        weight += w; vivid += hsv[1]
    }
    if (small !== cover) small.recycle()
    if (weight < 2) return 0xffb9b7c9.toInt()
    return Color.HSVToColor(floatArrayOf(((Math.toDegrees(atan2(y, x)) + 360) % 360).toFloat(), (vivid / 144).toFloat().coerceIn(.45f, .85f), 1f))
}
