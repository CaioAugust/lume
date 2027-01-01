package br.com.lume

import kotlin.math.pow
import kotlin.math.roundToInt

// Theme colors are plain ARGB ints, free of Android classes so unit tests can check them.
// Indices are stable: preferences store the color itself and the Companion protocol sends the index.
val colors = listOf(0xffc8b5ff, 0xff83dbff, 0xff80e7bf, 0xffffca73, 0xffff98be, 0xffffffff,
    0xffff9f8f, 0xffffb067, 0xffdcef7c, 0xff9fe58a, 0xff6fe3d8, 0xffa3b8ff, 0xffe3a6ff).map { it.toInt() }
val colorNames = listOf("Lavanda", "Azul", "Menta", "Mel", "Rosa", "Branco",
    "Coral", "Laranja", "Limão", "Verde", "Turquesa", "Céu", "Lilás")
// Display order by hue, in two rows of seven with the custom swatch last.
val colorOrder = listOf(6, 7, 3, 8, 9, 2, 10, 1, 11, 0, 12, 4, 5)

// Accent text sits on near-black cards and dark ink sits on the accent: both need a light accent.
const val MIN_LUMINANCE = .42

fun hex(color: Int) = "#%06x".format(color and 0xffffff)

private fun linear(channel: Int) = (channel / 255.0).let { if (it <= .04045) it / 12.92 else ((it + .055) / 1.055).pow(2.4) }
fun luminance(color: Int) = .2126 * linear(color shr 16 and 255) + .7152 * linear(color shr 8 and 255) + .0722 * linear(color and 255)

// Lifts a color toward white, keeping its hue, until it is light enough for the theme.
fun legible(color: Int): Int {
    val rgb = intArrayOf(color shr 16 and 255, color shr 8 and 255, color and 255)
    var mix = 0
    while (true) {
        val out = rgb.fold(0xff) { acc, c -> acc shl 8 or (c + (255 - c) * mix / 100) }
        if (luminance(out) >= MIN_LUMINANCE || mix >= 100) return out
        mix += 2
    }
}

// Custom color: any hue, from white (vivid 0) to the most saturated legible tone (vivid 1).
fun themeColor(hue: Float, vivid: Float): Int {
    val h = ((hue % 360f) + 360f) % 360f / 60f
    val s = vivid.coerceIn(0f, 1f)
    fun channel(n: Float): Int {
        val k = (n + h) % 6f
        return (255 * (1 - s * minOf(k, 4f - k, 1f).coerceAtLeast(0f))).roundToInt()
    }
    return legible((0xff shl 24) or (channel(5f) shl 16) or (channel(3f) shl 8) or channel(1f))
}

// Hue in degrees and saturation, to place the custom color pickers on an existing color.
fun hueAndVivid(color: Int): Pair<Float, Float> {
    val r = (color shr 16 and 255).toFloat()
    val g = (color shr 8 and 255).toFloat()
    val b = (color and 255).toFloat()
    val max = maxOf(r, g, b)
    val range = max - minOf(r, g, b)
    val hue = when {
        range == 0f -> 0f
        max == r -> 60 * ((g - b) / range)
        max == g -> 60 * ((b - r) / range + 2)
        else -> 60 * ((r - g) / range + 4)
    }
    return (hue + 360f) % 360f to if (max == 0f) 0f else range / max
}

// Closest preset, for Android widgets themed through static style overlays.
fun nearestPreset(color: Int) = colors.indices.minBy { i ->
    (0..2).sumOf { shift -> ((colors[i] shr shift * 8 and 255) - (color shr shift * 8 and 255)).let { it * it } }
}
