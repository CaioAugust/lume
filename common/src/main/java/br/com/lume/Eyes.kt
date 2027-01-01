package br.com.lume

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.*

val shapes = listOf("Oval", "Redondo", "Quadrado", "Fino")
data class Look(val color: Int = colors.first(), val shape: Int = 0, val blush: Boolean = false, val smile: Boolean = false, val mascot: Int = 0, val body: Boolean = false)
/** The screen that shows the mascot. A view finds it in its context. */
interface MascotStage {
    val avatar: AvatarEngine
    /** The always-on screen: small, dim and slow. */
    val dimmed: Boolean
    /** A finger may turn the head. */
    val playful: Boolean
    /** A finger on the head goes nowhere else. */
    val holds: Boolean
    /** Now and then it does something by itself. */
    val idles: Boolean
}

/**
 * Lume's face, whatever its style: its own eyes or an Open Avatar. What it does and feels comes from
 * Acting.kt. The body is moved here, the same for both; the avatar draws its head and eyes in a page.
 */
class Eyes(context: Context, private val look: Look, mood: Mood, listening: Boolean = false,
           private val animate: Boolean = true) : FrameLayout(context) {
    private val host = context as? MascotStage
    private val bot = look.mascot
    /** Lume with its body on, the one of the brand. Its eyes are then cut in it. */
    private val dressed = bot == 0 && look.body
    private val bodied = bot > 0 || dressed
    val compactGpu = smallDevice
    private val still = if (bot > 0) BotStill(context, bot, look.color) else null
    var liveBot = false
        set(value) { if (field != value) { field = value; invalidate() } }

    // ---------- What it does and feels ----------

    private fun <T> state(first: T) = object : kotlin.properties.ReadWriteProperty<Any?, T> {
        private var value = first
        override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = value
        override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: T) {
            if (this.value == value) return
            this.value = value
            direct()
        }
    }
    /** What is going on: music, a timer, an alarm that rings. */
    var act by state(Act.REST)
    var mood by state(mood)
    var sky by state<Sky?>(null)
    var listening by state(listening)
    var thinking by state(false)
    var speaking by state(false)
    var sleeping by state(false)
    /** How loud the voice being heard is, the person's or its own, from 0 to 1. The body rises with it. */
    var voice: Float
        get() = acting.voice
        set(value) { acting.voice = value }

    private val acting = Acting()
    /** The one thing it shows, out of everything that is going on. */
    private fun chosen(): Pair<String, Scene> {
        val sky = sky
        val act = when {
            sleeping -> Act.SLEEP
            act.urgent -> act
            listening && !thinking -> Act.LISTEN
            thinking && !speaking -> Act.THINK
            sky != null -> sky.act
            act == Act.NEWS || act == Act.SPORT -> act
            mood.scene != null -> return mood.name to mood.scene!!
            speaking -> Act.SPEAK
            else -> act
        }
        return act.name to act.scene
    }
    private val reduced get() = !android.animation.ValueAnimator.areAnimatorsEnabled()
    private var fx: Fx? = null
    private var fxSince = 0L
    private var lastFx: Fx? = null
    private var lastFxSince = 0L
    private var fxLeft = 0L

    private fun direct() {
        val now = SystemClock.uptimeMillis()
        val scene = chosen().second
        if (scene !== acting.scene) {
            if (isAttachedToWindow && animate && !reduced) acting.play(scene, now) else acting.start(now, scene)
            if (scene.fx != fx) {
                lastFx = fx; lastFxSince = fxSince; fxLeft = now
                fx = scene.fx; fxSince = now
            }
            mood.enter?.takeIf { scene === mood.scene }?.let { gesture(it) }
            updateBot()
        }
        invalidate()
    }
    /** A short move over whatever is going on. */
    fun gesture(value: Gesture) {
        if (!animate || reduced || !isAttachedToWindow || acting.scene === Act.SLEEP.scene) return
        acting.gesture(value, SystemClock.uptimeMillis())
        if (bot > 0) value.score.json()?.let { host?.avatar?.gesture(this, it) }
        invalidate()
    }

    private val start = SystemClock.uptimeMillis()
    private var nextWhim = start + 9000
    init {
        setWillNotDraw(false)
        chosen().second.let { acting.start(start, it); fx = it.fx; fxSince = start }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animate && bot > 0) host?.avatar?.attach(this)
    }
    override fun onDetachedFromWindow() {
        if (bot > 0) host?.avatar?.detach(this)
        liveBot = false
        super.onDetachedFromWindow()
    }
    /** Sends the scene to the page that draws the mascot. */
    fun updateBot() {
        if (bot == 0 || !animate || host == null || !isAttachedToWindow) return
        val (id, scene) = chosen()
        host.avatar.update(this, "'${bots[bot].id}','${hex(look.color)}',${scene.json(id)},$reduced,$compactGpu")
    }

    // ---------- The finger ----------

    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var shaken = 0f
    private var dragging = false
    override fun onInterceptTouchEvent(ev: MotionEvent) = true
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (host == null || !animate || !host.playful) return super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) { startX = event.x; startY = event.y; lastX = event.x; shaken = 0f; dragging = false }
        val dx = event.x - startX
        val dy = event.y - startY
        if (event.actionMasked == MotionEvent.ACTION_MOVE && !dragging && dx * dx + dy * dy > 144) {
            dragging = true
            val cancel = MotionEvent.obtain(event)
            cancel.action = MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
        }
        if (dragging) {
            shaken += abs(event.x - lastX)
            lastX = event.x
            val release = event.actionMasked != MotionEvent.ACTION_MOVE
            val x = (dx / 120).coerceIn(-1f, 1f)
            val y = (dy / 120).coerceIn(-1f, 1f)
            acting.turn(x, y, release, SystemClock.uptimeMillis())
            if (bot > 0) host.avatar.turn(x, y, release)
            if (release && shaken > 1100) gesture(Gesture.DIZZY)
            invalidate()
            return true
        }
        return super.dispatchTouchEvent(event) || host.holds
    }

    // ---------- Drawing ----------

    // The body turns and squashes about its base. Those with a body are tall enough to end up behind the buttons at the top.
    private val leap = if (bodied) .55f else 1f
    private fun body(c: Canvas) {
        val pose = acting.pose
        val u = height / 100f
        val base = height * if (dressed) .9f else if (bot > 0) .92f else .82f
        c.translate(width / 2f + pose[Part.X.ordinal] * u, base + pose[Part.Y.ordinal] * u * leap)
        c.rotate(pose[Part.ROLL.ordinal])
        c.scale(pose[Part.SX.ordinal], pose[Part.SY.ordinal])
        c.translate(-width / 2f, -base)
    }
    private var roomy = false
    private var calmSince = 0L
    /**
     * Lets a jump leave the face's own space, and only while it lasts: a view that isn't clipped has the system
     * draw the whole screen again for every blink, which on the Lume Device costs the GPU more than twice as much.
     */
    private fun room(now: Long) {
        val pose = acting.pose
        val out = -pose[Part.Y.ordinal] * leap > (if (bodied) 3.2f else 6f) || abs(pose[Part.X.ordinal]) > 8f || abs(pose[Part.ROLL.ordinal]) > 9f || pose[Part.SY.ordinal] > 1.06f ||
            fx?.spills(bodied) == true
        if (out) calmSince = now
        val free = out || roomy && now - calmSince < 300
        if (free == roomy) return
        roomy = free
        var group = parent as? android.view.ViewGroup
        while (group != null) {
            group.clipChildren = !free
            // On the always-on screen the groups around it are smaller than the screen too.
            if (host?.dimmed != true || group.width >= 960) break
            group = group.parent as? android.view.ViewGroup
        }
    }
    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        if (!animate || reduced) acting.still() else {
            if (acting.scene === Act.REST.scene && host?.idles == true && now > nextWhim) {
                if (nextWhim > start + 9000) gesture(Gesture.idle.random())
                nextWhim = now + (12_000L..26_000L).random()
            }
            acting.sample(now)
            room(now)
        }
        val saved = c.save()
        body(c)
        drawFace(c)
        c.restoreToCount(saved)
    }
    override fun dispatchDraw(c: Canvas) {
        val saved = c.save()
        body(c)
        super.dispatchDraw(c)
        c.restoreToCount(saved)
        if (!animate) return
        val now = SystemClock.uptimeMillis()
        val still = reduced
        fun surround(fx: Fx?, since: Long, shown: Float) {
            if (fx != null) props.draw(c, fx, width.toFloat(), height.toFloat(), bodied, now - since, still, shown)
        }
        if (!still) surround(lastFx, lastFxSince, 1 - (now - fxLeft) / 200f)
        surround(fx, fxSince, if (still) 1f else ((now - fxSince) / 260f).coerceAtMost(1f))
        if (still) return
        var pace = acting.pace(now)
        if (fx != null || now - fxLeft < 200) pace = min(pace, 33)
        if (bot == 0 && acting.glancing(now)) pace = min(pace, 25)
        if (host?.dimmed == true) pace = max(pace, if (compactGpu) 50 else 33)
        // Every step of the body makes the Lume Device compose the page again: breathing needs few of them.
        if (compactGpu && bot > 0 && pace >= 66) pace = 120
        if (pace <= 16) postInvalidateOnAnimation() else postInvalidateDelayed(pace - 8)
    }
    private val props = Props(look.color)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val line = Path()
    private val eyes = EyeShapes()
    private val outline = Path()
    private val color = look.color
    private val glow = RadialGradient(0f, 0f, 122f, (color and 0xffffff) or 0x38000000, 0, Shader.TileMode.CLAMP)
    private val shine = LinearGradient(0f, -65f, 0f, 65f, Color.valueOf(color).let {
        Color.rgb((it.red()+1f)/2f, (it.green()+1f)/2f, (it.blue()+1f)/2f)
    }, color, Shader.TileMode.CLAMP)
    private fun arch(c: Canvas, wide: Float, bend: Float, weight: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = weight
        line.rewind()
        line.moveTo(-wide, 0f)
        line.quadTo(0f, bend, wide, 0f)
        c.drawPath(line, paint)
        paint.style = Paint.Style.FILL
    }
    private fun drawFace(c: Canvas) {
        if (still != null) {
            if (!liveBot) {
                c.save()
                c.translate(width/2f,height/2f)
                still.draw(c,min(width,height).toFloat())
                c.restore()
            }
            return
        }
        val pose = acting.pose
        val yaw = pose[Part.YAW.ordinal].coerceIn(-1.2f, 1.2f)
        val pitch = pose[Part.PITCH.ordinal].coerceIn(-1.2f, 1.2f)
        val scale = min(width/440f, height/260f)
        c.translate(width / 2f, height / 2f)
        c.scale(scale, scale)
        if (dressed) return drawBody(c, pose, yaw, pitch)
        // Turning the head slides the eyes across it, and the one that goes away gets narrower.
        // It makes room for the thing it holds at its right.
        c.translate(-40f * aside() + 44f * yaw + 17f * pose[Part.GX.ordinal].coerceIn(-1f, 1f), 30f * pitch + 13f * pose[Part.GY.ordinal].coerceIn(-1f, 1f))
        if (animate && !reduced) {
            val t = SystemClock.uptimeMillis() - start
            if (t < 320) c.scale(1f, .7f + .3f * (1f - (1f - t / 320f).pow(3)))
        }
        val w = when (look.shape) { 1 -> 57f; 2 -> 55f; 3 -> 27f; else -> 43f }
        val h = if (look.shape == 1) w else 65f
        val corner = if (look.shape == 2) 19f else w
        for (side in -1..1 step 2) {
            val weights = acting.looks[if (side < 0) 0 else 1]
            c.save()
            c.translate(side * 102f * (1 - .06f * abs(yaw)), if (look.smile) -18f else 0f)
            c.scale(1 - .15f * side * yaw, 1f)
            paint.shader = glow
            c.drawCircle(0f, 0f, 122f, paint)
            paint.shader = shine
            if (weights[Eye.OPEN.ordinal] >= .999f) {
                val tall = max(.09f * h, h * pose[Part.LIDS.ordinal])
                c.drawRoundRect(-w, -tall, w, tall, min(corner, tall), min(corner, tall), paint)
            } else {
                eyes.draw(outline, weights, side, w, h, corner, pose[Part.LIDS.ordinal])
                c.drawPath(outline, paint)
            }
            c.restore()
            paint.shader = null
            val pale = weights[Eye.SAD.ordinal] + weights[Eye.SHUT.ordinal]
            if (look.blush && pale < 1f) {
                paint.color = color
                val warm = weights[Eye.HEART.ordinal] + weights[Eye.HAPPY.ordinal] + weights[Eye.STAR.ordinal]
                paint.alpha = ((150 + 85 * warm) * (1 - pale)).toInt().coerceIn(0, 255)
                c.drawOval(152f * side - 20f, 76f, 152f * side + 20f, 91f, paint)
                paint.alpha = 255
            }
        }
        if (look.smile) mouth(c)
    }
    private val ground = if (dressed) Palette(look.color).background else 0
    /** One flat shape, with the eyes in the color of the screen. No cheeks, mouth or shine: it speaks by moving. */
    private fun drawBody(c: Canvas, pose: FloatArray, yaw: Float, pitch: Float) {
        c.translate(-40f * aside() + 10f * yaw, LumeBody.SIZE * LumeBody.ZOOM / 2)
        c.scale(LumeBody.ZOOM, LumeBody.ZOOM)
        paint.color = color
        c.drawPath(LumeBody.outline, paint)
        paint.color = ground
        c.translate(14f * yaw + 7f * pose[Part.GX.ordinal].coerceIn(-1f, 1f), LumeBody.EYES + 9f * pitch + 5f * pose[Part.GY.ordinal].coerceIn(-1f, 1f))
        val w = when (look.shape) { 1 -> 18f; 2 -> 17f; 3 -> 9f; else -> 13.5f }
        val h = if (look.shape == 1) w else 26f
        val corner = if (look.shape == 2) 6f else w
        for (side in -1..1 step 2) {
            val weights = acting.looks[if (side < 0) 0 else 1]
            c.save()
            c.translate(side * LumeBody.APART * (1 - .06f * abs(yaw)), 0f)
            // Hearts and stars are wider than an eye: they stay clear of each other.
            val wide = 1 - .15f * (weights[Eye.HEART.ordinal] + weights[Eye.STAR.ordinal])
            c.scale(wide * (1 - .15f * side * yaw), wide)
            eyes.draw(outline, weights, side, w, h, corner, pose[Part.LIDS.ordinal])
            c.drawPath(outline, paint)
            c.restore()
        }
    }
    private fun aside(): Float {
        if (!animate) return 0f
        val now = SystemClock.uptimeMillis()
        val came = if (fx?.beside == true) if (reduced) 1f else ((now - fxSince) / 300f).coerceIn(0f, 1f) else 0f
        val left = if (lastFx?.beside == true && !reduced) 1 - ((now - fxLeft) / 300f).coerceIn(0f, 1f) else 0f
        return Acting.ease(max(came, left))
    }
    /** The optional mouth: a mix of a smile, a frown and an open mouth, which speaks with the voice. */
    private fun mouth(c: Canvas) {
        val left = acting.looks[0]
        val glad = (left[Eye.HAPPY.ordinal] + left[Eye.HEART.ordinal] + left[Eye.STAR.ordinal]).coerceIn(0f, 1f)
        val low = (left[Eye.SAD.ordinal] + left[Eye.ANGRY.ordinal]).coerceIn(0f, 1f)
        val round = (left[Eye.WIDE.ordinal] + left[Eye.SHUT.ordinal] * .5f).coerceIn(0f, 1f)
        val open = max(round * 19f, if (speaking) 4f + 17f * voice else 0f)
        c.translate(0f, 48f + 22f * low)
        paint.color = color
        if (open > 3f) c.drawOval(-(14f + 6f * (1 - round)), 8f - open, 14f + 6f * (1 - round), 8f + open, paint)
        else arch(c, 22f + 8f * glad, 25f + 18f * glad - 56f * low, 10f + 2f * glad)
    }
}

class Aura(context: Context, color: Int) : View(context) {
    private val light = Paint().apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf((color and 0xffffff) or 0x33000000,
            (color and 0xffffff) or 0x14000000, 0), floatArrayOf(0f,.52f,1f), Shader.TileMode.CLAMP)
    }
    override fun onDraw(c: Canvas) {
        c.translate(width/2f, height/2f)
        c.scale(width/2f, height/2f)
        c.drawCircle(0f, 0f, 1f, light)
    }
}
