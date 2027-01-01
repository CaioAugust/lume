package br.com.lume

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

// The controls every screen shares, as DESIGN.md describes them. Text, buttons and sizes are in Display.kt.

/** A value picked by dragging: an 8 px track and a 28 px knob inside a 56 px touch area. */
class Slider(context: Context, name: String, max: Int, value: Int, private val change: (Int, Boolean) -> Unit) : View(context) {
    val max = max.coerceAtLeast(1)
    var value = value.coerceIn(0, this.max)
        set(next) {
            val limited = next.coerceIn(0, max)
            if (field == limited) return
            field = limited
            invalidate()
        }
    var dragging = false
        private set
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    init {
        contentDescription = name
        isFocusable = true
    }
    override fun onDraw(c: Canvas) {
        val y = height / 2f
        val x = 14f + (width - 28f) * value / max
        paint.color = raised
        c.drawRoundRect(0f, y - 4, width.toFloat(), y + 4, 4f, 4f, paint)
        paint.color = accent
        c.drawRoundRect(0f, y - 4, x, y + 4, 4f, 4f, paint)
        c.drawCircle(x, y, 14f, paint)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dragging = true; parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_CANCEL -> { dragging = false; change(value, true); return true }
        }
        value = ((e.x - 14) / (width - 28) * max).roundToInt()
        if (e.actionMasked == MotionEvent.ACTION_UP) dragging = false
        change(value, !dragging)
        return true
    }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0f, max.toFloat(), value.toFloat())
        if (isEnabled) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }
    }
    override fun performAccessibilityAction(action: Int, arguments: android.os.Bundle?): Boolean {
        val step = (max / 20).coerceAtLeast(1) * when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1
            else -> return super.performAccessibilityAction(action, arguments)
        }
        if (!isEnabled) return false
        value += step
        change(value, true)
        return true
    }
}

// ---------- Dialogs: only for what cannot be undone, and to pick from a list, a date or a time ----------

/** A card over a darkened screen. The back button, "Cancelar" and a tap outside close it. */
fun MainActivity.dialog(w: Int, h: Int, fill: FrameLayout.() -> Unit) {
    val layer = root.box(0, 0, 960, 480, 0xd9000000.toInt(), 0)
    layer.isClickable = true
    layer.setOnClickListener { closeForm() }
    layer.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    val card = layer.box((960 - w) / 2, (480 - h) / 2, w, h, panel, 36)
    card.isClickable = true
    card.fill()
    openForm(layer)
    if (animated) {
        layer.alpha = 0f
        layer.animate().alpha(1f).setDuration(EXIT).start()
        card.enter(0)
    }
}

/** The buttons of a dialog, at its lower right. */
private fun FrameLayout.answers(app: MainActivity, w: Int, y: Int, action: String, role: Role, done: () -> Unit) {
    val yes = fit(action)
    val no = fit("Cancelar")
    button(action, w - 24 - yes, y, yes, role = role) { app.closeForm(); done() }
    button("Cancelar", w - 36 - yes - no, y, no, role = Role.RAISED) { app.closeForm() }
}

/** Asks before something that cannot be undone. [action] says what the button does. */
fun MainActivity.confirm(title: String, text: String, action: String, done: () -> Unit) = dialog(560, 204) {
    label(title, Type.HEADLINE, 24, 24, 512)
    label(text, Type.BODY, 24, 64, 512, 48, muted, lines = 2).apply { lineHeight = 24 }
    answers(this@confirm, 560, 124, action, Role.DANGER_RAISED, done)
}

/** Picks one of [options]; the current one is marked. */
fun MainActivity.choose(title: String, options: List<String>, chosen: Int, pick: (Int) -> Unit) {
    val shown = minOf(options.size * 56, 280)
    dialog(560, 148 + shown + 24) {
        label(title, Type.HEADLINE, 24, 24, 512)
        val scroll = place(ScrollView(context).apply { isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(24) },
            12, 68, 536, shown)
        val list = scroll.place(FrameLayout(context), 0, 0, 536, options.size * 56)
        options.forEachIndexed { i, name ->
            val item = list.box(0, i * 56, 536, 56)
            item.press(if (i == chosen) raised else 0, 20) { closeForm(); pick(i) }
            item.contentDescription = name
            item.isSelected = i == chosen
            item.label(name, Type.STRONG, 16, 0, 440, 56)
            if (i == chosen) item.icon(R.drawable.ic_done, 492, 16, 24, accent)
        }
        if (chosen > 3) scroll.post { scroll.scrollTo(0, (chosen - 2) * 56) }
        val no = fit("Cancelar")
        button("Cancelar", 536 - no, 92 + shown, no, role = Role.RAISED) { closeForm() }
    }
}

fun MainActivity.pickTime(title: String, hour: Int, minute: Int, done: (Int, Int) -> Unit) = dialog(560, 408) {
    label(title, Type.HEADLINE, 24, 24, 320)
    val hours = stepper(24, 76, 168, "horas", hour, 23)
    label(":", Type.NUMBER, 176, 126, 64, align = center)
    val minutes = stepper(224, 76, 168, "minutos", minute, 59)
    listOf(0, 15, 30, 45).forEachIndexed { i, value ->
        button(":%02d".format(value), 424, 76 + i * 53, 112, SMALL, Role.RAISED) { minutes(value) }.contentDescription = "$value minutos"
    }
    answers(this@pickTime, 560, 328, "Escolher", Role.PRIMARY) { done(hours(null), minutes(null)) }
}

/** A month at a time, from today on. */
fun MainActivity.pickDate(title: String, day: LocalDate, done: (LocalDate) -> Unit) = dialog(720, 440) {
    val today = LocalDate.now()
    var chosen = if (day.isBefore(today)) today else day
    var month = chosen.withDayOfMonth(1)
    label(title, Type.HEADLINE, 24, 24, 240, 64, lines = 2)
    val week = label("", Type.BODY, 24, 128, 240, tint = muted)
    val date = label("", Type.TITLE, 24, 156, 240)
    button("Escolher", 24, 296, 240) { closeForm(); done(chosen) }
    button("Cancelar", 24, 360, 240, role = Role.RAISED) { closeForm() }
    val name = label("", Type.STRONG, 360, 24, 264, 56, align = center)
    val days = box(296, 80, 400, 348)
    lateinit var draw: () -> Unit
    val back = action(R.drawable.ic_prev_month, "Mês anterior", 296, 24, role = Role.QUIET, tint = white) { month = month.minusMonths(1); draw() }
    action(R.drawable.ic_next_month, "Próximo mês", 640, 24, role = Role.QUIET, tint = white) { month = month.plusMonths(1); draw() }
    draw = {
        week.text = chosen.format(DateTimeFormatter.ofPattern("EEEE", pt)).replaceFirstChar { it.uppercase() }
        date.text = chosen.format(DateTimeFormatter.ofPattern("d 'de' MMM", pt)).replace(".", "")
        name.text = month.format(DateTimeFormatter.ofPattern("MMMM 'de' yyyy", pt)).replaceFirstChar { it.uppercase() }
        back.usable(month.isAfter(today))
        days.removeAllViews()
        listOf("D", "S", "T", "Q", "Q", "S", "S").forEachIndexed { i, letter ->
            days.label(letter, Type.SUPPORT, i * 57, 0, 57, tint = muted, align = center)
        }
        val first = month.dayOfWeek.value % 7
        val weeks = (first + month.lengthOfMonth() + 6) / 7
        val step = minOf(56, 324 / weeks)
        for (n in 1..month.lengthOfMonth()) {
            val value = month.withDayOfMonth(n)
            val cell = first + n - 1
            val on = value == chosen
            days.label("$n", Type.STRONG, cell % 7 * 57 + (57 - step) / 2, 24 + cell / 7 * step, step, step,
                if (on) ink else if (value == today) accent else white, center).apply {
                contentDescription = value.format(DateTimeFormatter.ofPattern("d 'de' MMMM", pt))
                isSelected = on
                press(if (on) accent else 0, step / 2) { chosen = value; draw() }
                usable(!value.isBefore(today))
            }
        }
    }
    draw()
}

// ---------- Short notices outside the home screen, where there is no pill ----------

/** A notice with the pill's shape at the bottom of any screen, or at the top if [high]. It leaves by itself or with a tap. */
fun MainActivity.floatNotice(text: String, high: Boolean = false) {
    val layer = above
    layer.removeAllViews()
    val wide = textWidth(this, text, Type.STRONG)
    val twoLines = wide > 640
    val w = (if (twoLines) 640 else wide) + 48
    // At the bottom like the pill, unless it would cover the button that was just pressed.
    val left = (960 - w) / 2
    fun covers(group: ViewGroup, x: Int, y: Int): Boolean = (0 until group.childCount).any {
        val child = group.getChildAt(it)
        val at = child.layoutParams as? FrameLayout.LayoutParams
        when {
            at == null || child is android.widget.ScrollView -> false
            child is TextView -> child.isClickable && y + at.topMargin + at.height > 384 && x + at.leftMargin < left + w && x + at.leftMargin + at.width > left
            child is ViewGroup -> covers(child, x + at.leftMargin, y + at.topMargin)
            else -> false
        }
    }
    val note = layer.box(left, if (high || covers(root, 0, 0)) 12 else 384, w, 72)
    note.press(raised, 36) { layer.removeAllViews() }
    note.label(text, Type.STRONG, 24, 0, w - 48, 72, align = center, lines = 2).lineHeight = 26
    note.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    note.enter(0)
    note.postDelayed({
        if (note.parent === layer) {
            if (animated) note.animate().alpha(0f).setStartDelay(0).setDuration(EXIT).withEndAction { layer.removeView(note) }.start()
            else layer.removeView(note)
        }
    }, 3000L + text.length * 45L)
}
