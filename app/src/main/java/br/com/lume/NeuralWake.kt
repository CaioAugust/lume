package br.com.lume

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/** The one call the bundled model was trained for. Its title is shown wherever the app says what to say. */
enum class WakePhrase(val title: String) { EI_LUME("Ei, Lume") }
fun Context.wakePhrase() = WakePhrase.EI_LUME

interface WakeMatcher {
    val noiseLevel: Double
    var heard: ((Heard) -> Unit)?
    var tooLong: (() -> Unit)?
    fun accept(frame: ByteArray): Boolean
}

/** One judged moment. [confidence] is the model's score from 0 to 1. */
data class Heard(val word: String, val confidence: Double, val score: Double?, val accepted: Boolean, val other: Boolean)

/** A detector with the current sensitivity. Loading the model takes a moment the first time. */
fun Context.wakeDetector(): NeuralWake {
    val sensitivity = Agenda(this).prefs.getInt("sensitivity", 1)
    return NeuralWake(CallModel.get(this), sensitivity)
}

/**
 * Loudness of the sound in 40 bands, one row every 10 ms, as the call model was trained to see it.
 * Must match Mel in treino/rede.py. Plain Kotlin, so it runs in unit tests.
 */
class CallSpectrum {
    private val real = FloatArray(SIZE)
    private val imaginary = FloatArray(SIZE)
    private val power = FloatArray(SIZE / 2 + 1)
    private val hann = FloatArray(LENGTH) { (.5 - .5 * cos(2 * PI * it / LENGTH)).toFloat() }
    private val cosines = FloatArray(SIZE / 2) { cos(2 * PI * it / SIZE).toFloat() }
    private val sines = FloatArray(SIZE / 2) { -sin(2 * PI * it / SIZE).toFloat() }
    private val bands: Array<FloatArray>
    private val starts: IntArray

    init {
        fun mel(hertz: Double) = 2595 * log10(1 + hertz / 700)
        val edges = DoubleArray(BANDS + 2) { 700 * (10.0.pow((mel(LOW) + (mel(HIGH) - mel(LOW)) * it / (BANDS + 1)) / 2595) - 1) }
        val full = Array(BANDS) { b ->
            FloatArray(SIZE / 2 + 1) {
                val f = it * 16000.0 / SIZE
                maxOf(0.0, minOf((f - edges[b]) / (edges[b + 1] - edges[b]), (edges[b + 2] - f) / (edges[b + 2] - edges[b + 1]))).toFloat()
            }
        }
        starts = IntArray(BANDS) { b -> full[b].indexOfFirst { it > 0 }.coerceAtLeast(0) }
        bands = Array(BANDS) { b -> full[b].copyOfRange(starts[b], maxOf(starts[b], full[b].indexOfLast { it > 0 } + 1)) }
    }

    /** 25 ms of [samples] from [offset] in, one row out. */
    fun row(samples: FloatArray, offset: Int, out: FloatArray, at: Int) {
        for (i in 0 until SIZE) {
            val j = Integer.reverse(i) ushr (32 - BITS)
            real[j] = if (i < LENGTH) samples[offset + i] * hann[i] else 0f
            imaginary[j] = 0f
        }
        var half = 1
        while (half < SIZE) {
            val stride = SIZE / 2 / half
            for (start in 0 until SIZE step half * 2) for (k in 0 until half) {
                val c = cosines[k * stride]
                val s = sines[k * stride]
                val a = start + k
                val b = a + half
                val x = real[b] * c - imaginary[b] * s
                val y = real[b] * s + imaginary[b] * c
                real[b] = real[a] - x
                imaginary[b] = imaginary[a] - y
                real[a] += x
                imaginary[a] += y
            }
            half *= 2
        }
        for (i in power.indices) power[i] = real[i] * real[i] + imaginary[i] * imaginary[i]
        for (b in 0 until BANDS) {
            var sum = FLOOR
            val weights = bands[b]
            for (i in weights.indices) sum += weights[i] * power[starts[b] + i]
            out[at + b] = ln(sum)
        }
    }

    companion object {
        const val BANDS = 40
        const val LENGTH = 400
        const val HOP = 160
        const val FLOOR = 30f
        private const val BITS = 9
        private const val SIZE = 1 shl BITS
        private const val LOW = 80.0
        private const val HIGH = 7600.0
    }
}

/** Scores 1.6 s of sound: [WINDOW] rows of [CallSpectrum], the oldest first, from [offset]. */
fun interface CallScorer {
    fun score(rows: FloatArray, offset: Int): Float
    companion object { const val WINDOW = 160 }
}

/** The network trained from scratch for the call (treino/treinar.py). One per process. */
class CallModel private constructor(context: Context) : CallScorer {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val image = ByteBuffer.allocateDirect(CallScorer.WINDOW * CallSpectrum.BANDS * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    init {
        // The library would send usage data to Microsoft. Its starter is removed from the manifest too.
        runCatching { env.setTelemetry(false) }
        session = OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(1)
            options.setInterOpNumThreads(1)
            options.addConfigEntry("session.intra_op.allow_spinning", "0")
            env.createSession(context.assets.open("chamada/ei-lume.onnx").use { it.readBytes() }, options)
        }
    }

    @Synchronized override fun score(rows: FloatArray, offset: Int): Float {
        // The average level goes away, so a soft voice looks like a loud one.
        var sum = 0.0
        for (i in offset until offset + image.capacity()) sum += rows[i]
        val mean = (sum / image.capacity()).toFloat()
        image.clear()
        for (b in 0 until CallSpectrum.BANDS) for (t in 0 until CallScorer.WINDOW)
            image.put((rows[offset + t * CallSpectrum.BANDS + b] - mean) / 3)
        image.rewind()
        return OnnxTensor.createTensor(env, image, longArrayOf(1, 1, CallSpectrum.BANDS.toLong(), CallScorer.WINDOW.toLong())).use { tensor ->
            session.run(mapOf("som" to tensor)).use { (it[0] as OnnxTensor).floatBuffer.get(0) }
        }
    }

    companion object {
        private var shared: CallModel? = null
        @Synchronized fun get(context: Context) = shared ?: CallModel(context.applicationContext).also { shared = it }
    }
}

/**
 * Listens for the trained call. Scores the last 1.6 s every 80 ms, whatever the loudness:
 * there is no "word" to cut out first, so a soft call or one over background noise still counts.
 */
class NeuralWake(private val model: CallScorer, sensitivity: Int) : WakeMatcher {
    /** Score needed to wake, after the sensitivity setting. */
    val limit = THRESHOLD + shift(sensitivity)
    private val room = InputLevel(2)
    override val noiseLevel get() = room.noise
    override var heard: ((Heard) -> Unit)? = null
    override var tooLong: (() -> Unit)? = null
    private var measured = 0
    private var judged = 0
    /** Share of 80 ms steps that needed the model, in percent: the rest was a quiet room. */
    val work get() = if (judged == 0) 0 else measured * 100 / judged
    /** How close the newest step came to waking, from 0 to 1 (1 wakes). For the test screen. */
    @Volatile var progress = 0f
        private set

    private val spectrum = CallSpectrum()
    private val samples = FloatArray(PAST + STEP)
    private var filled = 0
    /** The newest window plus one step, to score the step before when coming back from a pause. */
    private val rows = FloatArray((CallScorer.WINDOW + ROWS) * CallSpectrum.BANDS) { ln(CallSpectrum.FLOOR) }
    private var previous = Float.NaN
    private var ticks = 0
    private var active = 0
    private var refractory = 0
    private var best = QUIET
    private var falling = 0

    override fun accept(frame: ByteArray): Boolean {
        val level = energy(frame)
        // Only an unmistakably quiet room may skip work. This is not a speech gate.
        if (level > room.noise * GATE || level > 400) active = HOLD else if (active > 0) active--
        room.observe(level, false)
        for (i in 0 until FRAME / 2) {
            samples[PAST + filled++] = ((frame[i * 2 + 1].toInt() shl 8) or (frame[i * 2].toInt() and 255)).toFloat()
        }
        if (filled < STEP) return false
        filled = 0
        val fresh = ROWS * CallSpectrum.BANDS
        rows.copyInto(rows, 0, fresh)
        for (i in 0 until ROWS) spectrum.row(samples, i * CallSpectrum.HOP, rows, rows.size - fresh + i * CallSpectrum.BANDS)
        samples.copyInto(samples, 0, STEP)
        ticks++
        judged++
        if (active == 0 && ticks % REFRESH != 0) {
            previous = Float.NaN
            return judge(QUIET)
        }
        measured++
        // Two steps in a row have to agree: a single odd one is not a call.
        val before = if (previous.isNaN()) model.score(rows, 0) else previous
        previous = model.score(rows, fresh)
        return judge((before + previous) / 2)
    }

    private fun judge(value: Float): Boolean {
        progress = ((value - QUIET) / (limit - QUIET)).coerceIn(0f, 1f)
        if (refractory > 0) { refractory--; return false }
        if (value >= limit) {
            refractory = REST
            best = QUIET
            falling = 0
            heard?.invoke(Heard("chamada", sigmoid(value - limit).toDouble(), null, accepted = true, other = false))
            return true
        }
        // Report a near miss once, after its score has passed the peak.
        if (value > best) { best = value; falling = 0 } else if (best > QUIET && ++falling >= 8) {
            if (best >= limit - NEAR) heard?.invoke(Heard("chamada", sigmoid(best - limit).toDouble(), null, accepted = false, other = false))
            best = QUIET
            falling = 0
        }
        return false
    }

    companion object {
        /** Score chosen on real speech the training never saw (treino/treinar.py). */
        const val THRESHOLD = .45f
        private const val STEP = 1280
        private const val PAST = CallSpectrum.LENGTH - CallSpectrum.HOP
        private const val ROWS = STEP / CallSpectrum.HOP
        /** 20 ms louder than this many times the room level: something to hear. A call is far above it. */
        private const val GATE = 1.6
        private const val HOLD = 75
        private const val REFRESH = 25
        private const val REST = 15
        /** A near miss: within this much of waking. */
        const val NEAR = 1.5f
        private const val QUIET = -4.5f
        private fun sigmoid(x: Float) = 1 / (1 + exp(-x))

        /** Sensitivity moves the required score around the one measured in training. */
        fun shift(sensitivity: Int) = floatArrayOf(.8f, 0f, -.45f, -1f)[sensitivity.coerceIn(0, 3)]
    }
}
