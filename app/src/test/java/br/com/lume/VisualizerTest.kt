package br.com.lume

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class VisualizerTest {
    /** A song at 120 beats per minute: a drum that rings for a moment, a voice and light cymbals between the beats. */
    private fun song(bars: FloatArray, t: Float, loud: Float) {
        val beat = exp(-(t % .5f) / .09f)
        for (i in bars.indices) bars[i] = loud * when {
            i < 6 -> .08f + .8f * beat
            i < 20 -> .12f + .10f * sin(t * 5 + i).absoluteValue
            else -> .02f + .05f * exp(-((t + .25f) % .5f) / .05f)
        }
    }
    private fun play(meter: SoundMeter, seconds: Float, loud: Float, each: (Float) -> Unit = {}): Int {
        val bars = FloatArray(SoundMeter.BARS)
        var beats = 0
        for (n in 0 until (seconds * 30).toInt()) {
            song(bars, n / 30f, loud)
            if (meter.hear(bars, bars.size, 1 / 30f) > 0) beats++
            each(n / 30f)
        }
        return beats
    }
    @Test fun everyBeatIsNoticedOnce() {
        val meter = SoundMeter()
        play(meter, 2f, 1f)
        assertEquals(20, play(meter, 10f, 1f))
    }
    @Test fun aQuietSongMovesAsMuchAsALoudOne() {
        fun swing(loud: Float): Float {
            val meter = SoundMeter()
            play(meter, 4f, loud)
            var least = 1f; var most = 0f
            play(meter, 4f, loud) { least = min(least, meter.bass); most = max(most, meter.bass) }
            assertTrue("$loud: $least a $most", most - least > .3f && most <= 1f)
            return most - least
        }
        assertEquals(swing(1f), swing(.3f), .05f)
    }
    @Test fun silenceRests() {
        val meter = SoundMeter()
        play(meter, 4f, 1f)
        // Hiss is not a song.
        val hiss = FloatArray(SoundMeter.BARS) { .001f }
        repeat(90) { assertEquals(0f, meter.hear(hiss, 0, 1 / 30f), 0f) }
        assertTrue(meter.bass < .01f && meter.mid < .01f && meter.high < .01f && meter.beat < .01f)
        repeat(1800) { meter.hear(hiss, hiss.size, 1 / 30f) }
        assertTrue("${meter.bass} ${meter.high}", meter.bass < .05f && meter.high < .1f)
    }
    @Test fun drawsLessWhenLateAndRecovers() {
        val pace = Pace(40)
        repeat(100) { pace.drawn(8) }
        assertEquals(40, pace.gap)
        repeat(100) { pace.drawn(60) }
        assertEquals(120, pace.gap)
        repeat(200) { pace.drawn(8) }
        assertEquals(40, pace.gap)
    }

    private fun hues(vararg parts: Pair<Int, Int>) = coverTones(parts.flatMap { (color, n) -> List(n) { color } }.toIntArray()).map { hueAndVivid(it).first }
    private fun apart(a: Float, b: Float) = abs(a - b).let { min(it, 360 - it) }
    @Test fun aCoverGivesItsOwnColours() {
        // Mostly black, with orange, purple and a little teal.
        val found = hues(0xff101010.toInt() to 400, 0xffff7a45.toInt() to 90, 0xff7b1fa2.toInt() to 60, 0xff159a9c.toInt() to 26)
        assertTrue("$found", found.any { apart(it, 17f) < 12 } && found.any { apart(it, 282f) < 12 } && found.any { apart(it, 181f) < 12 })
        // One colour gives its neighbours, never the same three times.
        val one = hues(0xffd01020.toInt() to 576)
        assertTrue("$one", apart(one[0], 355f) < 10 && apart(one[0], one[1]) in 20f..45f && apart(one[0], one[2]) in 20f..45f)
        // Without colour it is silver, and still three tones that glow.
        val gray = coverTones(IntArray(576) { val v = it % 256; (255 shl 24) or (v shl 16) or (v shl 8) or v })
        assertEquals(3, gray.toSet().size)
        gray.forEach { assertTrue(hueAndVivid(it).second < .3f && luminance(it) > .35) }
        assertEquals(3, coverTones(IntArray(576) { 0xff000000.toInt() }).size)
    }
}
