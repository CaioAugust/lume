package br.com.lume

import java.util.Random
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The call model on the device, fed like the microphone: held-out synthetic voices at a normal,
 * soft and distant level, over room noise, plus similar phrases that must not wake it.
 * Needs scripts/testar-chamada.sh. Reports the cost of each 80 ms step.
 */
fun ScreenTest.callTest(): String {
    val names = context.assets.list("chamada").orEmpty().filter { it.endsWith(".pcm") }.sorted()
    check(names.count { it.startsWith("p") } >= 12) { "Rode scripts/testar-chamada.sh" }
    val report = StringBuilder()
    var nanos = 0L
    var steps = 0
    var passed = true
    for ((level, noise) in listOf(1.0 to 30.0, .15 to 30.0, .05 to 30.0)) {
        val hits = mutableListOf<String>()
        val wrong = mutableListOf<String>()
        var work = 0
        for (name in names.filter { it.startsWith("p") || it.startsWith("n") }) {
            val voice = context.assets.open("chamada/$name").use { it.readBytes() }
            val random = Random(7L + name.hashCode())
            val total = 3 * 32000 + voice.size + 48000
            val detector = targetContext.wakeDetector()
            var woke = false
            val frame = ByteArray(FRAME)
            var n = 0
            for (offset in 0 until total - FRAME step FRAME) {
                for (j in 0 until FRAME step 2) {
                    val i = offset + j - 3 * 32000
                    val dry = if (i in 0 until voice.size - 1) (voice[i + 1].toInt() shl 8) or (voice[i].toInt() and 255) else 0
                    val v = (level * dry + noise * random.nextGaussian() + 12 * sin(n++ * 2 * Math.PI * 120 / 16000)).roundToInt().coerceIn(-32768, 32767)
                    frame[j] = v.toByte(); frame[j + 1] = (v shr 8).toByte()
                }
                val start = System.nanoTime()
                if (detector.accept(frame)) woke = true
                if ((offset / FRAME) % 4 == 3) { nanos += System.nanoTime() - start; steps++ }
            }
            work += detector.work
            if (woke) (if (name.startsWith("p")) hits else wrong).add(name.removeSuffix(".pcm"))
        }
        val positives = names.count { it.startsWith("p") }
        report.append("nivel=$level acertos=${hits.size}/$positives falsos=$wrong trabalho=${work / names.size}%\n")
        if (level == 1.0 && (hits.size < positives * 3 / 4 || wrong.size > 1)) passed = false
    }
    report.append("custo medio por passo de 80 ms: ${"%.1f".format(nanos / 1e6 / steps)} ms\n")
    check(passed) { report.toString() }
    return report.toString()
}
