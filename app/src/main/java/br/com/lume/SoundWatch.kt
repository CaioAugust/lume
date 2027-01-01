package br.com.lume

import android.media.audiofx.Visualizer as Capture
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow

/** The sound of a song as bars, from the deepest to the highest. It reads what Android sends to the speaker, never the microphone. */
class SoundWatch {
    private var capture: Capture? = null
    private var session = -1
    private var failed = false
    private var data = ByteArray(0)

    /** Writes [bars], 0 to 1, for the audio of [wanted]; 0 is everything that plays. Returns how many it wrote. Away from the main thread. */
    @Synchronized fun levels(bars: FloatArray, wanted: Int): Int {
        if (wanted != session) { close(); session = wanted }
        if (failed) return 0
        val from = capture ?: runCatching {
            Capture(wanted).apply {
                captureSize = Capture.getCaptureSizeRange()[1]
                // Played softly, a song would be lost in the 8 bits of a capture as it is.
                scalingMode = Capture.SCALING_MODE_NORMALIZED
                enabled = true
            }
        }.getOrElse { failed = true; return 0 }.also { capture = it; data = ByteArray(it.captureSize) }
        if (runCatching { from.getFft(data) }.getOrDefault(Capture.ERROR) != Capture.SUCCESS) return 0
        val step = from.samplingRate / 1000f / data.size
        for (i in bars.indices) {
            val low = LOW * (HIGH / LOW).pow(i / bars.size.toFloat())
            val high = LOW * (HIGH / LOW).pow((i + 1) / bars.size.toFloat())
            var most = 0f
            for (bin in (low / step).toInt().coerceAtLeast(1)..(high / step).toInt().coerceAtLeast(1)) {
                if (bin * 2 + 1 >= data.size) break
                most = maxOf(most, hypot(data[bin * 2].toFloat(), data[bin * 2 + 1].toFloat()))
            }
            // The ear hears in steps of loudness: 128 is as loud as it gets.
            bars[i] = (ln(1 + most) / ln(129f)).coerceIn(0f, 1f)
        }
        return bars.size
    }

    @Synchronized fun close() {
        runCatching { capture?.release() }
        capture = null
        session = -1
        failed = false
    }

    private companion object { const val LOW = 23f; const val HIGH = 24000f }
}
