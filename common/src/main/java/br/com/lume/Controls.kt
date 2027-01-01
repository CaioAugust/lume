package br.com.lume

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.TextView

// The controls that Lume and Lume Agents share, as DESIGN.md describes them. Text, buttons and sizes are in Display.kt.

// How long things take, in milliseconds.
const val EXIT = 120L
const val ENTER = 200L
const val SCREEN = 240L

val animated get() = ValueAnimator.areAnimatorsEnabled()
private val settle = PathInterpolator(.2f, .7f, .3f, 1f)

/** Content arrives fading in and rising 8 px. */
fun View.enter(delay: Long) {
    if (!animated) return
    translationY = 8f
    alpha = 0f
    animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(ENTER).setInterpolator(settle).start()
}

/** One page takes the place of another: what is new comes up from [from]. */
fun View.turn(from: Float = .35f) {
    animate().cancel()
    alpha = 1f
    if (!animated) return
    alpha = from
    animate().alpha(1f).setDuration(SCREEN).start()
}

/** On or off, 64 × 36. The screen is often rebuilt by the change itself, so the knob starts from where [key] was left. */
class Toggle(context: Context, on: Boolean, private val key: String) : View(context) {
    companion object { private val last = HashMap<String, Boolean>() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var at = if ((last[key] ?: on)) 1f else 0f
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        move(on)
    }
    private fun move(on: Boolean) {
        val to = if (on) 1f else 0f
        if (key.isNotEmpty()) last[key] = on
        if (at == to) return
        if (!animated) { at = to; invalidate(); return }
        ValueAnimator.ofFloat(at, to).apply {
            duration = ENTER
            interpolator = settle
            addUpdateListener { at = it.animatedValue as Float; invalidate() }
            start()
        }
    }
    override fun onDraw(c: Canvas) {
        paint.color = blend(raised, accent, at)
        c.drawRoundRect(0f, 0f, 64f, 36f, 18f, 18f, paint)
        paint.color = blend(muted, ink, at)
        c.drawCircle(18f + 28f * at, 18f, 14f, paint)
    }
}
fun blend(from: Int, to: Int, part: Float) = android.animation.ArgbEvaluator().evaluate(part, from, to) as Int

fun FrameLayout.switch(x: Int, y: Int, on: Boolean, key: String = "") = place(Toggle(context, on, key), x, y, 64, 36)

/**
 * One choice among a few. The open one is filled with the accent color on every screen. With [stretch] they
 * share the whole width; otherwise each has the size of its text, and they scroll when they do not fit.
 */
fun FrameLayout.tabs(names: List<String>, chosen: Int, x: Int, y: Int, w: Int, stretch: Boolean = false, h: Int = MEDIUM,
                     rest: Role = Role.SECONDARY, pick: (Int) -> Unit): View {
    val gap = 8
    val natural = names.map { fit(it, h) }
    val total = natural.sum() + gap * (names.size - 1)
    val widths = if (stretch) {
        val even = (w - gap * (names.size - 1)) / names.size
        // Equal parts when every name fits in one, else what is left is shared between them.
        if (natural.all { it <= even + 16 }) names.map { even } else natural.map { it + Math.floorDiv(w - total, names.size) }
    } else natural
    val touch = maxOf(h, MEDIUM)
    val line: FrameLayout
    if (total > w && !stretch) {
        val scroll = place(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(32)
        }, x, y - (touch - h) / 2, w, touch)
        line = scroll.place(FrameLayout(context), 0, 0, total, touch)
        val before = widths.take(chosen.coerceAtLeast(0)).sum() + gap * chosen.coerceAtLeast(0)
        scroll.post { scroll.scrollTo((before - 48).coerceAtLeast(0), 0) }
    } else line = box(x, y - (touch - h) / 2, if (stretch) w else total, touch)
    var at = 0
    names.forEachIndexed { i, name ->
        line.button(name, at, (touch - h) / 2, widths[i], h, if (i == chosen) Role.PRIMARY else rest) { if (i != chosen) pick(i) }
            .isSelected = i == chosen
        at += widths[i] + gap
    }
    return line
}

/** The same choice when there are too many options for one line. */
fun FrameLayout.options(names: List<String>, chosen: Int, columns: Int, x: Int, y: Int, w: Int, rest: Role = Role.SECONDARY, pick: (Int) -> Unit) {
    val size = (w - 8 * (columns - 1)) / columns
    names.forEachIndexed { i, name ->
        button(name, x + i % columns * (size + 8), y + i / columns * 64, size, role = if (i == chosen) Role.PRIMARY else rest) { if (i != chosen) pick(i) }
            .isSelected = i == chosen
    }
}

const val ROW = 76

/** One line of a list: a name, what it means under it, and room for one control on the right. */
fun FrameLayout.row(title: String, info: String, y: Int, w: Int, h: Int = ROW, icon: Int? = null, taken: Int = 88, click: (() -> Unit)?): FrameLayout {
    val line = box(0, y, w, h, if (click == null) panel else 0, 20)
    if (click != null) line.press(panel, 20, click = click)
    val left = if (icon == null) 24 else 64
    if (icon != null) line.icon(icon, 24, (minOf(h, ROW) - 24) / 2, 24, accent)
    val width = w - left - taken
    if (info.isEmpty()) line.label(title, Type.STRONG, left, 0, width, minOf(h, ROW))
    else {
        line.label(title, Type.STRONG, left, 12, width)
        line.label(info, Type.SUPPORT, left, 40, width, tint = muted).tag = "info"
    }
    return line
}
/** Changes the second line of a [row]. */
fun FrameLayout.info(text: String) { findViewWithTag<TextView>("info")?.text = text }

/** A button in the top bar, ending at [right]. */
fun FrameLayout.corner(value: String, right: Int = 936, role: Role = Role.PRIMARY, click: () -> Unit): TextView {
    val w = fit(value)
    return button(value, right - w, 12, w, role = role, click = click)
}

/** A row that turns something on or off at once. */
fun FrameLayout.toggle(title: String, info: String, on: Boolean, y: Int, w: Int, click: () -> Unit) =
    row(title, info, y, w, taken = 112, click = click).apply {
        switch(w - 88, (ROW - 36) / 2, on, title)
        contentDescription = "$title, " + if (on) "ligado" else "desligado"
    }

/** What a screen says when it has nothing to list. */
fun FrameLayout.nothing(res: Int, title: String, hint: String, x: Int, w: Int, y: Int = 148) {
    icon(res, x + w / 2 - 36, y, 72, accent)
    label(title, Type.TITLE, x, y + 88, w, align = center)
    label(hint, Type.BODY, x, y + 136, w, 56, muted, center, 2)
}

/** A number changed with an arrow above and one below; holding an arrow moves it by five. */
fun FrameLayout.stepper(x: Int, y: Int, w: Int, name: String, initial: Int, max: Int, changed: (Int) -> Unit = {}): (Int?) -> Int {
    var value = initial
    val number = label("", Type.NUMBER, x, y + 56, w, align = center)
    fun update(change: Int) {
        value = Math.floorMod(value + change, max + 1)
        number.text = "%02d".format(value)
        number.contentDescription = "$value $name"
        changed(value)
    }
    number.text = "%02d".format(value)
    number.contentDescription = "$value $name"
    for (sign in listOf(1, -1)) {
        action(if (sign > 0) br.com.lume.common.R.drawable.ic_expand_less else br.com.lume.common.R.drawable.ic_expand_more,
            (if (sign > 0) "Aumentar " else "Diminuir ") + name, x + (w - 56) / 2, if (sign > 0) y else y + 152, role = Role.RAISED, tint = accent, glyph = 32) { update(sign) }
            .setOnLongClickListener { update(5 * sign); true }
    }
    return { set -> if (set != null) update(set - value); value }
}

/** One section of an app or of Ajustes, listed on the left. [news]: something there has not been seen. */
class Section(val icon: Int, val title: String, val active: Boolean, val news: Boolean = false, val open: () -> Unit)

/** Where the open section begins and how wide it is, beside the side menu. */
const val SIDE = 288
const val WIDE = 648

/**
 * The layout the apps, the agents and Ajustes share: the name and its sections on the left, the open section on
 * the right, [WIDE] px from [SIDE], under its [heading]. The top right is free for a [corner] button.
 */
fun FrameLayout.shell(app: String, heading: String, sections: List<Section>, close: () -> Unit): TextView {
    action(br.com.lume.common.R.drawable.ic_arrow_back, "Voltar", 24, 12) { close() }
    label(app, Type.HEADLINE, 96, 12, 176, 56)
    // More than six come closer together, to stay on the screen.
    val pitch = minOf(64, 384 / sections.size.coerceAtLeast(1))
    val tall = pitch - if (pitch < 64) 4 else 8
    sections.forEachIndexed { i, section ->
        val row = box(24, 84 + i * pitch, 240, tall)
        row.contentDescription = section.title + if (section.news) ", com novidade" else ""
        row.isSelected = section.active
        row.press(if (section.active) raised else 0, 20) { if (!section.active) section.open() }
        row.icon(section.icon, 16, (tall - 24) / 2, 24, if (section.active) accent else muted)
        row.label(section.title, Type.STRONG, 56, 0, 150, tall, if (section.active) white else muted)
        if (section.news) row.box(214, (tall - 10) / 2, 10, 10, accent, 5)
    }
    return label(heading, Type.TITLE, SIDE, 12, 440, 56)
}
