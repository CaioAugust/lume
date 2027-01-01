package br.com.lume

/** Where an app goes in Aplicativos. A [wide] one takes two places and says what it does. */
data class Spot(val x: Int, val row: Int, val w: Int, val wide: Boolean, val inset: Int)

/**
 * Shares the two rows of the screen among any number of apps, in the same order and with no hole at the end.
 * An odd number leaves one place over: it goes to the last of [talkers], the apps with something to say, or to the last app.
 */
fun appGrid(count: Int, talkers: List<Int>): List<Spot> {
    val columns = maxOf((count + 1) / 2, 1)
    val pitch = 912 / columns
    // Two places at the end of the first row would not fit there, and would open a hole.
    val wide = if (count % 2 == 0 || count < 3) -1 else talkers.lastOrNull { it in 0 until count && it != columns - 1 } ?: (count - 1)
    val spots = mutableListOf<Spot>()
    var place = 0
    for (i in 0 until count) {
        val span = if (i == wide) 2 else 1
        spots += Spot(24 + place % columns * pitch, place / columns, pitch * span, span == 2, ((pitch - 112) / 2).coerceIn(4, 20))
        place += span
    }
    return spots
}
