package br.com.lume

import android.graphics.Color

val MainActivity.clockFace get() = ClockFace.entries.getOrElse(prefs.getInt("clockFace", 0)) { ClockFace.CLASSIC }

/** The tab of the gallery: the one last seen, or the group of the clock in use. */
private val MainActivity.clockGroup get() = ClockGroup.entries.getOrElse(prefs.getInt("clockGroup", -1)) { clockFace.group }

fun MainActivity.clockGallery() = with(root) {
    head("Relógios") { show(Page.SETTINGS) }
    val group = clockGroup
    tabs(ClockGroup.entries.map { it.title }, group.ordinal, 252, 12, 440) {
        prefs.edit().putInt("clockGroup", it).apply()
        show(Page.CLOCKS)
    }
    corner("Ver prévia", 868, Role.SECONDARY) { previewAmbient() }
    val styles = ClockFace.entries.filter { it.group == group }
    val columns = if (styles.size > 6) 4 else 3
    val step = 924 / columns
    val width = step - 12
    styles.forEachIndexed { i, style ->
        val selected = style == clockFace
        val card = box(24 + i % columns * step, 84 + i / columns * 192, width, 180)
        card.isSelected = selected
        card.contentDescription = style.title
        card.press(if (selected) accent else panel, 20) {
            prefs.edit().putInt("clockFace",style.ordinal).putInt("clockGroup", group.ordinal).apply()
            show(Page.CLOCKS)
        }
        val inner = card.box(3, 3, width - 6, 174, Color.BLACK, 17)
        // The clock in use moves here too. The rest stand still, so that the page stays light.
        val clock = inner.place(AmbientClock(context, style, live = selected), 6, 12, width - 18, 108)
        live { clock.update() }
        inner.label(style.title, Type.STRONG, 0, 132, width - 6, tint = if (selected) accent else muted, align = center)
        if (selected) inner.icon(R.drawable.ic_check_circle_outline, width - 46, 134, 24, accent)
        card.enter(i * 30L)
    }
}
