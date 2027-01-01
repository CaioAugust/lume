package br.com.lume.agent

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import br.com.lume.*
import br.com.lume.common.R as Shared

// The pieces the pages of Lume Agents share. Buttons, texts, rows and switches are the ones of Lume, in the common module.

/** The color of an agent's mascot and pages. */
val Agent.tint get() = if (color == 0) Office.color else color

/** A surface lit by the color of an agent from its [top], as the light behind a face. */
fun glow(color: Int, radius: Int, reach: Float, x: Float = .5f, y: Float = .3f, over: Int = panel) = GradientDrawable().apply {
    gradientType = GradientDrawable.RADIAL_GRADIENT
    colors = intArrayOf(blend(over, color, .26f), blend(over, color, .08f), over)
    gradientRadius = reach
    setGradientCenter(x, y)
    cornerRadius = radius.toFloat()
}
/** Puts [under] below the ripple that a pressed control already has. */
fun View.lit(under: android.graphics.drawable.Drawable) { background = android.graphics.drawable.LayerDrawable(arrayOf(under, background)) }

fun FrameLayout.face(agent: Agent, x: Int, y: Int, size: Int) = place(BotView(context, agent.bot, agent.tint), x, y, size, size)

/**
 * The mascot at work, with a light going around it. It is drawn 20 times a second and only in its own square, because
 * the device has the work itself to do.
 */
class Busy(context: Context, agent: Agent) : BotView(context, agent.bot, agent.tint) {
    override val part = .68f
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND }
    private val color = agent.tint
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val edge = 6f
        ring.color = raised
        c.drawOval(edge, edge, width - edge, height - edge, ring)
        ring.color = color
        c.drawArc(edge, edge, width - edge, height - edge, if (animated) SystemClock.uptimeMillis() % 1600 / 1600f * 360 - 90 else -90f, 80f, false, ring)
        if (animated) postInvalidateDelayed(50)
    }
}

/** The picture of a step in a circle, on the line that joins it to the next one. */
fun FrameLayout.bead(icon: Int, x: Int, y: Int, size: Int = 40, fill: Int = raised, tint: Int = accent) =
    box(x, y, size, size, fill, size / 2).apply { icon(icon, (size - 24) / 2, (size - 24) / 2, 24, tint) }

/** The side menu and the title of a section, like in any other app of the Lume. */
fun AgentScreen.section(title: String) {
    val news = Office.store.all().any { it.state == State.ASKING || !it.seen && !it.state.open }
    fun one(icon: Int, name: String, to: Place) = Section(icon, name, place == to, news && to == Place.Tasks && place != to) { go(to) }
    root.shell("Lume Agents", title, listOf(one(R.drawable.ic_home, "Início", Place.Home), one(R.drawable.ic_checklist, "Tarefas", Place.Tasks),
        one(R.drawable.ic_schedule, "Rotinas", Place.Routines), one(R.drawable.ic_bookmark, "Memória", Place.Memory), one(R.drawable.ic_settings, "Ajustes", Place.Setup()))) { leave() }
}
/** The top of a page that was opened from another. */
fun AgentScreen.head(title: String, w: Int = 420) = with(root) {
    action(Shared.drawable.ic_arrow_back, "Voltar", 24, 12) { back() }
    label(title, Type.TITLE, 96, 12, w, 56)
}

/** A list that stays where it was when the page is drawn again. */
fun AgentScreen.list(x: Int, y: Int, w: Int, h: Int, content: Int, key: String = "list", on: FrameLayout = root): FrameLayout {
    val list = on.rows(x, y, w, h, content)
    val scroll = list.parent as ScrollView
    scroll.post { scroll.scrollTo(0, scrolled[key] ?: 0) }
    scroll.setOnScrollChangeListener { _, _, at, _, _ -> scrolled[key] = at }
    return list
}
/** The same, from left to right. */
fun AgentScreen.strip(x: Int, y: Int, w: Int, h: Int, content: Int, key: String, on: FrameLayout = root): FrameLayout {
    val scroll = on.place(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = true; setFadingEdgeLength(24); clipToPadding = false }, x, y, w, h)
    val line = scroll.place(FrameLayout(this), 0, 0, content, h)
    scroll.post { scroll.scrollTo(scrolled[key] ?: 0, 0) }
    scroll.setOnScrollChangeListener { _, at, _, _, _ -> scrolled[key] = at }
    return line
}

/** Where a request is typed or said. */
fun AgentScreen.composer(on: FrameLayout, hint: String, x: Int, y: Int, w: Int, h: Int, who: Agent?, type: () -> Unit, say: () -> Unit) {
    val line = on.box(x, y, w, h)
    line.press(if (on === root) panel else raised, h / 2) { type() }
    line.contentDescription = hint
    val left = if (who == null) 24 else 16
    if (who == null) line.place(TeamFace(this, accent), left - 8, (h - 40) / 2, 40, 40) else line.face(who, left, (h - 40) / 2, 40)
    line.label(hint, Type.BODY, left + 52, 0, w - h - left - 64, h, muted)
    val inner = h - 16
    val mic = on.box(x + w - h + 8, y + 8, inner, inner)
    mic.contentDescription = "Falar"
    mic.press(accent, inner / 2) { say() }
    mic.icon(R.drawable.ic_mic, (inner - 24) / 2, (inner - 24) / 2, 24, ink)
}

/** A short word in a capsule. */
fun FrameLayout.chip(text: String, x: Int, y: Int, fill: Int = raised, tint: Int = muted): TextView {
    val w = textWidth(context, text, Type.SUPPORT) + 24
    return label(text, Type.SUPPORT, x, y, w, 32, tint, center).apply { background = tile(fill, 16) }
}
