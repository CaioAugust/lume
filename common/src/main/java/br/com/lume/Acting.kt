package br.com.lume

import kotlin.math.*

/*
 * The mascot's animation engine. Everything it does is written once, here, as scores: parts of the mascot
 * moving through keys over time. Lume's eyes and the Open Avatars play the same scores.
 *
 * The body (X, Y, ROLL, SX, SY) is moved by Eyes, from outside, so it is the same for the three styles.
 * The head and the eyes are drawn by each style: Eyes draws Lume's, and tools/motor/acting.js plays the same
 * scores inside the pages of the other two. What goes around the mascot, such as notes and hearts, is in Props.
 */

/** X and Y in hundredths of the face's height, down and right positive. ROLL in degrees. SX and SY are sizes about
 *  the base. YAW, PITCH, GX and GY go from -1 to 1, right and down positive. LIDS is 1 open and 0 shut. */
enum class Part(val rest: Float = 0f) {
    X, Y, ROLL, SX(1f), SY(1f), YAW, PITCH, GX, GY, LIDS(1f);
    val head get() = this >= YAW
    operator fun invoke(vararg keys: Pair<Number, Number>) = Track(this, FloatArray(keys.size * 2) { (if (it % 2 == 0) keys[it / 2].first else keys[it / 2].second).toFloat() })
    /** The same value all along. */
    operator fun invoke(value: Number) = invoke(0 to value)
}

/** Moments from 0 to 1, each with a value. Between two of them the part eases in and out. */
class Track(val part: Part, val keys: FloatArray) {
    fun at(u: Float): Float {
        var i = 0
        while (i + 2 < keys.size && keys[i + 2] <= u) i += 2
        if (i + 2 >= keys.size || u <= keys[i]) return keys[i + 1]
        val k = (u - keys[i]) / (keys[i + 2] - keys[i])
        return keys[i + 1] + (keys[i + 3] - keys[i + 1]) * (.5f - .5f * cos(k * PI.toFloat()))
    }
}

class Score(val ms: Int, val loop: Boolean, val tracks: List<Track>) {
    fun over(t: Long) = !loop && t >= ms
    /** Lays the score over [pose]: positions add up, sizes and lids multiply. */
    fun play(pose: FloatArray, t: Long) {
        val u = if (loop) (t % ms) / ms.toFloat() else (t / ms.toFloat()).coerceIn(0f, 1f)
        for (track in tracks) {
            val i = track.part.ordinal
            if (track.part.rest == 1f) pose[i] *= track.at(u) else pose[i] += track.at(u)
        }
    }
    /** The part the pages play. */
    fun json(): String? = tracks.filter { it.part.head }.takeIf { it.isNotEmpty() }?.joinToString(",", "{\"ms\":$ms,\"loop\":$loop,\"tracks\":{", "}}") {
        "\"${it.part.name}\":${it.keys.joinToString(",", "[", "]")}"
    }
}
private fun loop(ms: Int, vararg tracks: Track) = Score(ms, true, tracks.toList())
private fun once(ms: Int, vararg tracks: Track) = Score(ms, false, tracks.toList())

/** What goes around the mascot, drawn in Props.kt. */
enum class Fx { DOTS, NOTES, HOURGLASS, STOPWATCH, BELL, NOTE, RINGING, CHECKS, PAPER, BALL, SPEAKER, UMBRELLA,
    SPARKLES, HEARTS, TEARS, SWEAT, BANG, QUESTION, GLINT, STEAM, CONFETTI;
    /** It stands at one side of the mascot, instead of all around it. */
    val beside get() = this !in setOf(NOTES, HEARTS, TEARS, SWEAT, SPARKLES, STEAM, CONFETTI, RINGING)
    /** Part of it falls outside the mascot's space. The eyes are wide and leave less room at their side. */
    fun spills(bot: Boolean) = this == CONFETTI || !bot && this in setOf(HOURGLASS, STOPWATCH, BELL, NOTE, RINGING, CHECKS, PAPER, BALL, SPEAKER, UMBRELLA, TEARS)
}

/** How one eye is drawn. */
enum class Eye { OPEN, HAPPY, HEART, STAR, SAD, ANGRY, SHUT, WIDE, SQUINT }

/** A way of being: what moves, how the eyes look and what goes around. [alive] lets it look around by itself. */
class Scene(val scores: List<Score>, val left: Eye = Eye.OPEN, val right: Eye = left, val fx: Fx? = null, val alive: Boolean = false) {
    /** The shortest time a part takes from one key to the next: how often the scene has to be drawn. */
    val quick = scores.minOf { score -> score.ms * score.tracks.minOf { track ->
        (2 until track.keys.size step 2).minOfOrNull { track.keys[it] - track.keys[it - 2] } ?: 1f } }
    /** What the pages of the web mascots play. */
    fun json(id: String) = scores.mapNotNull { it.json() }.joinToString(",",
        "{\"id\":\"$id\",\"left\":\"$left\",\"right\":\"$right\",\"alive\":$alive,\"scores\":[", "]}")
}
private fun scene(vararg scores: Score, eyes: Eye = Eye.OPEN, right: Eye = eyes, fx: Fx? = null, alive: Boolean = false) =
    Scene(scores.toList(), eyes, right, fx, alive)

private val breath = loop(3400, Part.Y(0 to 0, .5 to -1.2, 1 to 0), Part.SX(0 to 1, .5 to .992, 1 to 1), Part.SY(0 to 1, .5 to 1.014, 1 to 1))
private val tremble = loop(110, Part.X(0 to -.7, .5 to .7, 1 to -.7))

/** What the mascot is doing. */
enum class Act(val scene: Scene) {
    REST(scene(breath, loop(11800, Part.ROLL(0 to 0, .3 to 1.3, .7 to -1.4, 1 to 0), Part.YAW(0 to 0, .28 to .16, .6 to -.18, .82 to .05, 1 to 0),
        Part.PITCH(0 to 0, .4 to .08, .75 to -.08, 1 to 0)), alive = true)),
    SLEEP(scene(loop(5200, Part.Y(0 to 2.2, .5 to 4, 1 to 2.2), Part.SX(0 to 1, .5 to 1.024, 1 to 1), Part.SY(0 to .985, .5 to .95, 1 to .985)),
        loop(10400, Part.ROLL(0 to -3, .5 to 3, 1 to -3), Part.PITCH(.4), Part.YAW(0 to -.1, .5 to .1, 1 to -.1)), eyes = Eye.SHUT)),
    LISTEN(scene(loop(2600, Part.Y(0 to -1.6, .5 to -2.6, 1 to -1.6), Part.ROLL(0 to -5, .5 to -6.4, 1 to -5), Part.SX(1.015), Part.SY(1.025),
        Part.YAW(0 to .06, .5 to .14, 1 to .06), Part.PITCH(-.16), Part.LIDS(1.1)))),
    THINK(scene(breath, loop(5200, Part.ROLL(0 to -5, .4 to -6, .52 to 5, .92 to 6, 1 to -5), Part.YAW(0 to .5, .4 to .6, .52 to -.5, .92 to -.6, 1 to .5),
        Part.PITCH(-.42), Part.GX(0 to .5, .4 to .7, .52 to -.5, .92 to -.7, 1 to .5), Part.GY(-.8)), right = Eye.SQUINT, fx = Fx.DOTS)),
    SPEAK(scene(breath, loop(4300, Part.ROLL(0 to -1.8, .5 to 1.8, 1 to -1.8), Part.YAW(0 to -.14, .3 to .1, .62 to -.05, .8 to .15, 1 to -.14), Part.PITCH(-.05)))),
    MUSIC(scene(loop(2600, Part.X(0 to 0, .25 to 4.6, .5 to 0, .75 to -4.6, 1 to 0), Part.Y(0 to 0, .25 to -3.2, .5 to 0, .75 to -3.2, 1 to 0),
        Part.ROLL(0 to 0, .25 to 7, .5 to 0, .75 to -7, 1 to 0), Part.YAW(0 to 0, .25 to .3, .5 to 0, .75 to -.3, 1 to 0)),
        loop(650, Part.SX(0 to 1, .22 to 1.018, 1 to 1), Part.SY(0 to 1, .22 to .97, 1 to 1)), eyes = Eye.HAPPY, fx = Fx.NOTES)),
    TIMER(scene(breath, loop(6600, Part.ROLL(0 to 5, .5 to 6.6, 1 to 5), Part.YAW(0 to .5, .7 to .55, .8 to .05, .92 to .05, 1 to .5),
        Part.GX(0 to .7, .7 to .7, .8 to 0, .92 to 0, 1 to .7), Part.PITCH(.08), Part.LIDS(.9)), fx = Fx.HOURGLASS)),
    WATCH(scene(loop(1000, Part.Y(0 to -2.4, .3 to 0, .9 to 0, 1 to -2.4), Part.SX(0 to 1, .16 to 1.02, .4 to 1, 1 to 1), Part.SY(0 to 1.01, .16 to .97, .4 to 1, 1 to 1.01),
        Part.YAW(.36), Part.GX(.5)), fx = Fx.STOPWATCH)),
    ALARM(scene(breath, loop(5200, Part.YAW(0 to .5, .3 to .5, .5 to 0, .9 to 0, 1 to .5), Part.GX(0 to .7, .3 to .7, .5 to 0, .9 to 0, 1 to .7),
        Part.ROLL(0 to 0, .04 to 3, .08 to -3, .12 to 3, .16 to -2, .2 to 1, .25 to 0, 1 to 0)), fx = Fx.BELL)),
    REMINDER(scene(breath, loop(6000, Part.YAW(0 to .55, .36 to .55, .5 to 0, .92 to 0, 1 to .55), Part.X(0 to 0, .12 to 3, .3 to 3, .45 to 0, 1 to 0),
        Part.GX(0 to .7, .36 to .7, .5 to 0, .92 to 0, 1 to .7)), fx = Fx.NOTE)),
    /** Something rings within seconds. */
    SOON(scene(tremble, loop(900, Part.Y(0 to 0, .5 to -2.2, 1 to 0), Part.YAW(.3)), eyes = Eye.WIDE, fx = Fx.BELL)),
    /** It is ringing now. */
    RING(scene(loop(620, Part.Y(0 to 0, .4 to -8, .8 to 0, 1 to 0), Part.SX(0 to 1.06, .16 to .97, .4 to 1, .8 to 1, 1 to 1.06), Part.SY(0 to .92, .16 to 1.05, .4 to 1.02, .8 to 1, 1 to .92)),
        loop(1240, Part.ROLL(0 to -5, .5 to 5, 1 to -5), Part.YAW(0 to -.25, .5 to .25, 1 to -.25)), eyes = Eye.WIDE, fx = Fx.RINGING)),
    LIST(scene(breath, loop(3000, Part.YAW(.5), Part.GX(.6), Part.PITCH(0 to .1, .12 to .4, .24 to .1, .42 to .4, .54 to .1, .72 to .4, .84 to .1, 1 to .1)), fx = Fx.CHECKS)),
    NEWS(scene(breath, loop(3200, Part.YAW(0 to .34, .42 to .6, .5 to .34, .92 to .6, 1 to .34), Part.PITCH(.24),
        Part.GX(0 to 0, .42 to .9, .5 to 0, .92 to .9, 1 to 0), Part.GY(0 to .1, .42 to .1, .5 to .6, .92 to .6, 1 to .1)), fx = Fx.PAPER)),
    SPORT(scene(loop(1100, Part.Y(0 to -2.4, .5 to 1, 1 to -2.4), Part.YAW(.5), Part.GX(.6), Part.PITCH(0 to -.4, .5 to .3, 1 to -.4), Part.GY(0 to -.7, .5 to .7, 1 to -.7)), fx = Fx.BALL)),
    VOLUME(scene(loop(760, Part.SX(0 to 1, .3 to 1.03, 1 to 1), Part.SY(0 to 1, .3 to .97, 1 to 1), Part.YAW(.4), Part.GX(.5)), fx = Fx.SPEAKER)),
    SUN(scene(loop(1900, Part.Y(0 to 0, .5 to -3.4, 1 to 0), Part.SY(0 to .985, .5 to 1.015, 1 to .985)),
        loop(3800, Part.ROLL(0 to -3, .5 to 4, 1 to -3), Part.YAW(.36), Part.PITCH(-.3)), eyes = Eye.HAPPY)),
    HEAT(scene(loop(2800, Part.Y(0 to 1, .5 to 2.4, 1 to 1), Part.SX(0 to 1.02, .5 to 1.05, 1 to 1.02), Part.SY(0 to .96, .5 to .915, 1 to .96), Part.PITCH(0 to .2, .5 to .4, 1 to .2)),
        loop(5600, Part.ROLL(0 to -3, .5 to 3, 1 to -3), Part.YAW(0 to -.2, .5 to .2, 1 to -.2)), eyes = Eye.SQUINT, fx = Fx.SWEAT)),
    CLOUD(scene(breath, loop(7600, Part.YAW(0 to -.55, .5 to .6, 1 to -.55), Part.GX(0 to -.5, .5 to .5, 1 to -.5), Part.PITCH(-.34), Part.GY(-.6), Part.ROLL(0 to -2, .5 to 2, 1 to -2)))),
    RAIN(scene(breath, loop(5400, Part.PITCH(0 to -.4, .3 to -.4, .5 to .3, .85 to .3, 1 to -.4), Part.GY(0 to -.7, .3 to -.7, .5 to .3, .85 to .3, 1 to -.7),
        Part.YAW(0 to .25, .5 to -.1, 1 to .25), Part.SY(.985)), eyes = Eye.SAD, fx = Fx.UMBRELLA)),
    STORM(scene(tremble, loop(3400, Part.Y(0 to 0, .04 to -7, .13 to 1, .2 to 0, 1 to 0), Part.SX(0 to 1, .04 to .95, .13 to 1.05, .22 to 1, 1 to 1),
        Part.SY(0 to 1, .04 to 1.08, .13 to .93, .22 to 1, .6 to .97, 1 to 1), Part.YAW(0 to .3, .5 to -.3, 1 to .3), Part.PITCH(-.2)), eyes = Eye.WIDE, fx = Fx.UMBRELLA)),
    SNOW(scene(tremble, loop(3200, Part.SX(0 to .985, .5 to .97, 1 to .985), Part.SY(0 to .98, .5 to .955, 1 to .98), Part.PITCH(.14), Part.YAW(0 to -.2, .5 to .2, 1 to -.2)), eyes = Eye.SQUINT)),
    WIND(scene(loop(1500, Part.ROLL(0 to 7, .4 to 11, 1 to 7), Part.X(0 to 4, .4 to 7, 1 to 4), Part.YAW(-.55), Part.PITCH(.05)), eyes = Eye.SQUINT)),
    MIST(scene(breath, loop(6400, Part.YAW(0 to -.65, .4 to -.5, .55 to .6, .9 to .5, 1 to -.65), Part.GX(0 to -.6, .4 to -.6, .55 to .6, .9 to .6, 1 to -.6), Part.SX(1.02), Part.SY(1.02)), eyes = Eye.SQUINT)),
    MOON(scene(loop(5200, Part.Y(0 to 0, .5 to -2, 1 to 0), Part.ROLL(0 to -3.4, .5 to 3.4, 1 to -3.4), Part.YAW(.34), Part.PITCH(-.36), Part.LIDS(.62))));

    /** Nothing interrupts these. */
    val urgent get() = this == RING || this == SOON || this == SLEEP
    val sky get() = this >= SUN
}

enum class Mood(val title: String, val scene: Scene?, val enter: Gesture? = null) {
    CALM("Calmo", null),
    HAPPY("Feliz", scene(loop(900, Part.Y(0 to 0, .45 to -4.8, .9 to 0, 1 to 0), Part.SX(0 to 1.04, .2 to .985, .9 to 1, 1 to 1.04), Part.SY(0 to .94, .2 to 1.03, .9 to 1, 1 to .94)),
        loop(1800, Part.ROLL(0 to -3.5, .5 to 3.5, 1 to -3.5), Part.YAW(0 to -.16, .5 to .16, 1 to -.16)), eyes = Eye.HAPPY, fx = Fx.SPARKLES)),
    LOVE("Apaixonado", scene(loop(1150, Part.SX(0 to 1, .16 to 1.05, .32 to 1.005, .46 to 1.035, .8 to 1, 1 to 1), Part.SY(0 to 1, .16 to 1.05, .32 to 1.005, .46 to 1.035, .8 to 1, 1 to 1)),
        loop(3400, Part.ROLL(0 to -4, .5 to 4, 1 to -4), Part.X(0 to -2, .5 to 2, 1 to -2), Part.PITCH(-.12)), eyes = Eye.HEART, fx = Fx.HEARTS)),
    SAD("Triste", scene(loop(4200, Part.Y(0 to 3, .5 to 4.6, 1 to 3), Part.SX(0 to 1.02, .5 to 1.03, 1 to 1.02), Part.SY(0 to .955, .5 to .935, 1 to .955)),
        loop(8400, Part.PITCH(.5), Part.GY(.6), Part.ROLL(0 to -2.4, .5 to 2.4, 1 to -2.4), Part.YAW(0 to -.2, .5 to .2, 1 to -.2)), eyes = Eye.SAD, fx = Fx.TEARS)),
    SLEEP("Sonolento", scene(loop(4200, Part.PITCH(0 to 0, .58 to .65, .66 to -.05, 1 to 0), Part.Y(0 to 1, .58 to 4.4, .66 to 0, 1 to 1), Part.LIDS(0 to .66, .5 to .1, .6 to .1, .68 to 1, 1 to .66),
        Part.ROLL(0 to 0, .58 to 5, .66 to 0, 1 to 0))), Gesture.YAWN),
    WOW("Surpreso", scene(loop(1700, Part.Y(0 to -1.4, .5 to -2.4, 1 to -1.4), Part.SX(.985), Part.SY(1.035), Part.PITCH(-.1)), eyes = Eye.WIDE, fx = Fx.BANG), Gesture.STARTLE),
    WINK("Piscando", scene(loop(2600, Part.ROLL(0 to 6, .5 to 7.4, 1 to 6), Part.YAW(.2), Part.Y(0 to 0, .5 to -1.4, 1 to 0)), right = Eye.HAPPY, fx = Fx.GLINT), Gesture.PERK),
    CURIOUS("Curioso", scene(breath, loop(3800, Part.ROLL(0 to 7, .5 to 9, 1 to 7), Part.YAW(0 to .34, .45 to .4, .6 to -.12, .9 to -.08, 1 to .34), Part.PITCH(-.12), Part.SX(1.012), Part.SY(1.018)),
        eyes = Eye.WIDE, right = Eye.OPEN, fx = Fx.QUESTION)),
    LAUGH("Rindo", scene(loop(250, Part.Y(0 to 0, .5 to -2.6, 1 to 0), Part.SY(0 to .97, .5 to 1.02, 1 to .97)),
        loop(2400, Part.ROLL(0 to -6, .5 to 6, 1 to -6), Part.PITCH(0 to -.4, .5 to -.2, 1 to -.4), Part.YAW(0 to -.2, .5 to .2, 1 to -.2)), eyes = Eye.HAPPY, fx = Fx.SPARKLES)),
    PROUD("Orgulhoso", scene(loop(3200, Part.Y(0 to -1.6, .5 to -2.6, 1 to -1.6), Part.SX(1.01), Part.SY(0 to 1.045, .5 to 1.06, 1 to 1.045), Part.PITCH(-.42), Part.ROLL(0 to -2, .5 to 2, 1 to -2)),
        eyes = Eye.HAPPY, fx = Fx.GLINT), Gesture.PERK),
    SHY("Envergonhado", scene(loop(3600, Part.ROLL(0 to 5, .5 to 7, 1 to 5), Part.YAW(0 to -.5, .6 to -.6, .75 to .1, .88 to .1, 1 to -.5), Part.PITCH(.34), Part.GY(.4), Part.SX(.965), Part.SY(.96), Part.Y(1.6)),
        right = Eye.SQUINT)),
    CONFUSED("Confuso", scene(breath, loop(3000, Part.ROLL(0 to -8, .4 to -8, .55 to 8, .9 to 8, 1 to -8), Part.YAW(0 to -.2, .5 to .2, 1 to -.2)), eyes = Eye.WIDE, right = Eye.SQUINT, fx = Fx.QUESTION), Gesture.SHAKE),
    ANGRY("Bravo", scene(tremble, loop(1800, Part.SX(0 to 1.02, .5 to 1.045, 1 to 1.02), Part.SY(0 to .97, .5 to .945, 1 to .97), Part.PITCH(.16)), eyes = Eye.ANGRY, fx = Fx.STEAM)),
    CHEER("Comemorando", scene(loop(820, Part.Y(0 to 0, .45 to -11, .9 to 0, 1 to 0), Part.SX(0 to 1.07, .16 to .95, .5 to .985, .88 to 1, 1 to 1.07), Part.SY(0 to .89, .16 to 1.07, .5 to 1.03, .88 to 1, 1 to .89)),
        loop(1640, Part.ROLL(0 to -7, .5 to 7, 1 to -7), Part.YAW(0 to -.4, .5 to .4, 1 to -.4), Part.PITCH(-.16)), eyes = Eye.STAR, fx = Fx.CONFETTI));
    companion object {
        fun fromWord(value: String) = when (value) {
            "feliz","alegre","sorria","sorri" -> HAPPY
            "apaixonado","apaixonada","te amo","eu te amo" -> LOVE
            "triste" -> SAD
            "sonolento","com sono" -> SLEEP
            "surpreso","surpresa" -> WOW
            "pisque","pisca","piscadinha" -> WINK
            "curioso","curiosa" -> CURIOUS
            "valeu" -> WINK
            "ria","rir","gargalhe","de risada" -> LAUGH
            "orgulhosa" -> PROUD
            "timido","timida","com vergonha","envergonhada" -> SHY
            "confusa" -> CONFUSED
            "brava","zangado","zangada","com raiva","nervoso","nervosa" -> ANGRY
            "comemore","comemora","festeje","animado","animada" -> CHEER
            else -> entries.firstOrNull { it != CALM && it.title.simple() == value } ?: expression(value)
        }
    }
}

/** A short move over whatever is going on. */
enum class Gesture(val score: Score) {
    NOD(once(640, Part.PITCH(0 to 0, .25 to .7, .5 to -.1, .72 to .5, 1 to 0), Part.Y(0 to 0, .25 to 2.2, .5 to -.8, .72 to 1.5, 1 to 0), Part.SY(0 to 1, .25 to .97, .5 to 1.01, .72 to .98, 1 to 1))),
    SHAKE(once(720, Part.YAW(0 to 0, .15 to -.7, .4 to .7, .62 to -.5, .82 to .3, 1 to 0), Part.X(0 to 0, .15 to -3.2, .4 to 3.2, .62 to -2.2, .82 to 1.2, 1 to 0), Part.ROLL(0 to 0, .15 to -2, .4 to 2, .62 to -1.4, .82 to .8, 1 to 0))),
    HOP(once(640, Part.Y(0 to 0, .14 to 1, .45 to -9, .78 to 0, .88 to .8, 1 to 0), Part.SX(0 to 1, .14 to 1.08, .32 to .96, .74 to .99, .86 to 1.07, 1 to 1), Part.SY(0 to 1, .14 to .88, .32 to 1.07, .74 to 1.02, .86 to .91, 1 to 1))),
    STARTLE(once(660, Part.Y(0 to 0, .16 to -9, .42 to 0, .52 to .6, 1 to 0), Part.SX(0 to 1, .16 to .93, .44 to 1.06, .7 to .99, 1 to 1), Part.SY(0 to 1, .16 to 1.12, .44 to .93, .7 to 1.02, 1 to 1), Part.PITCH(0 to 0, .16 to -.3, 1 to 0))),
    PERK(once(480, Part.Y(0 to 0, .32 to -4.4, .7 to .3, 1 to 0), Part.SX(0 to 1, .32 to .97, .66 to 1.02, 1 to 1), Part.SY(0 to 1, .32 to 1.07, .66 to .975, 1 to 1), Part.LIDS(0 to 1, .2 to 1.15, 1 to 1))),
    POKE(once(460, Part.SX(0 to 1, .24 to 1.11, .55 to .965, .8 to 1.012, 1 to 1), Part.SY(0 to 1, .24 to .85, .55 to 1.06, .8 to .985, 1 to 1), Part.LIDS(0 to 1, .2 to .3, .5 to 1, 1 to 1))),
    STRETCH(once(2000, Part.SX(0 to 1, .35 to .95, .6 to .95, .8 to 1.03, 1 to 1), Part.SY(0 to 1, .35 to 1.11, .6 to 1.11, .8 to .96, 1 to 1), Part.PITCH(0 to 0, .35 to -.5, .6 to -.5, .85 to .1, 1 to 0), Part.LIDS(0 to 1, .25 to .08, .62 to .08, .78 to 1, 1 to 1), Part.ROLL(0 to 0, .35 to 4, .6 to -3, .85 to 0, 1 to 0))),
    YAWN(once(2300, Part.PITCH(0 to 0, .35 to -.4, .65 to -.4, .9 to .2, 1 to 0), Part.SY(0 to 1, .4 to 1.06, .65 to 1.06, .85 to .97, 1 to 1), Part.LIDS(0 to 1, .3 to .1, .72 to .06, .9 to .9, 1 to 1))),
    LOOK(once(2200, Part.YAW(0 to 0, .16 to .7, .42 to .7, .58 to -.7, .84 to -.7, 1 to 0), Part.GX(0 to 0, .12 to .8, .42 to .8, .54 to -.8, .84 to -.8, 1 to 0), Part.ROLL(0 to 0, .16 to 2.4, .42 to 2.4, .58 to -2.4, .84 to -2.4, 1 to 0))),
    /** To the window that has just opened under it. */
    DOWN(once(1500, Part.PITCH(0 to 0, .2 to .6, .72 to .6, 1 to 0), Part.GY(0 to 0, .14 to .8, .72 to .8, 1 to 0), Part.Y(0 to 0, .2 to 1.2, .72 to 1.2, 1 to 0))),
    TILT(once(1700, Part.ROLL(0 to 0, .22 to 9, .7 to 9, 1 to 0), Part.YAW(0 to 0, .22 to .2, .7 to .2, 1 to 0))),
    DIZZY(once(1900, Part.ROLL(0 to 0, .1 to 10, .28 to -9, .46 to 7, .64 to -5, .82 to 2.4, 1 to 0), Part.YAW(0 to 0, .12 to .5, .3 to -.5, .5 to .4, .7 to -.3, 1 to 0), Part.PITCH(0 to 0, .2 to .4, .4 to -.3, .6 to .3, .8 to -.1, 1 to 0), Part.LIDS(0 to 1, .1 to .55, .8 to .6, 1 to 1)));
    companion object {
        /** What it does by itself now and then. */
        val idle = listOf(LOOK, TILT, LOOK, STRETCH, HOP)
    }
}

/** The weights of every eye shape for the left and the right eye, and the head, at one moment. */
class Acting {
    companion object {
        private val rests = FloatArray(Part.entries.size) { Part.entries[it].rest }
        const val BLEND = 340L
        const val MORPH = 260L
        /** The same noise in acting.js, so both look around and blink alike. */
        fun noise(n: Long): Double { val x = sin(n * 127.1 + 311.7) * 43758.5453; return x - floor(x) }
        fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    }
    val pose = FloatArray(Part.entries.size)
    val looks = Array(2) { FloatArray(Eye.entries.size) }
    var scene: Scene = Act.REST.scene
        private set
    private var since = 0L
    private val from = FloatArray(pose.size) { Part.entries[it].rest }
    private val fromLooks = Array(2) { FloatArray(Eye.entries.size).also { it[0] = 1f } }
    private var born = 0L
    private val gestures = ArrayDeque<Pair<Score, Long>>()
    private val pull = FloatArray(2)
    private var pulled = 0L
    private var held = false
    var voice = 0f
    private var level = 0f
    private var sampled = 0L

    fun start(now: Long, first: Scene) {
        scene = first; since = now; born = now - BLEND
        aim(fromLooks)
        aim(looks)
        gestures.clear()
    }
    /** For reduced motion: the eyes of the scene, and nothing moves. */
    fun still(): FloatArray {
        rests.copyInto(pose)
        aim(looks)
        return pose
    }
    private fun aim(into: Array<FloatArray>) = into.forEachIndexed { side, w -> w.fill(0f); w[(if (side == 0) scene.left else scene.right).ordinal] = 1f }
    fun play(next: Scene, now: Long) {
        if (next === scene) return
        sample(now)
        // A gesture under way goes on over the new scene, so it does not count as where the change starts.
        base(from, now)
        glance(from, now)
        for (side in 0..1) looks[side].copyInto(fromLooks[side])
        scene = next
        since = now
        born = now
    }
    fun gesture(value: Gesture, now: Long) {
        while (gestures.size > 1) gestures.removeFirst()
        gestures.addLast(value.score to now)
    }
    /** Turned by a finger, and back when it lets go. */
    fun turn(x: Float, y: Float, release: Boolean, now: Long) {
        if (!release) { pull[0] = x.coerceIn(-1f, 1f); pull[1] = y.coerceIn(-1f, 1f) }
        held = !release
        pulled = now
    }
    /** Milliseconds until the next frame is worth drawing. */
    fun pace(now: Long): Long = when {
        held || gestures.isNotEmpty() || now - born < BLEND || now - pulled < 420 -> 16
        level > .02f || scene.quick < 90 -> 25
        scene.quick < 420 -> 33
        else -> 66
    }
    /** The eyes are about to blink or to look elsewhere, which takes more frames than resting. */
    fun glancing(now: Long): Boolean {
        if (scene.alive && now % 1900 < 190) return true
        return blink(now) < 1f || blink(now + 70) < 1f
    }

    private val goal = FloatArray(pose.size)
    private fun base(into: FloatArray, now: Long) {
        val k = ease((now - born) / BLEND.toFloat())
        for (i in goal.indices) goal[i] = rests[i]
        for (score in scene.scores) score.play(goal, now - since)
        for (i in into.indices) into[i] = from[i] + (goal[i] - from[i]) * k
    }
    private fun blink(now: Long): Float {
        val slot = now / 4200
        for (s in slot - 1..slot) {
            val start = s * 4200 + 500 + (noise(s * 2) * 2900).toLong()
            val second = if (noise(s * 2 + 1) > .8) start + 340 else -1L
            for (at in longArrayOf(start, second)) if (at >= 0 && now - at in 1..189) return 1f - sin(PI * (now - at) / 190).toFloat()
        }
        return 1f
    }
    private fun wander(k: Long, axis: Int): Float =
        if (noise(1000 + k * 3) < .45) 0f else ((noise(1001 + k * 3 + axis) * 2 - 1) * if (axis == 0) .7 else .4).toFloat()

    /** Looking around by itself. */
    private fun glance(head: FloatArray, now: Long) {
        if (!scene.alive) return
        val k = ease((now - born) / BLEND.toFloat())
        val slot = now / 1900
        val e = ease((now - slot * 1900) / 170f)
        for (axis in 0..1) head[Part.GX.ordinal + axis] += (wander(slot - 1, axis) + (wander(slot, axis) - wander(slot - 1, axis)) * e) * k
    }

    fun sample(now: Long): FloatArray {
        val head = pose
        base(head, now)
        gestures.removeAll { it.first.over(now - it.second) }
        for ((score, at) in gestures) score.play(head, now - at)
        glance(head, now)
        head[Part.LIDS.ordinal] *= blink(now)
        val hold = if (held) 1f else (1f - (now - pulled) / 420f).coerceIn(0f, 1f).pow(3)
        head[Part.YAW.ordinal] += pull[0] * hold
        head[Part.PITCH.ordinal] += pull[1] * hold
        // The voice, the user's or its own, lifts the body on every word.
        val dt = (now - sampled).coerceIn(0, 100)
        sampled = now
        level += (voice - level) * (1 - exp(-dt / if (voice > level) 35f else 120f))
        head[Part.Y.ordinal] -= 2.8f * level
        head[Part.SX.ordinal] *= 1 - .02f * level
        head[Part.SY.ordinal] *= 1 + .05f * level
        val m = ease((now - born) / MORPH.toFloat())
        for (side in 0..1) {
            val aim = (if (side == 0) scene.left else scene.right).ordinal
            for (i in looks[side].indices) looks[side][i] = fromLooks[side][i] + ((if (i == aim) 1f else 0f) - fromLooks[side][i]) * m
        }
        return head
    }
}
