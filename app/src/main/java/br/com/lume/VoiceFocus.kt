package br.com.lume

import kotlin.math.*

// 16 kHz mono. One transform every 10 ms, 20 ms sine window, 50% overlap.
// Analysis and synthesis windows multiply to a constant on overlap. All buffers
// belong to one capture session; nothing is allocated by the per-frame DSP.
class VoiceFocus(mode: Int) {
    private companion object {
        const val HOP = 160
        const val N = 512
        const val HALF = N / 2
        val window = DoubleArray(HOP*2) { sin(PI*(it+.5)/(2*HOP)) }
        val cosine = DoubleArray(HALF) { cos(2*PI*it/N) }
        val sine = DoubleArray(HALF) { sin(2*PI*it/N) }
        val reversed = IntArray(N) { Integer.reverse(it) ushr 23 }
    }

    private val strong = mode == 2
    private val floor = if (strong) .025 else .06
    private val previous = DoubleArray(HOP)
    private val tail = DoubleArray(HOP)
    private val re = DoubleArray(N)
    private val im = DoubleArray(N)
    private val power = DoubleArray(HALF+1)
    private val smooth = DoubleArray(HALF+1)
    private val prior = DoubleArray(HALF+1)
    private val noise = DoubleArray(HALF+1)
    private val gain = DoubleArray(HALF+1) { 1.0 }
    private val minimum = DoubleArray(HALF+1) { Double.MAX_VALUE }
    private val history = Array(8) { DoubleArray(HALF+1) { Double.MAX_VALUE } }
    private var slot = 0
    private var steps = 0
    private var silent = false

    fun process(frame: ByteArray) {
        require(frame.size == FRAME)
        // Capture gaps are not a measurement of the room. Drain the previous hop once.
        val gap = Acoustic.silent(frame)
        if (gap && silent) return
        if (gap) {
            for (i in 0 until HOP) write(frame,2*i,previous[i]*window[i]*window[i]+tail[i])
            previous.fill(0.0)
            tail.fill(0.0)
            silent = true
            return
        }
        // A stream starting with exact silence may jump straight to speech.
        if (silent && steps == 0) {
            history[0].fill(0.0)
            slot = 1
            steps = 15
        }
        silent = false
        hop(frame,0)
        hop(frame,2*HOP)
    }

    private fun write(frame: ByteArray, i: Int, value: Double) {
        val sample = value.roundToInt().coerceIn(-32768,32767)
        frame[i] = sample.toByte()
        frame[i+1] = (sample shr 8).toByte()
    }

    private fun hop(frame: ByteArray, offset: Int) {
        for (i in 0 until HOP) {
            val j = offset + i*2
            val sample = ((frame[j+1].toInt() shl 8) or (frame[j].toInt() and 255)).toDouble()
            re[i] = previous[i] * window[i]
            re[HOP+i] = sample * window[HOP+i]
            previous[i] = sample
        }
        re.fill(0.0,HOP*2,N)
        im.fill(0.0)
        fft(false)
        for (k in 0..HALF) power[k] = re[k]*re[k] + im[k]*im[k]
        // Minima of smoothed band power over the last ~1.6 s. A passing syllable
        // cannot immediately become part of the noise estimate.
        val roll = ++steps % 20 == 0
        for (k in 0..HALF) {
            val p = (power[maxOf(k-1,0)] + 2*power[k] + power[minOf(k+1,HALF)]) * .25
            val s = if (steps <= 2) p else smooth[k] + .21*(p-smooth[k])
            smooth[k] = s
            if (steps >= 2) minimum[k] = minOf(minimum[k],s)
            if (roll) {
                history[slot][k] = minimum[k]
                minimum[k] = Double.MAX_VALUE
                var base = history[0][k]
                for (i in 1 until history.size) base = minOf(base,history[i][k])
                val target = base * 1.65
                noise[k] += (target-noise[k]) * if (target < noise[k] || steps == 20) .85 else .4
            } else if (steps in 2..10) {
                noise[k] += (p-noise[k])/(steps-1)
            }
            // Leave weak consonants intact in a quiet room. Rise much faster than
            // release so a new voice immediately opens the affected frequency bands.
            val bed = noise[k]
            val ratio = p / (bed+1.0)
            val excess = maxOf(0.0,ratio - (if (strong) 1.65 else 1.4))
            val estimate = .9*prior[k] + .1*excess
            val clean = estimate / (estimate + (if (strong) .88 else .75))
            prior[k] = minOf(500.0, ratio * clean * clean)
            // At the low levels delivered by a distant mic, the old
            // regularizer left most of the hiss for the decoder to boost.
            val target = 1 - (1-floor)*(1-clean)*bed/(bed+8.0)
            gain[k] += (target-gain[k]) * if (target > gain[k]) .94 else .65
        }
        if (roll) slot = (slot+1)%history.size
        for (k in 0..HALF) {
            val g = .25*(gain[maxOf(0,k-1)] + 2*gain[k] + gain[minOf(HALF,k+1)])
            re[k] *= g
            im[k] *= g
            if (k in 1 until HALF) {
                re[N-k] = re[k]
                im[N-k] = -im[k]
            }
        }
        fft(true)
        for (i in 0 until HOP) {
            write(frame,offset+2*i,tail[i]+re[i]*window[i]/N)
            tail[i] = re[HOP+i]*window[HOP+i]/N
        }
    }

    private fun fft(inverse: Boolean) {
        for (i in 0 until N) {
            val j = reversed[i]
            if (j <= i) continue
            val a = re[i]; re[i] = re[j]; re[j] = a
            val b = im[i]; im[i] = im[j]; im[j] = b
        }
        var half = 1
        while (half < N) {
            val step = HALF/half
            var start = 0
            while (start < N) {
                for (i in start until start+half) {
                    val j = i+half
                    val k = (i-start)*step
                    val c = cosine[k]
                    val s = if (inverse) sine[k] else -sine[k]
                    val x = re[j]*c - im[j]*s
                    val y = re[j]*s + im[j]*c
                    re[j] = re[i]-x
                    im[j] = im[i]-y
                    re[i] += x
                    im[i] += y
                }
                start += 2*half
            }
            half *= 2
        }
    }
}
