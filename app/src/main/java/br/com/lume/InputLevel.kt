package br.com.lume

// Only the opening threshold varies. Never loosen the word or voice match.
class InputLevel(sensitivity: Int = 1) {
    private val index = sensitivity.coerceIn(0,3)
    private val ratio = doubleArrayOf(3.0,2.12,1.82,1.58)[index]
    private val floor = doubleArrayOf(42.0,14.0,9.0,6.0)[index]
    private val samples = DoubleArray(75)
    private val sorted = DoubleArray(samples.size)
    private var count = 0
    var noise = 24.0
        private set

    fun threshold(): Double = maxOf(floor,noise*ratio,minOf(floor,noise*(ratio+.5)))

    // A voice sustained for 60 ms may be quiet in absolute terms. Keep
    // Low conservative and never open on the estimated room level alone.
    fun sustainedThreshold(): Double {
        if (index == 0 || count < 25) return threshold()
        return minOf(threshold(),maxOf(floor*.37, noise*(ratio*.84)))
    }

    // A low percentile rejects isolated knocks. Freeze the estimate during a word,
    // but keep tracking a persistent change in the room, e.g. a fan switching on.
    fun observe(level: Double, inWord: Boolean) {
        if (level == 0.0) return
        samples[count++ % samples.size] = level
        if (count%5 != 0) return
        val n = minOf(count,samples.size)
        samples.copyInto(sorted, endIndex=n)
        sorted.sort(0,n)
        val base = sorted[n/5].coerceIn(2.0,1800.0)
        if (inWord && (n < 20 || sorted[n*4/5] > base*1.38)) return
        noise += (base-noise) * if (base < noise || count <= 10) .75 else .32
    }
}

// Attenuate DC offsets and low-frequency vibration from the desk before measuring
// noise, training, matching or decoding. Hold the filter state across PCM reads.
class MicFilter {
    private var prev = 0
    private var output = 0.0
    fun process(frame: ByteArray) {
        if (Acoustic.silent(frame)) { prev = 0; output = 0.0; return }
        for (i in frame.indices step 2) {
            val value = (frame[i+1].toInt() shl 8) or (frame[i].toInt() and 255)
            output = .967 * (output + value - prev)
            prev = value
            val sample = output.toInt().coerceIn(-32768,32767)
            frame[i] = sample.toByte()
            frame[i+1] = (sample shr 8).toByte()
        }
    }
}
