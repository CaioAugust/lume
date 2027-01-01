package br.com.lume

import android.content.Context
import android.graphics.*
import android.graphics.drawable.*
import android.text.TextUtils
import android.util.TypedValue
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import kotlin.math.*

// A single hue tints the whole stage. Neutral text stays legible even with white eyes.
class Palette(val accent: Int) {
    private val base = minOf(Color.red(accent), Color.green(accent), Color.blue(accent))
    private fun shade(gray: Int, depth: Int): Int {
        fun channel(c: Int) = gray + (c - base) * depth / (255 - base).coerceAtLeast(1)
        return Color.rgb(channel(Color.red(accent)), channel(Color.green(accent)), channel(Color.blue(accent)))
    }
    val background = shade(14, 11)
    val card = shade(31, 15)
    val selected = shade(47, 22)
    val secondary = shade(182, 27)
    val onAccent = shade(21, 31)
}
var palette = Palette(colors.first())
val bg get() = palette.background
val panel get() = palette.card
val raised get() = palette.selected
val accent get() = palette.accent
val muted get() = palette.secondary
val ink get() = palette.onAccent
const val white = Color.WHITE
const val center = Gravity.CENTER
const val alignLeft = Gravity.START or Gravity.CENTER_VERTICAL
const val alignRight = Gravity.END or Gravity.CENTER_VERTICAL

fun tile(color: Int, radius: Int = 20) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius.toFloat()
}
fun View.tap(color: Int = 0, radius: Int = 20, click: () -> Unit) {
    background = RippleDrawable(android.content.res.ColorStateList.valueOf((accent and 0xffffff) or 0x45000000), tile(color, radius), tile(white, radius))
    isFocusable = true
    setOnClickListener { click() }
}
fun <T: View> FrameLayout.place(view: T, x: Int, y: Int, w: Int, h: Int): T {
    addView(view, FrameLayout.LayoutParams(w, h).apply { leftMargin = x; topMargin = y })
    return view
}
fun FrameLayout.box(x: Int, y: Int, w: Int, h: Int, color: Int = 0, radius: Int = 20) =
    place(FrameLayout(context).apply { if (color != 0) background = tile(color, radius) }, x, y, w, h)
/** The seven text styles of DESIGN.md: size and line height in stage pixels. */
enum class Type(val size: Int, val line: Int, val bold: Boolean = true, val tracking: Float = 0f) {
    NUMBER(96, 96, tracking = -.03f), CLOCK(44, 48, tracking = -.02f), TITLE(32, 40), HEADLINE(24, 32),
    STRONG(20, 28), BODY(20, 28, bold = false), SUPPORT(17, 24, bold = false)
}
private val weights = arrayOfNulls<Typeface>(2)
/**
 * One typeface per weight for the whole app. Setting the variation on every view would give each its own copy of
 * the font, and Android would measure and draw all of its letters again.
 */
fun TextView.weight(bold: Boolean) {
    val slot = if (bold) 1 else 0
    val ready = weights[slot]
    if (ready != null) { typeface = ready; return }
    typeface = resources.getFont(br.com.lume.common.R.font.manrope)
    // A new typeface comes without the weight, and setting the same weight again would be ignored.
    fontVariationSettings = null
    fontVariationSettings = if (bold) "'wght' 730" else "'wght' 530"
    weights[slot] = paint.typeface
}
fun TextView.type(style: Type) {
    setTextSize(TypedValue.COMPLEX_UNIT_PX, style.size.toFloat())
    weight(style.bold)
    letterSpacing = style.tracking
    includeFontPadding = false
    // Numbers that change every second keep their width.
    if (style == Type.NUMBER || style == Type.CLOCK) digits()
}
fun <T : TextView> T.digits(): T { fontFeatureSettings = "tnum"; return this }

/**
 * Text in a line box of [h], as in the design system. Manrope is taller than the lines of the large styles, and
 * a TextView cuts what does not fit, so the view gets the missing pixels above and below and the text stays centered.
 */
fun FrameLayout.label(value: String, style: Type, x: Int, y: Int, w: Int, h: Int = style.line, tint: Int = white,
                      align: Int = alignLeft, lines: Int = 1): TextView {
    val view = TextView(context).apply {
        type(style)
        if (lines > 1) lineHeight = style.line
        text = value
        setTextColor(tint)
        gravity = align
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
    }
    val tall = view.paint.fontMetricsInt.let { it.descent - it.ascent }
    val need = style.line * (lines - 1) + tall
    // A height below zero is WRAP_CONTENT, which already fits.
    val extra = if (h in 1 until need) (need - h + 1) / 2 else 0
    return place(view, x, y - extra, w, h + 2 * extra)
}
fun FrameLayout.icon(res: Int, x: Int, y: Int, size: Int, tint: Int = white) =
    place(ImageView(context).apply { setImageResource(res); setColorFilter(tint) }, x, y, size, size)

// Controls come in three heights and nothing is touched by less than 56 px.
const val SMALL = 48
const val MEDIUM = 56
const val LARGE = 72
const val DANGER = 0xffffabb4.toInt()

/** What a control means, which decides its colors. One PRIMARY per screen; RAISED is for controls on a card. */
enum class Role {
    PRIMARY, SECONDARY, RAISED, QUIET, DANGER, DANGER_RAISED;
    val fill get() = when (this) {
        PRIMARY -> accent
        SECONDARY, DANGER -> panel
        RAISED, DANGER_RAISED -> raised
        QUIET -> 0
    }
    val text get() = when (this) {
        PRIMARY -> ink
        QUIET -> accent
        DANGER, DANGER_RAISED -> br.com.lume.DANGER
        else -> white
    }
}

private fun focusRing(inset: Int) = InsetDrawable(GradientDrawable().apply { setColor(0); setStroke(3, white); cornerRadius = 36f }, 0, inset, 0, inset)

/**
 * Like [tap], and the control shrinks to 96% while it is held. A control drawn smaller than the
 * 56 px a finger needs is given that size with [inset] px left empty around what is drawn.
 */
fun View.press(color: Int = 0, radius: Int = 20, insetX: Int = 0, insetY: Int = 0, click: () -> Unit) {
    tap(color, radius, click)
    if (insetX > 0 || insetY > 0) {
        background = InsetDrawable(background, insetX, insetY, insetX, insetY)
        // The inset would also become padding and push the picture inside away from the middle.
        setPadding(0, 0, 0, 0)
    }
    fun scale(to: Float) = android.animation.ObjectAnimator.ofPropertyValuesHolder(this,
        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, to),
        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, to)).setDuration(100)
    stateListAnimator = android.animation.StateListAnimator().apply {
        addState(intArrayOf(android.R.attr.state_pressed, android.R.attr.state_enabled), scale(.96f))
        addState(intArrayOf(), scale(1f))
    }
    defaultFocusHighlightEnabled = false
    setOnFocusChangeListener { _, focused -> foreground = if (focused) focusRing(insetY) else null }
}

/** A control that cannot be used now stays in place at 40%. */
fun <T : View> T.usable(on: Boolean): T {
    isEnabled = on
    alpha = if (on) 1f else .4f
    return this
}

fun FrameLayout.action(res: Int, name: String, x: Int, y: Int, size: Int = MEDIUM, role: Role = Role.SECONDARY,
                       tint: Int = if (role == Role.QUIET) muted else role.text,
                       glyph: Int = if (size == LARGE) 40 else 24, click: () -> Unit): FrameLayout {
    val gap = (MEDIUM - size).coerceAtLeast(0) / 2
    val full = size + 2 * gap
    return box(x - gap, y - gap, full, full).apply {
        contentDescription = name
        press(role.fill, size / 2, gap, gap, click)
        icon(res, (full - glyph) / 2, (full - glyph) / 2, glyph, tint)
    }
}
/** Changes the picture of an [action], such as play to pause. */
fun FrameLayout.picture(res: Int, name: String, tint: Int? = null) {
    contentDescription = name
    (getChildAt(0) as ImageView).apply { setImageResource(res); if (tint != null) setColorFilter(tint) }
}
fun FrameLayout.button(value: String, x: Int, y: Int, w: Int, h: Int = MEDIUM, role: Role = Role.PRIMARY,
                       click: () -> Unit): TextView {
    val gap = (MEDIUM - h).coerceAtLeast(0) / 2
    return label(value, if (h == LARGE) Type.HEADLINE else Type.STRONG, x, y - gap, w, h + 2 * gap, role.text, center)
        .apply { press(role.fill, h / 2, 0, gap, click) }
}

/** The width a button needs for its text, so rows of buttons are not all as wide as the longest. */
fun textWidth(context: Context, value: String, style: Type): Int = TextView(context).run {
    type(style)
    ceil(paint.measureText(value)).toInt()
}
fun FrameLayout.fit(value: String, h: Int = MEDIUM) =
    textWidth(context, value, if (h == LARGE) Type.HEADLINE else Type.STRONG) + if (h == LARGE) 64 else 48

fun FrameLayout.rows(x: Int, y: Int, w: Int, h: Int, contentHeight: Int): FrameLayout {
    val scroller = place(ScrollView(context).apply { isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(24) }, x, y, w, h)
    return scroller.place(FrameLayout(context), 0, 0, w, contentHeight)
}

class Stage(activity: Context) : FrameLayout(activity) {
    val screen = place(FrameLayout(activity), 0, 0, 960, 480)
    /** Over the screen and kept when the screen is rebuilt: short notices live here. */
    val above = place(FrameLayout(activity), 0, 0, 960, 480)
    init { setBackgroundColor(bg) }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val scale = min(w / 960f, h / 480f)
        for (layer in listOf(screen, above)) {
            layer.pivotX = 0f
            layer.pivotY = 0f
            layer.scaleX = scale
            layer.scaleY = scale
            layer.translationX = (w - 960 * scale) / 2
            layer.translationY = (h - 480 * scale) / 2
        }
    }
}


// Swatch for the custom color: a hue ring around the chosen custom color, or the card color.
class Spectrum(context: Context, chosen: Int? = null) : View(context) {
    var chosen = chosen
        set(value) { field = value; invalidate() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val r = min(width, height) / 2f
        c.translate(width / 2f, height / 2f)
        ring.strokeWidth = r * .3f
        ring.shader = SweepGradient(0f, 0f, IntArray(13) { themeColor(it * 30f, 1f) }, null)
        c.drawCircle(0f, 0f, r - ring.strokeWidth / 2, ring)
        fill.color = chosen ?: panel
        c.drawCircle(0f, 0f, r * .62f, fill)
    }
}

// Drag to pick the custom hue or its intensity. The track shows exactly the colors the theme will use.
class ColorBar(context: Context, private val hueBar: Boolean, hue: Float, vivid: Float,
               private val change: (ColorBar, Boolean) -> Unit) : View(context) {
    var hue = hue
        set(value) { field = value; invalidate() }
    var vivid = vivid
        set(value) { field = value; invalidate() }
    val color get() = themeColor(hue, vivid)
    private val value get() = if (hueBar) hue / 360f else vivid
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = white }
    init {
        isFocusable = true
        contentDescription = if (hueBar) "Tom" else "Intensidade"
        stateDescription = "${(value * 100).roundToInt()}%"
    }
    override fun onDraw(c: Canvas) {
        val r = height / 2f
        val stops = IntArray(13) { if (hueBar) themeColor(it * 30f, 1f) else themeColor(hue, it / 12f) }
        track.shader = LinearGradient(r, 0f, width - r, 0f, stops, null, Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, r * .2f, width.toFloat(), height - r * .2f, r, r, track)
        val x = r + value * (width - 2 * r)
        knob.color = if (hueBar) themeColor(hue, 1f) else color
        edge.strokeWidth = r * .16f
        c.drawCircle(x, r, r * .84f, knob)
        c.drawCircle(x, r, r * .84f, edge)
    }
    private fun move(to: Float, done: Boolean) {
        val v = to.coerceIn(0f, 1f)
        if (hueBar) hue = v * 360f else vivid = v
        stateDescription = "${(v * 100).roundToInt()}%"
        if (done) finish() else change(this, false)
    }
    // Like a click, the final value arrives after the touch dispatch: callers may rebuild the screen.
    private fun finish() { post { change(this, true) } }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val r = height / 2f
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> parent?.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> Unit
            MotionEvent.ACTION_CANCEL -> { finish(); return true }
            else -> return true
        }
        move((e.x - r) / (width - 2 * r), e.actionMasked == MotionEvent.ACTION_UP)
        return true
    }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, value * 100)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }
    override fun performAccessibilityAction(action: Int, arguments: android.os.Bundle?): Boolean {
        val step = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> .05f
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -.05f
            else -> return super.performAccessibilityAction(action, arguments)
        }
        move(value + step, true)
        return true
    }
}
