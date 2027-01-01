package br.com.lume

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.*

fun MainActivity.look() = Look(prefs.getInt("eyes", colors.first()), prefs.getInt("shape", 0),
    prefs.getBoolean("blush", false), prefs.getBoolean("smile", false), mascotOrLume(prefs.getInt("mascot",0)),
    prefs.getBoolean("body", false))

// The custom color keeps the slider positions: legible() may lighten the color they produce.
fun MainActivity.customTone(): Pair<Float, Float> {
    val color = look().color
    val hue = prefs.getFloat("customHue", -1f)
    val vivid = prefs.getFloat("customVivid", -1f)
    return if (hue >= 0 && themeColor(hue, vivid) == color) hue to vivid else hueAndVivid(color)
}
fun MainActivity.saveCustom(hue: Float, vivid: Float) {
    prefs.edit().putInt("eyes", themeColor(hue, vivid)).putFloat("customHue", hue).putFloat("customVivid", vivid).apply()
}

fun MainActivity.appearance() = with(root) {
    head("Aparência") { show(styleReturn) }
    val style = look()
    fun update(new: Look) {
        prefs.edit().putInt("eyes", new.color).putInt("shape", new.shape)
            .putInt("mascot", new.mascot).putBoolean("smile", new.smile).putBoolean("blush", new.blush)
            .putBoolean("body", new.body).apply()
        show(Page.STYLE)
    }
    corner("Restaurar", 868, Role.SECONDARY) { tuning = false; update(Look()) }
    val preview = box(24, 84, 336, 372, panel, 20)
    preview.place(Aura(context, style.color), -60, -40, 456, 400)
    val previewFace = preview.place(Eyes(context, style, Mood.CALM), 6, 24, 324, 214)
    val named = preview.label(bots[style.mascot].title, Type.HEADLINE, 0, 244, 336, align = center)
    // Each touch shows another emotion.
    previewFace.contentDescription = "Ver as emoções"
    previewFace.setOnClickListener {
        val moods = Mood.entries.filter { it != Mood.CALM }
        val next = moods[(moods.indexOf(previewFace.mood) + 1) % moods.size]
        previewFace.mood = next
        previewFace.gesture(Gesture.POKE)
        named.text = next.title
        previewFace.postDelayed({
            if (previewFace.mood == next) { previewFace.mood = Mood.CALM; named.text = bots[style.mascot].title }
        }, 4200)
    }
    preview.button("Escolher mascote", 24, 292, 288, role = Role.RAISED) { openMascotStyle(null) }
    val choices = box(384, 84, 552, 396)
    choices.label(if (style.mascot == 0) "Cor do Lume e da interface" else "Cor do mascote e da interface", Type.SUPPORT, 0, 0, 552, tint = muted)
    val custom = style.color !in colors
    colorOrder.forEachIndexed { slot, i ->
        val col = colors[i]
        val chip = choices.box(slot % 7 * 82, 32 + slot / 7 * 64, 56, 56)
        chip.contentDescription = colorNames[i]
        chip.isSelected = style.color == col
        chip.press(col, 28) { tuning = false; update(style.copy(color = col)) }
        if (style.color == col) chip.icon(R.drawable.ic_done, 16, 16, 24, ink)
    }
    val spectrum = choices.box(6 * 82, 96, 56, 56)
    val swatch = spectrum.place(Spectrum(context, if (custom) style.color else null), 0, 0, 56, 56)
    spectrum.contentDescription = "Personalizar cor"
    spectrum.isSelected = custom
    spectrum.icon(if (custom) R.drawable.ic_done else R.drawable.ic_palette, 16, 16, 24, if (custom) ink else white)
    spectrum.press(0, 28) { tuning = !tuning; show(Page.STYLE) }
    if (tuning) {
        val (hue, vivid) = customTone()
        lateinit var intensity: ColorBar
        fun changed(bar: ColorBar, done: Boolean) {
            swatch.chosen = bar.color
            if (done && bar.color != style.color) {
                saveCustom(bar.hue, bar.vivid)
                show(Page.STYLE)
            }
        }
        choices.label("Tom", Type.STRONG, 0, 176, 128, 48)
        val tone = choices.place(ColorBar(context, true, hue, vivid) { bar, done -> intensity.hue = bar.hue; changed(bar, done) }, 136, 176, 412, 48)
        choices.label("Intensidade", Type.STRONG, 0, 240, 128, 48)
        intensity = choices.place(ColorBar(context, false, hue, vivid) { bar, done -> tone.vivid = bar.vivid; changed(bar, done) }, 136, 240, 412, 48)
        choices.label("Cores muito escuras são clareadas para dar para ler.", Type.SUPPORT, 0, 316, 360, 56, muted, lines = 2)
        val w = fit("Concluir")
        choices.button("Concluir", 552 - w, 316, w) { tuning = false; show(Page.STYLE) }
        return@with
    }
    if (style.mascot != 0) {
        choices.label("Arraste o mascote para girar em 3D.", Type.SUPPORT, 0, 176, 552, tint = muted)
        return@with
    }
    choices.label("Formato dos olhos", Type.SUPPORT, 0, 176, 552, tint = muted)
    choices.tabs(shapes.toList(), style.shape, 0, 208, 552, stretch = true) { update(style.copy(shape = it)) }
    choices.box(0, 296, 272, ROW).toggle("Corpo", "", style.body, 0, 272) { update(style.copy(body = !style.body)) }
    // The cheeks and the smile belong to the eyes alone.
    if (!style.body) choices.button("Adereços", 280, 306, 272, role = Role.SECONDARY) {
        openMascotStyle(MascotStyle.LUME)
    }
}

/** A chosen card: brighter, with the accent color around it. */
fun outlined(color: Int, radius: Int) = tile(color, radius).apply { setStroke(3, accent) }

// The mascots come in two styles, each with its own options: Lume's eyes (shape and accessories)
// and the Open Bot Avatar set. The first page offers the styles, the second their options.
enum class MascotStyle(val title: String, val about: String) {
    LUME("Lume", "Só o olhar ou de corpo inteiro, com formato e adereços."),
    OPEN_AVATAR("Open Avatar", "27 mascotes do Open Bot Avatar, de animais a objetos.");

    companion object {
        fun of(mascot: Int) = if (mascot == 0) LUME else OPEN_AVATAR
    }
}

// The Open Bot Avatar mascots in their gallery order, without Lume.
private val openAvatars = gallery.filter { it != 0 }

fun MainActivity.mascots() {
    when (mascotStyle) {
        null -> mascotStyles()
        MascotStyle.LUME -> lumeOptions()
        MascotStyle.OPEN_AVATAR -> openAvatarOptions()
    }
}

fun MainActivity.openMascotStyle(style: MascotStyle?) {
    mascotStyle = style
    show(Page.MASCOTS)
}

private fun MainActivity.mascotStyles() = with(root) {
    head("Mascote") { show(mascotsReturn) }
    val style = look()
    val inUse = MascotStyle.of(style.mascot)
    MascotStyle.entries.forEachIndexed { slot, kind ->
        val chosen = kind == inUse
        val card = box(24 + slot * 462, 84, 450, 372)
        card.contentDescription = kind.title
        card.stateDescription = if (chosen) "Em uso" else null
        card.press(if (chosen) raised else panel, 20) { openMascotStyle(kind) }
        val picture = card.box(12, 12, 426, 204, bg, 12)
        when (kind) {
            MascotStyle.LUME -> picture.place(Eyes(context, style.copy(mascot = 0), Mood.CALM), 87, 17, 252, 170)
            MascotStyle.OPEN_AVATAR -> {
                // A sample of the set, starting with the mascot in use when it is one of them.
                val sample = (listOfNotNull(style.mascot.takeIf { it in openAvatars }) +
                    listOf(1, 7, 13, 2, 18, 26)).distinct().take(6)
                sample.forEachIndexed { i, bot ->
                    picture.place(Eyes(context, style.copy(mascot = bot), Mood.CALM, animate = false),
                        87 + i % 3 * 84, 6 + i / 3 * 96, 84, 94)
                }
            }
        }
        card.label(kind.title, Type.HEADLINE, 24, 228, 402)
        card.label(kind.about, Type.SUPPORT, 24, 264, 402, 48, muted, lines = 2)
        if (chosen) {
            card.icon(R.drawable.ic_check_circle_outline, 24, 328, 24, accent)
            card.label("Em uso", Type.STRONG, 56, 326, 370, tint = accent)
        } else card.label("Ver opções", Type.STRONG, 24, 326, 402)
        card.enter(slot * 40L)
    }
}

/**
 * The header of a style's options: back to the styles, and on the right the mascot in use. Lume
 * shows its saved options while an avatar is in use, with a button that switches to it as it is.
 */
private fun MainActivity.styleHead(kind: MascotStyle, use: (() -> Unit)? = null): TextView = with(root) {
    head(kind.title) { openMascotStyle(null) }
    if (use != null && MascotStyle.of(look().mascot) != kind) corner("Usar o ${kind.title}", 868) { use() }
    else label(currentMascotName(), Type.BODY, 404, 12, 452, 56, muted, alignRight)
}

private fun MainActivity.currentMascotName(): String {
    val style = look()
    return "Em uso: " + when (MascotStyle.of(style.mascot)) {
        MascotStyle.LUME -> "Lume · " + shapes[style.shape.coerceIn(shapes.indices)]
        MascotStyle.OPEN_AVATAR -> bots[style.mascot].title
    }
}

private fun MainActivity.lumeOptions() = with(root) {
    val style = look()
    fun choose(change: (Look) -> Look) {
        val next = change(style.copy(mascot = 0))
        prefs.edit().putInt("mascot", 0).putInt("shape", next.shape)
            .putBoolean("blush", next.blush).putBoolean("smile", next.smile)
            .putBoolean("body", next.body).apply()
        show(Page.MASCOTS)
    }
    styleHead(MascotStyle.LUME) { choose { it } }
    label("Formato dos olhos", Type.SUPPORT, 24, 84, 400, tint = muted)
    shapes.forEachIndexed { i, name ->
        val on = style.shape == i
        val card = box(24 + i * 231, 116, 219, 212)
        card.contentDescription = name
        card.isSelected = on
        card.press(if (on) raised else panel, 20) { choose { it.copy(shape = i) } }
        card.place(Eyes(context, style.copy(mascot = 0, shape = i), Mood.CALM, animate = false), 14, 16, 191, 132)
        card.label(name, Type.STRONG, 0, 164, 219, tint = if (on) accent else white, align = center)
    }
    label("Corpo e adereços", Type.SUPPORT, 24, 344, 400, tint = muted)
    box(24, 376, 296, ROW).toggle("Corpo", "", style.body, 0, 296) { choose { it.copy(body = !style.body) } }
    if (style.body) label("De corpo inteiro, o Lume mostra o que sente com o movimento, sem bochechas nem sorriso.", Type.SUPPORT, 344, 376, 592, ROW, muted, lines = 2)
    else {
        box(332, 376, 296, ROW).toggle("Bochechas", "", style.blush, 0, 296) { choose { it.copy(blush = !style.blush) } }
        box(640, 376, 296, ROW).toggle("Sorriso", "", style.smile, 0, 296) { choose { it.copy(smile = !style.smile) } }
    }
    Unit
}

private fun MainActivity.openAvatarOptions() = with(root) {
    val inUse = styleHead(MascotStyle.OPEN_AVATAR)
    val style = look()
    box(24, 84, 912, 372, panel, 20)
    val grid = rows(24, 84, 912, 372, ((openAvatars.size + 6) / 7) * 96 + 8)
    openAvatars.forEachIndexed { slot, i ->
        val card = grid.box(8 + slot % 7 * 128, 4 + slot / 7 * 96, 128, 96)
        card.contentDescription = bots[i].title
        val mark = card.box(18, 2, 92, 92, raised, 46)
        mark.visibility = if (style.mascot == i) View.VISIBLE else View.INVISIBLE
        card.isSelected = style.mascot == i
        card.press(0, 20) {
            prefs.edit().putInt("mascot", i).apply()
            inUse.text = currentMascotName()
            for (j in 0 until grid.childCount) {
                val item = grid.getChildAt(j) as FrameLayout
                item.isSelected = item === card
                item.getChildAt(0).visibility = if (item.isSelected) View.VISIBLE else View.INVISIBLE
            }
        }
        card.place(Eyes(context, style.copy(mascot = i), Mood.CALM, animate = false), 8, 3, 112, 90)
        card.enter(slot * 8L)
    }
}
