package br.com.lume

import android.graphics.*
import kotlin.math.*

/**
 * The scene of a date: light of its colours on both sides of the background, and one ornament. The ornament stands on
 * [FLOOR] in a square of [SIZE]; the lights fill the sides, of [SIDE_W] by [SIDE_H]. What stays still goes once to a
 * picture, in [art] and [sideArt], and only the rest is drawn on every frame, in [live] and [sideLive].
 */
internal class FestiveScene(val day: Holiday, private val today: java.time.LocalDate = java.time.LocalDate.now()) {
    companion object { const val SIZE = 160; const val FLOOR = 150f; const val SIDE_W = 230; const val SIDE_H = 396 }
    private val theme = day.theme
    private val tones: IntArray = if (theme == Festa.PATRIA) flagTones(day.country.ifEmpty { "BR" }) else theme.colors
    /** The colours of the light on the left and on the right. */
    val sides = if (theme == Festa.PATRIA) glowing().let { (it.firstOrNull() ?: theme.left) to (it.lastOrNull() ?: theme.right) } else theme.left to theme.right
    private val candles = (java.time.temporal.ChronoUnit.DAYS.between(day.from, today).toInt() + 1).coerceIn(1, 8)

    /** The most used colours of a flag, read from its own picture. */
    private fun flagTones(code: String): IntArray {
        val image = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        Pencil().apply { c = Canvas(image); flag(code, 0f, 36f, 36f) }
        val count = HashMap<Int, Int>()
        for (y in 0 until 48 step 2) for (x in 0 until 48 step 2) {
            val p = image.getPixel(x, y)
            if (p ushr 24 > 200) (p and 0xE0E0E0).let { count[it] = (count[it] ?: 0) + 1 }
        }
        image.recycle()
        fun far(a: Int, b: Int) = abs((a shr 16 and 255) - (b shr 16 and 255)) + abs((a shr 8 and 255) - (b shr 8 and 255)) + abs((a and 255) - (b and 255)) > 130
        val best = mutableListOf<Int>()
        for ((tone, _) in count.entries.sortedByDescending { it.value }) if (best.size < 3 && best.all { far(it, tone) }) best += tone
        // Black gets lost at night.
        val list = best.map { if (((it shr 16 and 255) + (it shr 8 and 255) + (it and 255)) < 90) 0x5A5A66 else minOf(it shr 16 and 255 or 0x1F, 255) shl 16 or (minOf(it shr 8 and 255 or 0x1F, 255) shl 8) or minOf(it and 255 or 0x1F, 255) }
        return (list.ifEmpty { listOf(0xFFFFFF) }).toIntArray()
    }

    /** The first two vivid colours of the flag, darker. White and black would only leave the background grey. */
    private fun glowing() = tones.map { listOf(it shr 16 and 255, it shr 8 and 255, it and 255) }.filter { it.max() - it.min() > 70 }.take(2)
        .map { (r, g, b) -> (r * .6f).toInt() shl 16 or ((g * .6f).toInt() shl 8) or (b * .6f).toInt() }

    private fun rnd(i: Int, k: Int = 0): Float { val s = sin(i * 127.1f + k * 311.7f) * 43758.547f; return s - floor(s) }
    /** From 0 to 1 and back, each [i] at its own moment. */
    private fun glow(t: Float, i: Int, speed: Float = 1.3f) = .5f + .5f * sin(t * speed + i * 2.4f)
    private fun sway(t: Float, degrees: Float, speed: Float = 1.1f) = sin(t * speed) * degrees
    private fun tone(i: Int) = tones[i % tones.size]
    private fun Pencil.sparks(t: Float, vararg at: Float) { for (i in at.indices step 2) bulb(at[i], at[i + 1], 2.2f, tone(i / 2), .15f + .85f * glow(t, i / 2)) }

    // ---------- The lights on the sides ----------

    /** Nothing ends at a line: it all fades towards the face. */
    private fun inner(x: Float, right: Boolean) = ((if (right) x else SIDE_W - x) / 90f).coerceIn(0f, 1f)

    /** The cord of the string of lights or of the little flags, and what hangs from it. */
    private inline fun hang(right: Boolean, n: Int, each: (i: Int, x: Float, y: Float) -> Unit) {
        for (i in 0 until n) { val u = (i + .5f) / n; val x = u * SIDE_W; each(i, if (right) SIDE_W - x else x, 26 + 44 * u * (1 - u) * 2 - 14 * u) }
    }
    private fun Pencil.cord(right: Boolean, color: Int) {
        fun y(u: Float) = 26 + 88 * u * (1 - u) - 14 * u
        fun x(u: Float) = if (right) SIDE_W - u * SIDE_W else u * SIDE_W
        for (i in 0 until 12) { val u = i / 12f; val v = (i + 1) / 12f; line(x(u), y(u), x(v), y(v), color, .8f * inner(x(v), right), 1.8f) }
    }

    fun sideArt(p: Pencil, right: Boolean) = with(p) { when (theme) {
        Festa.NATAL -> cord(right, 0x3E8F66)
        Festa.JUNINA -> { cord(right, 0xD9CDB8); hang(right, 7) { i, x, y ->
            val a = inner(x, right); val c = FLAGS[(i + if (right) 2 else 0) % FLAGS.size]
            curve(c, 0f) { moveTo(x - 9, y); lineTo(x + 9, y); lineTo(x + 9, y + 25); lineTo(x, y + 17); lineTo(x - 9, y + 25); close() }
            if (a > 0) { pour(c, .85f * a); this.c.drawPath(path, edge(pale(c), .8f * a, 1.6f)) } } }
        else -> Unit
    } }

    /** With a song playing, [plain], the visualizer is the light, and only what hangs stays. */
    fun sideLive(p: Pencil, right: Boolean, t: Float, plain: Boolean) = with(p) {
        val seed = if (right) 60 else 0
        if (theme == Festa.NATAL) { val on = .5f + .5f * sin(t * 1.9f)
            hang(right, 9) { i, x, y -> val a = if (i % 2 == 0) on else 1 - on; bulb(x, y + 4, 3.3f, BULBS[(i + seed / 20) % BULBS.size], (.3f + .7f * a * a * (3 - 2 * a)) * inner(x, right)) } }
        if (!plain) when (theme.lights) {
            Lights.BOKEH, Lights.CALM -> {
                val calm = theme.lights == Lights.CALM
                for (i in 0 until if (calm) 6 else 15) { val k = i + seed; val size = rnd(k, 2)
                    val x = rnd(k) * SIDE_W + sin(t * .22f + k) * 9; val y = 80 + rnd(k, 1).pow(.65f) * 316 + cos(t * .18f + k * 2) * 9
                    bokeh(x, y, 5 + size * size * 25, tone(i), inner(x, right) * (.14f + (if (calm) .16f else .42f) * glow(t, k, if (calm) .35f else .7f + .5f * rnd(k, 3)) * (1 - .45f * size))) }
            }
            Lights.STARS -> for (i in 0 until 18) { val k = i + seed; val x = rnd(k) * SIDE_W; val y = 40 + rnd(k, 1) * 330; val a = inner(x, right) * (.2f + .8f * glow(t, k, .8f + rnd(k, 3)))
                if (i % 5 == 0) glint(x, y, 6 + 6 * rnd(k, 2), tone(i), a) else dot(x, y, 1f + 1.3f * rnd(k, 2), tone(i), a * .9f) }
            Lights.EMBERS -> {
                for (i in 0 until 5) { val k = i + seed; val x = rnd(k) * SIDE_W; bokeh(x, 250 + rnd(k, 1) * 130, 12 + 18 * rnd(k, 2), tone(i), inner(x, right) * (.10f + .22f * glow(t, k, .7f))) }
                for (i in 0 until 12) { val k = i + seed + 9; val u = (rnd(k) + t * (.05f + .05f * rnd(k, 2))) % 1f; val x = rnd(k, 1) * SIDE_W + sin(t * .9f + k) * 12
                    bulb(x, SIDE_H - u * 330, 1.4f + 1.3f * rnd(k, 3), tone(i), inner(x, right) * sin(u * PI.toFloat()) * (.6f + .4f * glow(t, k, 3f))) }
            }
            Lights.FIREWORKS -> {
                for (i in 0 until 2) { val u = (t / 4.6f + i * .5f + if (right) .27f else 0f); val n = floor(u).toInt() * 2 + i + seed; val k = u - floor(u)
                    burst(34 + rnd(n) * 120 + if (right) 40 else 0, 62 + rnd(n, 1) * 90, 44 + 26 * rnd(n, 2), n, k, right) }
                for (i in 0 until 6) { val k = i + seed; val x = rnd(k) * SIDE_W; bokeh(x, 210 + rnd(k, 1) * 170, 7 + 16 * rnd(k, 2), tone(i), inner(x, right) * (.10f + .26f * glow(t, k, .8f))) }
            }
            Lights.HEARTS -> for (i in 0 until 9) { val k = i + seed; val u = (rnd(k) + t * (.022f + .02f * rnd(k, 2))) % 1f; val x = rnd(k, 1) * SIDE_W + sin(t * .6f + k) * 10
                softHeart(x, SIDE_H - 10 - u * 330, 8 + 15 * rnd(k, 3), tone(i), inner(x, right) * sin(u * PI.toFloat()) * .6f) }
            Lights.BUBBLES -> for (i in 0 until 11) { val k = i + seed; val u = (rnd(k) + t * (.03f + .03f * rnd(k, 2))) % 1f; val x = rnd(k, 1) * SIDE_W + sin(t * .8f + k) * 9
                bubble(x, SIDE_H - u * 340, 5 + 13 * rnd(k, 3), tone(i), inner(x, right) * sin(u * PI.toFloat()) * .75f) }
        }
    }
    /** A firework made of points of light, that opens, falls a little and fades. */
    private fun Pencil.burst(x: Float, y: Float, r: Float, n: Int, k: Float, right: Boolean) {
        if (k > .62f) return
        val u = k / .62f; val open = 1 - (1 - u).pow(3); val a = (1 - u).pow(1.3f); val color = tone(n)
        light(x, y, r * .4f, color, a * .5f)
        for (i in 0 until 14) { val angle = i * PI.toFloat() / 7 + n; val dx = cos(angle); val dy = sin(angle)
            for (j in 0..2) { val d = r * open * (1 - j * .17f); val px = x + dx * d; bulb(px, y + dy * d + u * u * r * .3f, 1.9f - j * .45f, color, a * (1 - j * .3f) * inner(px, right)) } }
    }

    // ---------- What stays still in the ornament ----------

    fun art(p: Pencil) = with(p) { tint = theme.tint; light(80f, 90f, 26f, a = .5f); when (theme) {
        Festa.NATAL -> {
            form(0x8A5A3C) { addRect(60f, 134f, 76f, 150f, Path.Direction.CW) }
            form(0x2FA36B, .92f) {
                moveTo(68f, 30f); quadTo(60f, 50f, 44f, 62f); lineTo(54f, 63f); quadTo(46f, 82f, 29f, 96f); lineTo(42f, 97f); quadTo(34f, 118f, 14f, 134f)
                quadTo(68f, 145f, 122f, 134f); quadTo(102f, 118f, 94f, 97f); lineTo(107f, 96f); quadTo(90f, 82f, 82f, 63f); lineTo(92f, 62f); quadTo(76f, 50f, 68f, 30f); close()
            }
            curve(0xFFD166, .75f, 2f) { moveTo(50f, 72f); quadTo(68f, 86f, 90f, 74f); moveTo(38f, 104f); quadTo(66f, 124f, 102f, 104f) }
            form(0x4C86D9, .95f) { addRoundRect(100f, 132f, 124f, 150f, 3f, 3f, Path.Direction.CW) }; line(112f, 132f, 112f, 150f, 0xEAF2FF)
            form(0xDB4B58, .95f) { addRoundRect(120f, 122f, 152f, 150f, 3f, 3f, Path.Direction.CW) }
            line(136f, 122f, 136f, 150f, tint, 1f, 3.4f); curve(tint, 1f, 3f) { moveTo(136f, 121f); cubicTo(122f, 108f, 118f, 120f, 136f, 121f); cubicTo(154f, 120f, 150f, 108f, 136f, 121f) }
        }
        Festa.ANO_NOVO -> for ((x, turn) in listOf(48f to 14f, 112f to -14f)) at(x, 126f, turn) {
            c.drawPath(path.apply { rewind(); moveTo(-13f, -48f); lineTo(13f, -48f); quadTo(12f, -20f, 0f, -15f); quadTo(-12f, -20f, -13f, -48f); close() }, fill(0xFFC64D, .85f))
            form(0xCFE0FF, .16f, Pencil.LINE) { moveTo(-14f, -66f); lineTo(14f, -66f); quadTo(14f, -20f, 0f, -14f); quadTo(-14f, -20f, -14f, -66f); close() }
            line(0f, -14f, 0f, 22f); line(-12f, 22f, 12f, 22f)
        }
        Festa.REIS -> {
            form(0xF5B93A, .92f) { moveTo(38f, 146f); lineTo(30f, 92f); lineTo(56f, 116f); lineTo(80f, 80f); lineTo(104f, 116f); lineTo(130f, 92f); lineTo(122f, 146f); close() }
            line(42f, 134f, 118f, 134f, 0xFFF3CF, .8f); for ((i, k) in listOf(29f to 86f, 80f to 73f, 131f to 86f).withIndex()) dot(k.first, k.second, 5f, intArrayOf(0xE86A7A, 0x7CC4FF, 0x8FE0A0)[i])
        }
        Festa.CARNAVAL -> {
            for ((i, turn) in listOf(-44f, 44f, -23f, 23f, 0f).withIndex()) at(80f, 94f, turn) { form(intArrayOf(0x39B8E0, 0x39B8E0, 0xF0569E, 0xF0569E, 0xFFC93C)[i], .9f) { leaf(72f, .32f) }; line(0f, -12f, 0f, -52f, 0xFFFFFF, .45f, 1.6f) }
            form(0x8E3FC4, .95f) { moveTo(80f, 94f); cubicTo(60f, 72f, 22f, 74f, 14f, 92f); cubicTo(18f, 134f, 58f, 144f, 80f, 118f); cubicTo(102f, 144f, 142f, 134f, 146f, 92f); cubicTo(138f, 74f, 100f, 72f, 80f, 94f); close() }
            for (x in listOf(48f, 112f)) { path.rewind(); path.addOval(x - 14, 97f, x + 14, 111f, Path.Direction.CW); c.drawPath(path, fill(0x1C0E2A)); c.drawPath(path, edge(0xFFD54F, 1f)) }
        }
        Festa.PASCOA -> {
            form(0xF4E6EC, .92f) {
                addOval(32f, 78f, 104f, 148f, Path.Direction.CW)
                for ((x, turn) in listOf(54f to -10f, 82f to 10f)) op(Path().apply { addOval(x - 11, 24f, x + 11, 96f, Path.Direction.CW); transform(Matrix().apply { setRotate(turn, x, 96f) }) }, Path.Op.UNION)
            }
            line(50f, 44f, 53f, 72f, 0xF08DB5, .9f, 6f); line(86f, 44f, 83f, 72f, 0xF08DB5, .9f, 6f)
            for (x in listOf(44f, 92f)) dot(x, 121f, 6f, 0xF08DB5, .5f)
            dot(68f, 117f, 3.6f, 0xE86A98); arc(63.5f, 121f, 4.5f, 10f, 150f, 0x5A3A48, w = 2.2f); arc(72.5f, 121f, 4.5f, 20f, 150f, 0x5A3A48, w = 2.2f)
        }
        Festa.SANTA -> { form(0xF3E3CC, .85f) { addRoundRect(66f, 80f, 94f, 148f, 4f, 4f, Path.Direction.CW) }; line(46f, 150f, 114f, 150f); line(80f, 80f, 80f, 72f) }
        Festa.JUNINA -> for (turn in listOf(16f, -16f)) at(80f, 139f, turn) { form(0xA0683E, .95f) { addRoundRect(-46f, -7f, 46f, 7f, 7f, 7f, Path.Direction.CW) }; ring(-40f, 0f, 3f, 5f, 0xE8BE92) }
        Festa.FLORES -> {
            curve(0x7FD69A, w = 3.4f) { moveTo(80f, 150f); quadTo(76f, 128f, 79f, 98f) }
            at(78f, 138f, -58f) { form(0x3FAE6C, .9f) { leaf(38f) } }; at(77f, 128f, 56f) { form(0x3FAE6C, .9f) { leaf(34f) } }
        }
        Festa.PAIS -> {
            curve(0xFFE6A8, w = 4f) { moveTo(52f, 46f); cubicTo(22f, 42f, 26f, 86f, 60f, 86f); moveTo(108f, 46f); cubicTo(138f, 42f, 134f, 86f, 100f, 86f) }
            form(0xF5B93A, .95f) { moveTo(50f, 34f); lineTo(110f, 34f); quadTo(112f, 96f, 80f, 104f); quadTo(48f, 96f, 50f, 34f); close() }
            line(80f, 104f, 80f, 128f, 0xFFE6A8, w = 6f); form(0x4C86D9, .9f) { addRoundRect(52f, 126f, 108f, 149f, 5f, 5f, Path.Direction.CW) }
        }
        Festa.HALLOWEEN -> {
            curve(0x8FBF6A, w = 5f) { moveTo(80f, 62f); quadTo(80f, 46f, 94f, 40f) }
            form(0xEE7A24, .95f) { addOval(16f, 62f, 72f, 146f, Path.Direction.CW); for (x in listOf(46f, 88f)) op(Path().apply { addOval(x, 60f, if (x < 50) 114f else 144f, 148f, Path.Direction.CW) }, Path.Op.UNION) }
            curve(0x7E3208, .55f, 2.4f) { moveTo(62f, 64f); quadTo(40f, 104f, 62f, 145f); moveTo(98f, 64f); quadTo(120f, 104f, 98f, 145f) }
        }
        Festa.MUERTOS -> {
            form(0xF3EBDD, .92f) {
                moveTo(80f, 30f); cubicTo(26f, 30f, 18f, 80f, 34f, 100f); quadTo(42f, 110f, 52f, 112f); lineTo(54f, 138f); quadTo(80f, 150f, 106f, 138f); lineTo(108f, 112f)
                quadTo(118f, 110f, 126f, 100f); cubicTo(142f, 80f, 134f, 30f, 80f, 30f); close()
            }
            curve(0x5A3A48, .7f, 2f) { for (x in listOf(68f, 80f, 92f)) { moveTo(x, 126f); lineTo(x, 142f) } }; curve(0x5A3A48) { moveTo(80f, 100f); lineTo(75f, 109f); moveTo(80f, 100f); lineTo(85f, 109f) }
            for (i in 0 until 6) at(80f, 50f, i * 60f) { form(if (i % 2 == 0) 0xF0569E else 0xFF9A3D, 1f) { leaf(13f, .8f) } }; dot(80f, 50f, 3.4f, 0xFFE08A)
            for (s in listOf(-1, 1)) for (i in 0..1) dot(80f + s * (30 + i * 9), 116f - i * 9, 2.6f, if (i == 0) 0x39B8A0 else 0xF0569E)
            for (x in listOf(58f, 102f)) for (i in 0 until 8) dot(x + cos(i * PI.toFloat() / 4) * 15, 84f + sin(i * PI.toFloat() / 4) * 15, 4.6f, if (i % 2 == 0) 0xFF9A3D else 0xF0569E)
        }
        Festa.LUA -> {
            light(86f, 74f, 24f, a = .8f); form(0xFFE08A, .95f) { addCircle(86f, 74f, 48f, Path.Direction.CW) }
            dot(72f, 62f, 9f, 0xC79A3E, .4f); dot(106f, 86f, 6.5f, 0xC79A3E, .4f); dot(100f, 52f, 4.4f, 0xC79A3E, .4f); dot(74f, 96f, 5f, 0xC79A3E, .4f)
            for ((x, y, w) in listOf(Triple(48f, 128f, 40f), Triple(104f, 142f, 38f))) form(0x9DB4E8, .75f) { addRoundRect(x - w, y - 7, x + w, y + 7, 7f, 7f, Path.Direction.CW) }
        }
        Festa.PATRICK -> {
            curve(0x7FD69A, w = 4f) { moveTo(80f, 80f); quadTo(82f, 122f, 104f, 148f) }
            for (i in 0 until 4) at(80f, 80f, 45f + i * 90) { form(0x35A85C, .95f) { heart(0f, 0f, 27f) }; line(0f, -8f, 0f, -26f, 0xC6F0C8, .6f, 1.8f) }
        }
        Festa.DIWALI -> {
            form(0xC2552E, .95f) { moveTo(18f, 104f); quadTo(80f, 122f, 142f, 104f); quadTo(130f, 148f, 80f, 148f); quadTo(30f, 148f, 18f, 104f); close() }
            for (i in -2..2) { dot(80f + i * 19, 131f - abs(i) * 2.5f, 4f, 0xFFD27A); dot(80f + i * 19, 131f - abs(i) * 2.5f, 1.8f, 0x8E2A6E) }
        }
        Festa.HOLI -> for ((i, k) in listOf(Triple(56f, 106f, 40f), Triple(106f, 106f, 40f), Triple(81f, 64f, 40f)).withIndex()) form(intArrayOf(0xF0459E, 0x2FA8E0, 0xFFC22E)[i], .72f) { addCircle(k.first, k.second, k.third, Path.Direction.CW) }
        Festa.EID -> form(0xF7C95C, .95f) { addCircle(74f, 92f, 56f, Path.Direction.CW); op(Path().apply { addCircle(96f, 80f, 46f, Path.Direction.CW) }, Path.Op.DIFFERENCE) }
        Festa.HANUKA -> {
            for (k in 1..4) { arc(80f, 72f, k * 16f, 0f, 180f, 0xF7CF72, 1f, 4f); for (s in listOf(-1, 1)) line(80f + s * k * 16, 71f, 80f + s * k * 16, 58f, 0xBFDcFF, 1f, 5f) }
            line(80f, 64f, 80f, 148f, 0xF7CF72, 1f, 4.4f); line(80f, 62f, 80f, 44f, 0xBFDCFF, 1f, 5f); line(52f, 149f, 108f, 149f, 0xF7CF72, 1f, 5f)
        }
        Festa.TERRA -> {
            line(80f, 58f, 80f, 32f, 0x7FD69A, w = 4f); for (s in listOf(-1, 1)) at(80f, 42f, s * 58f) { form(0x3FAE6C, .95f) { leaf(30f, .55f) } }
            form(0x2F86D0, .95f) { addCircle(80f, 102f, 47f, Path.Direction.CW) }
        }
        Festa.PATRIA -> { line(38f, 22f, 38f, 150f, 0xD8DEEA, w = 4f); dot(38f, 18f, 5f, 0xFFD166); flag(day.country.ifEmpty { "BR" }, 40f, 82f, 70f) }
        Festa.CONSCIENCIA -> {
            form(0xA8552A, .95f) { moveTo(38f, 48f); quadTo(42f, 92f, 66f, 108f); lineTo(56f, 149f); lineTo(104f, 149f); lineTo(94f, 108f); quadTo(118f, 92f, 122f, 48f); close() }
            form(0xF3DCB4, 1f) { addOval(38f, 37f, 122f, 59f, Path.Direction.CW) }
            for ((k, y) in listOf(70f, 82f, 94f).withIndex()) curve(intArrayOf(0xFFC93C, 0x62C06E, 0xF0564A)[k], 1f, 3f) { val w = 33f - k * 6; moveTo(80 - w, y); for (i in 1..6) lineTo(80 - w + i * w / 3, y + if (i % 2 == 1) 7 else 0) }
        }
        Festa.PAPOULAS -> {
            curve(0x7FB58A, w = 3.4f) { moveTo(84f, 150f); quadTo(74f, 124f, 80f, 92f) }; at(80f, 138f, 52f) { form(0x5E9A70, .85f) { leaf(34f, .34f) } }
            for ((x, y) in listOf(80f to 46f, 54f to 62f, 106f to 62f, 80f to 76f)) form(0xD23A42, .82f) { addOval(x - 30, y - 25, x + 30, y + 25, Path.Direction.CW) }
            dot(80f, 62f, 11f, 0x1E1A24); for (i in 0 until 8) dot(80f + cos(i * PI.toFloat() / 4) * 15, 62f + sin(i * PI.toFloat() / 4) * 15, 1.8f, 0x1E1A24)
        }
        Festa.AGUA -> { form(0x35A8E0, .9f) { moveTo(80f, 18f); cubicTo(74f, 36f, 46f, 58f, 46f, 84f); cubicTo(46f, 130f, 114f, 130f, 114f, 84f); cubicTo(114f, 58f, 86f, 36f, 80f, 18f); close() }; arc(80f, 84f, 22f, 100f, 60f, 0xE8FAFF, 1f, 4f) }
        Festa.TANABATA -> {
            curve(0x7FD69A, w = 4f) { moveTo(18f, 150f); quadTo(34f, 58f, 136f, 26f) }
            for ((x, y, turn) in listOf(Triple(136f, 26f, 62f), Triple(128f, 29f, 108f), Triple(100f, 38f, 20f), Triple(54f, 66f, -10f), Triple(28f, 106f, -60f))) at(x, y, turn) { form(0x3FAE6C, .9f) { leaf(28f, .34f) } }
        }
        Festa.VERAO -> { light(80f, 88f, 26f, a = .8f); form(0xFFC93C, .98f) { addCircle(80f, 88f, 29f, Path.Direction.CW) } }
        Festa.LIVROS -> {
            form(0x3F74C4, .95f) { addRoundRect(10f, 72f, 150f, 148f, 5f, 5f, Path.Direction.CW) }
            form(0xF6EAD6, .95f) { moveTo(80f, 76f); quadTo(54f, 60f, 18f, 68f); lineTo(18f, 138f); quadTo(54f, 130f, 80f, 145f); quadTo(106f, 130f, 142f, 138f); lineTo(142f, 68f); quadTo(106f, 60f, 80f, 76f); close() }
            line(80f, 76f, 80f, 145f, 0xB58E5E); for (r in 0..2) curve(0xB58E5E, .8f, 2f) { val y = 86f + r * 15; moveTo(30f, y); quadTo(52f, y - 3, 68f, y + 5); moveTo(130f, y); quadTo(108f, y - 3, 92f, y + 5) }
        }
        Festa.NAMORADOS, Festa.CRIANCAS, Festa.LUNAR, Festa.GRACAS, Festa.TRABALHO -> Unit
    } }

    // ---------- What moves in the ornament ----------

    fun live(p: Pencil, t: Float) = with(p) { tint = theme.tint; when (theme) {
        Festa.NATAL -> {
            light(68f, 24f, 9f, a = .6f + .4f * glow(t, 0, .9f)); c.drawPath(path.apply { rewind(); star(68f, 24f, 13f) }, fill(0xFFDF8A))
            // Two strings of lights that take turns, as on a real tree.
            val on = .5f + .5f * sin(t * 1.9f)
            for ((i, k) in LIGHTS.withIndex()) { val a = if (i % 2 == 0) on else 1 - on; bulb(k.first, k.second, 3.1f, BULBS[i % BULBS.size], .3f + .7f * a * a * (3 - 2 * a)) }
        }
        Festa.ANO_NOVO -> {
            for ((k, g) in listOf(48f to 14f, 112f to -14f).withIndex()) at(g.first, 126f, g.second) {
                for (i in 0..3) { val u = (t * .28f + i / 4f + k * .17f) % 1f; dot(sin(i * 2f + k + t) * 5, -20f - u * 26, 1.9f, 0xFFF6DC, sin(u * PI.toFloat())) }
            }
            glint(80f, 44f, 10f + 5 * glow(t, 0, 1.6f), tint, .5f + .5f * glow(t, 0, 1.6f))
        }
        Festa.REIS -> { val u = glow(t, 0, 1.5f); light(80f, 34f, 12f, a = .5f + .5f * u); c.drawPath(path.apply { rewind(); star(80f, 34f, 16f + 5 * u, 4, .22f) }, fill(0xFFE9A8)) }
        Festa.CARNAVAL -> sparks(t, 14f, 60f, 26f, 28f, 134f, 28f, 148f, 60f)
        Festa.PASCOA -> {
            val open = if (t % 4.2f > .16f) 1f else .15f
            for (x in listOf(54f, 82f)) at(x, 107f) { c.scale(1f, open); dot(0f, 0f, 4.4f, 0x4A2F3C); dot(1.4f, -1.6f, 1.4f, 0xFFFFFF) }
            at(130f, 148f, sway(t, 7f, 1.6f)) { sprite(1, -26f, -50f, 26f, 4f) {
                form(0x7FD6F0, .95f) { moveTo(0f, 0f); cubicTo(-28f, 0f, -21f, -46f, 0f, -46f); cubicTo(21f, -46f, 28f, 0f, 0f, 0f); close() }
                curve(0xFFF0A8, 1f, 4f) { moveTo(-18f, -18f); lineTo(-11f, -25f); lineTo(-4f, -17f); lineTo(4f, -25f); lineTo(11f, -17f); lineTo(18f, -24f) }; for (x in -1..1) dot(x * 8f, -8f, 2.4f, 0xF08DB5)
            } }
        }
        Festa.SANTA -> flame(80f, 73f, 34f, t * .7f)
        Festa.JUNINA -> { flame(56f, 136f, 48f, t + 2); flame(106f, 136f, 44f, t + 4); flame(80f, 138f, 88f, t) }
        Festa.FLORES -> at(80f, 60f, sway(t, 6f)) { sprite(1, -52f, -52f, 52f, 52f) {
            for (i in 0 until 8) at(0f, 0f, i * 45f) { form(if (i % 2 == 0) 0xF26FA6 else 0xF9A3C6, .95f) { addOval(-13f, -48f, 13f, -8f, Path.Direction.CW) } }; form(0xFFC93C, 1f) { addCircle(0f, 0f, 13f, Path.Direction.CW) } } }
        Festa.NAMORADOS -> {
            val beat = max(0f, sin(t * 2.4f)).pow(6)
            light(68f, 104f, 24f, 0xFF4D73, .4f + .5f * beat)
            at(68f, 144f, -6f, 1 + .06f * beat) { sprite(1, -62f, -90f, 62f, 6f) { form(0xE8365C, .97f) { heart(0f, 0f, 50f) }; arc(-26f, -54f, 14f, 170f, 90f, 0xFFFFFF, .7f, 4f) } }
            at(126f, 72f, 12f, 1 + .08f * max(0f, sin(t * 2.4f - .6f)).pow(6)) { sprite(2, -28f, -42f, 28f, 4f) { form(0xFF8FA8, .97f) { heart(0f, 0f, 22f) } } }
        }
        Festa.PAIS -> { val u = glow(t, 0, 1.4f); light(80f, 64f, 8f, 0xFFF3CF, .3f + .5f * u); c.drawPath(path.apply { rewind(); star(80f, 64f, 15f) }, fill(0xFFFBEC)) }
        Festa.CRIANCAS -> at(88f, 60f, sway(t, 7f)) {
            curve(0xFFFFFF, .75f, 2f) { moveTo(0f, 46f); cubicTo(-22f, 60f + sway(t, 4f), 6f, 74f, -20f, 92f) }
            for ((i, k) in listOf(-8f to 57f, -6f to 74f, -20f to 92f).withIndex()) at(k.first, k.second, i * 16f - 10) { sprite(2 + i, -12f, -8f, 12f, 8f) { form(tones[i], .95f) { moveTo(-9f, -6f); lineTo(9f, 6f); lineTo(9f, -6f); lineTo(-9f, 6f); close() } } }
            sprite(1, -44f, -58f, 44f, 52f) {
                val parts = listOf(floatArrayOf(0f, -52f, 38f, -8f), floatArrayOf(0f, -52f, -38f, -8f), floatArrayOf(0f, 46f, 38f, -8f), floatArrayOf(0f, 46f, -38f, -8f))
                for ((i, k) in parts.withIndex()) form(intArrayOf(0xF0564A, 0xFFC93C, 0x3FA8E8, 0x4FC07A)[i], .95f) { moveTo(k[0], k[1]); lineTo(k[2], k[3]); lineTo(0f, -8f); close() }
            }
        }
        Festa.HALLOWEEN -> {
            val a = .86f + .14f * sin(t * 2.1f) * sin(t * 3.7f)
            light(80f, 106f, 24f, 0xFFC24D, .55f * a)
            c.drawPath(path.apply { rewind(); for (x in listOf(58f, 102f)) { moveTo(x, 84f); lineTo(x + 11, 101f); lineTo(x - 11, 101f); close() }
                moveTo(46f, 112f); lineTo(59f, 118f); lineTo(70f, 114f); lineTo(80f, 119f); lineTo(90f, 114f); lineTo(101f, 118f); lineTo(114f, 112f); quadTo(80f, 150f, 46f, 112f); close() }, fill(0xFFE27A, a))
        }
        Festa.MUERTOS -> for (x in listOf(58f, 102f)) { dot(x, 84f, 12f, 0x2E1826); light(x, 84f, 5f, 0xFFC24D, .3f + .7f * glow(t, 0, .9f)); dot(x, 84f, 4f, 0xFFD27A, .5f + .5f * glow(t, 0, .9f)) }
        Festa.LUNAR -> at(80f, 4f, sway(t, 5f)) {
            light(0f, 70f, 26f, 0xFF7A4D, .55f + .25f * glow(t, 0))
            sprite(1, -56f, 0f, 56f, 150f) {
                line(0f, 2f, 0f, 30f, 0xFFD98A); form(0xE0392F, .97f) { addOval(-50f, 32f, 50f, 108f, Path.Direction.CW) }; ring(0f, 70f, 27f, 38f, 0xFFC46B, .7f); line(0f, 32f, 0f, 108f, 0xFFC46B, .7f)
                for (y in listOf(31f, 109f)) line(-17f, y, 17f, y, 0xFFCB4D, 1f, 7f); for (x in -2..2) line(x * 4f, 114f, x * 4.6f, 144f - abs(x) * 4, 0xFFCB4D, 1f, 2.2f)
            }
            light(0f, 70f, 11f, 0xFFE9A0, .45f + .35f * glow(t, 0))
        }
        Festa.DIWALI -> flame(80f, 108f, 70f, t)
        Festa.EID -> at(118f, 10f, sway(t, 8f)) { line(0f, 0f, 0f, 44f, 0xFFE9B0, .8f, 1.8f); light(0f, 64f, 10f, a = .5f + .4f * glow(t, 0)); sprite(1, -24f, 42f, 24f, 88f) { form(0xFFD166, 1f) { star(0f, 65f, 19f) } } }
        Festa.HANUKA -> { flame(80f, 42f, 24f, t); for (i in 0 until candles) flame(80f + intArrayOf(4, 3, 2, 1, -1, -2, -3, -4)[i] * 16, 56f, 19f, t + i) }
        Festa.GRACAS -> at(80f, 136f, 14f + sway(t, 6f, .9f)) { sprite(1, -54f, -120f, 54f, 22f) {
            form(0xE8702A, .97f) { moveTo(0f, -116f); cubicTo(28f, -94f, 54f, -62f, 41f, -30f); cubicTo(32f, -8f, 10f, -4f, 0f, 0f); cubicTo(-10f, -4f, -32f, -8f, -41f, -30f); cubicTo(-54f, -62f, -28f, -94f, 0f, -116f); close() }
            line(0f, -96f, 0f, 16f, 0xFFE0A8, 1f, 3f); curve(0xFFE0A8, .85f, 2.2f) { for ((y, w) in listOf(-14f to 26f, -36f to 30f, -58f to 23f, -78f to 14f)) for (s in listOf(-1, 1)) { moveTo(0f, y); lineTo(s * w, y - 18) } }
        } }
        Festa.TRABALHO -> for ((n, k) in listOf(floatArrayOf(66f, 94f, 1f, 9f), floatArrayOf(124f, 46f, .56f, -16f)).withIndex()) at(k[0], k[1], (t * k[3] + n * 12) % 360, k[2]) { sprite(1 + n, -60f, -60f, 60f, 60f) {
            form(if (n == 0) 0xF0A63C else 0x8FA6C4, .97f) { for (i in 0 until 8) for ((d, r) in listOf(-17f to 42f, -11f to 56f, 11f to 56f, 17f to 42f)) { val a = (i * 45 + d) * PI.toFloat() / 180; if (i == 0 && d == -17f) moveTo(cos(a) * r, sin(a) * r) else lineTo(cos(a) * r, sin(a) * r) }; close() }
            dot(0f, 0f, 17f, 0x1E1A24, .85f); ring(0f, 0f, 17f, color = 0xFFF3DC)
        } }
        Festa.TERRA -> {
            // The land goes by, inside the circle.
            c.save(); c.clipPath(GLOBE)
            for (i in 0..1) { val x = 80f - 47 + ((t * 7 + i * 118) % 236) - 60; at(x, 102f) { sprite(1, -44f, -46f, 44f, 46f) {
                form(0x4FBF6E, .97f, 0xC8F0CC) { moveTo(-26f, -36f); cubicTo(-2f, -46f, 14f, -30f, 4f, -16f); cubicTo(-4f, -6f, -12f, -8f, -8f, 2f); cubicTo(6f, 4f, 10f, 18f, -2f, 38f); cubicTo(-14f, 26f, -12f, 12f, -20f, 2f); cubicTo(-34f, -10f, -38f, -26f, -26f, -36f); close() }
                form(0x4FBF6E, .97f, 0xC8F0CC) { moveTo(24f, -20f); cubicTo(42f, -24f, 42f, 2f, 30f, 14f); cubicTo(18f, 10f, 14f, -12f, 24f, -20f); close() }
            } } }
            c.restore(); ring(80f, 102f, 47f, color = 0xD6ECFF); arc(80f, 102f, 37f, 195f, 50f, 0xFFFFFF, .6f, 4f)
        }
        Festa.CONSCIENCIA -> for (i in 0..1) { val u = glow(t, i, 2.2f); arc(80f, 38f, 20f + i * 12, 225f, 90f, tint, .2f + .8f * u, 3.4f) }
        Festa.AGUA -> for (i in 0..1) { val u = (t * .3f + i * .5f) % 1f; ring(80f, 138f, 16f + 54 * u, 3f + 8 * u, 0x9ADFFF, 1 - u) }
        Festa.TANABATA -> for ((i, k) in listOf(46f to 76f, 82f to 48f, 116f to 33f).withIndex()) at(k.first, k.second, sway(t + i * .8f, 7f, 1.4f)) {
            sprite(1 + i, -14f, 0f, 14f, 68f) { line(0f, 0f, 0f, 12f, 0xFFFFFF, .8f, 1.8f); form(intArrayOf(0xF0569E, 0xFFC93C, 0x5CA8FF)[i], .95f) { addRoundRect(-11f, 12f, 11f, 64f, 3f, 3f, Path.Direction.CW) }; for (y in 0..2) line(0f, 24f + y * 12, 0f, 29f + y * 12, 0xFFFFFF, .8f, 2f) } }
        Festa.VERAO -> at(80f, 88f, t * 6f % 360) { sprite(1, -66f, -66f, 66f, 66f) { for (i in 0 until 12) at(0f, 0f, i * 30f) { line(0f, -40f, 0f, if (i % 2 == 0) -61f else -51f, 0xFFDB6B, 1f, 5f) } } }
        Festa.LIVROS -> for (i in 0..2) { val u = (t * .16f + i / 3f) % 1f; glint(62f + i * 18 + sin(t + i) * 4, 62f - u * 48, 8f, tint, sin(u * PI.toFloat())) }
        Festa.LUA, Festa.PATRICK, Festa.HOLI, Festa.PATRIA, Festa.PAPOULAS -> Unit
    } }
}

private val LIGHTS = listOf(68f to 50f, 54f to 75f, 70f to 80f, 86f to 76f, 42f to 107f, 58f to 114f, 76f to 115f, 94f to 108f, 32f to 128f, 104f to 126f, 68f to 98f)
private val BULBS = intArrayOf(0xFF6B6B, 0xFFD24D, 0x6BE0A0, 0x6BB8FF, 0xFF9AD8)
private val FLAGS = intArrayOf(0xF0564A, 0xFFC93C, 0x4FC07A, 0x3FA8E8, 0xF07AB8)
private val GLOBE = Path().apply { addCircle(80f, 102f, 46f, Path.Direction.CW) }
