package br.com.lume

// PCM mono, 16 kHz, 16 bits. One block is 20 ms.
const val FRAME = 640
fun energy(block: ByteArray, offset: Int = 0, length: Int = block.size): Double {
    var sum = 0.0
    for (i in offset+1 until offset+length step 2) {
        val sample = (block[i].toInt() shl 8) or (block[i - 1].toInt() and 255)
        sum += sample.toDouble() * sample
    }
    return kotlin.math.sqrt(sum / (length / 2))
}

object Acoustic {
    /** A live microphone always carries some noise. All-zero blocks are gaps in the audio path. */
    fun silent(pcm: ByteArray, offset: Int = 0, length: Int = FRAME): Boolean {
        for (i in offset until offset + length) if (pcm[i].toInt() != 0) return false
        return true
    }
    fun withoutGaps(pcm: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(pcm.size)
        for (f in 0 until pcm.size / FRAME) if (!silent(pcm, f * FRAME)) out.write(pcm, f * FRAME, FRAME)
        return out.toByteArray()
    }
    fun peak(pcm: ByteArray) = (0 until pcm.size / FRAME).maxOfOrNull { energy(pcm, it*FRAME, FRAME) } ?: 0.0
}

/** A soft request raised to a normal speaking level (up to 12 times) before it is transcribed. */
fun speechGain(pcm: ByteArray, maxGain: Double = 12.0): Double {
    var top = 1
    for (i in 1 until pcm.size step 2) top = maxOf(top, kotlin.math.abs((pcm[i].toInt() shl 8) or (pcm[i - 1].toInt() and 255)))
    val loudest = (0 until pcm.size / FRAME).maxOfOrNull { energy(pcm, it * FRAME, FRAME) } ?: return 1.0
    return minOf(3000.0 / loudest.coerceAtLeast(1.0), maxGain, 30000.0 / top)
}

fun louder(pcm: ByteArray, maxGain: Double = 12.0): ByteArray {
    val gain = speechGain(pcm,maxGain)
    if (gain <= 1.05) return pcm
    return pcm.copyOf().also { amplify(it, gain) }
}

fun amplify(pcm: ByteArray, gain: Double) {
    for (i in pcm.indices step 2) {
        val x = (pcm[i+1].toInt() shl 8) or (pcm[i].toInt() and 255)
        val value = (x * gain).toInt().coerceIn(-32768,32767)
        pcm[i] = value.toByte()
        pcm[i+1] = (value shr 8).toByte()
    }
}
