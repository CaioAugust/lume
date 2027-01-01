package br.com.lume

import android.annotation.SuppressLint
import android.content.Context
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.os.SystemClock
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

// A single native model is shared by short-lived recognizers. Standby recognition never uploads audio.
object OfflineVoice {
    private var loaded: Model? = null
    @Synchronized fun model(context: Context): Model {
        loaded?.let { return it }
        val dir = File(context.noBackupFilesDir, "pt-0.3")
        val ready = File(dir, ".complete")
        if (!ready.exists()) {
            dir.mkdirs()
            ZipInputStream(context.assets.open("pt-0.3.zip").buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val file = File(dir, entry.name.substringAfter('/'))
                    check(file.canonicalPath.startsWith(dir.canonicalPath + File.separator))
                    file.parentFile?.mkdirs()
                    file.outputStream().buffered().use { zip.copyTo(it) }
                }
            }
            ready.createNewFile()
        }
        return Model(dir.path).also { loaded = it }
    }

    private val phrases = org.json.JSONArray(listOf(
        "que horas são", "que horas são agora", "qual é a hora", "abra o relógio", "qual é a data", "que dia é hoje",
        "crie um time de cinco minutos", "coloque um time de dez segundos", "um temporizador de quinze minutos",
        "inicie o cronômetro", "pause o cronômetro", "zerar o cronômetro", "timer de um minuto", "me acorde amanhã às sete horas",
        "coloque um alarme para as oito e meia da manhã", "alarme para as seis da tarde", "alarme para as nove da noite",
        "todos os dias", "um uma dois duas três quatro cinco seis sete oito nove dez onze doze treze quatorze quinze dezesseis dezessete dezoito dezenove vinte trinta quarenta cinquenta sessenta",
        "meia hora", "duas horas", "vinte e cinco minutos", "dez segundos", "um segundo", "qual o clima", "lista de compras",
        "abra as tarefas", "abra os lembretes", "abra os alarmes", "abra o menu", "fique feliz", "fique triste", "fique apaixonado",
        "fique surpreso", "fique com sono", "fique curioso", "fique normal", "pisque", "[unk]"
    )).toString()

    fun cleanTranscript(raw: String): String {
        val text = raw
            .replace(Regex("^coloque em um (?=alarme |timer |temporizador )"),"coloque um ")
            // Common pt-0.3 segmentation of “crie um timer de ...”.
            .replace(Regex("^crime (time|timer) de "), "crie um timer de ")
        return text.replace(Regex("""^time de (?=.+ (?:segundos?|minutos?|horas?)$)"""),"timer de ")
    }

    fun transcribe(model: Model, samples: ByteArray): String {
        val padded = ByteArray(6400) + samples + ByteArray(8000)
        val text = cleanTranscript(decode(model, padded))
        if (route(text).target !in listOf(Target.HELP, Target.UNKNOWN)) return text
        if (text.endsWith(" minutos") || text.endsWith(" segundos")) {
            val alternative = decode(model, samples)
            if (command(alternative)?.kind == Kind.TIMER && alternative.substringAfter(" de ") == text.substringAfter(" de ")) return alternative
        }
        // Two alignments help short phrases such as "que horas são". Constrained
        // hypotheses may never schedule an event or start a network request.
        for (offset in listOf(0, 160)) {
            val retry = decode(model, if (offset == 0) padded else ByteArray(offset) + padded, phrases)
            if ("[unk]" in retry || retry.isBlank()) continue
            if (route(retry).target in listOf(Target.TIME, Target.DATE, Target.CLOCK, Target.EMOTION, Target.WATCH)) return retry
        }
        return text
    }

    private fun decode(model: Model, samples: ByteArray, grammar: String? = null): String {
        val recognizer = if (grammar == null) Recognizer(model, 16000f) else Recognizer(model, 16000f, grammar)
        return recognizer.use {
            it.acceptWaveForm(samples, samples.size)
            JSONObject(it.finalResult).optString("text").trim()
        }
    }
}

/** Short requests the offline model gets right. */
private val instant = setOf("pare", "parar", "cancelar", "cancela", "silencio", "que horas sao", "que horas sao agora",
    "que dia e hoje", "volte", "voltar")
internal fun instantCommand(text: String) = text.simple().trim() in instant

private val unfinishedWords = setOf("a", "as", "o", "os", "de", "do", "da", "dos", "das", "e", "em", "com", "por",
    "para", "pra", "um", "uma", "sobre", "que", "às", "me", "não", "entre")

internal fun silenceFrames(text: String): Int {
    val last = text.trimEnd().trimEnd('.', ',', '?', '!', ':').substringAfterLast(' ').lowercase()
    return when {
        last in unfinishedWords -> 37
        instantCommand(text) -> 19
        else -> 23
    }
}

private val closedTargets = setOf(Target.TIME, Target.DATE, Target.WEATHER, Target.MUSIC_CONTROL, Target.LIKED, Target.PAUSE, Target.START, Target.RESET,
    Target.PAUSE_TIMER, Target.RESUME_TIMER)

/** A request that is already whole: nothing is missing for the Lume to do it. */
internal fun wholeCommand(text: String): Boolean {
    if (text.isBlank() || text.trimEnd('.', ',', '?', '!', ' ').substringAfterLast(' ').lowercase() in unfinishedWords) return false
    return instantCommand(text) || route(text).target in closedTargets
}

/** Where the words came from, for the log. The words themselves are never written there. */
internal class CloudText(val text: String?, val source: String)

/**
 * What Gemini understood, as soon as it is good enough. The live transcription has the first word. If it is late or fell,
 * the recording is sent at once, and the first of the two wins. What was already on the screen is Gemini's too, and is
 * always better than starting again without it.
 */
internal fun cloudText(cloud: StreamingTranscript, preview: () -> String, reserve: () -> String): CloudText {
    val whole = wholeCommand(preview())
    cloud.await(if (whole) 300 else 700)?.takeIf { it.isNotBlank() }?.let { return CloudText(it, "ao vivo") }
    if (whole) return CloudText(preview(), "prévia")
    val task = FutureTask(reserve)
    thread(name = "lume-transcricao") { task.run() }
    try {
        val until = System.nanoTime() + (if (preview().isBlank()) 2200 else 900) * 1_000_000L
        var heard: String? = null
        var answered = false
        while (System.nanoTime() < until && (cloud.open || !answered)) {
            if (cloud.open) cloud.await(if (answered) 60 else 1)?.takeIf { it.isNotBlank() }?.let { return CloudText(it, "ao vivo") }
            if (answered) continue
            try { heard = task.get(50, TimeUnit.MILLISECONDS); answered = true }
            catch (_: java.util.concurrent.TimeoutException) { continue }
            catch (_: Exception) { answered = true }
            if (!heard.isNullOrBlank()) return CloudText(heard, "reserva")
        }
        preview().takeIf { it.isNotBlank() }?.let { return CloudText(it, "prévia") }
        return CloudText(heard, "nada")
    } finally { task.cancel(true) }
}

/** [remote] is null when Gemini did not answer, blank when it heard no speech. Null asks for another local try. */
internal fun bestTranscript(remote: String?, local: String, tuyaNames: Set<String> = emptySet()): String? = when {
    !remote.isNullOrBlank() -> remote
    // Gemini heard nothing: noise often becomes a word offline, so only trust a known request.
    remote != null -> local.takeIf { route(it, tuyaNames = tuyaNames).target !in listOf(Target.UNKNOWN, Target.SEARCH, Target.AI, Target.HELP) }.orEmpty()
    local.isNotBlank() -> local
    else -> null
}

internal fun needsCloudTranscript(target: Target, localFirst: Boolean) = when (target) {
    Target.UNKNOWN, Target.HELP -> !localFirst
    Target.SEARCH, Target.AI, Target.FIND_MUSIC, Target.PLAY, Target.SCORES, Target.NEWS -> true
    else -> false
}

class Voice(private val context: Context, private val onText: (String) -> Unit,
            private val error: (String) -> Unit, private val status: (String) -> Unit) {
    var activationPhrase: WakePhrase? = null
    var emptyCapture = false
        private set
    @Volatile private var finished = false
    @Volatile private var cancelled = false
    @Volatile private var cloudCapture: StreamingTranscript? = null
    var onPartial: (String) -> Unit = {}
    /** The voice against the room, 0 to 1, every 60 ms while listening. Called on the capture thread. */
    var onLevel: (Float) -> Unit = {}
    // The instrumentation runner can replace the request without sending its fixtures online.
    internal var transcribe: ((Vault, ByteArray) -> String)? = null
    internal var streaming: (String, (String) -> Unit) -> StreamingTranscript = ::CloudTranscript
    fun cancel() { cancelled = true; finished = true; cloudCapture?.close() }
    fun end() { finished = true }
    fun start() {
        thread(name = "lume-voz") {
            try { if (!cancelled) record(context.focusedInput()) }
            catch (_: Exception) { if (!cancelled) error("Confira a permissão do microfone.") }
        }
    }

    fun record(mic: PcmInput, closeMicrophone: Boolean = true) {
        val pcm = java.io.ByteArrayOutputStream()
        var lastSpeech = 0
        var first = -1
        var spoken = 0
        val prefs = Agenda(context).prefs
        val vault = Vault(prefs)
        val online = prefs.getBoolean("cloudMic", true)
        val cloudEnabled = online && vault.ready
        val tuyaNames = if (SMART_HOME_ENABLED) TuyaStore(context).names() else emptySet()
        // Without a key, the recognition of Android hears far better than the small model kept here.
        if (online && !vault.ready && transcribe == null && tuyaNames.isEmpty() && MainActivity.visible &&
            AndroidSpeech.available(context) && mic.pause()) {
            val done = try { heardByAndroid() } finally { if (closeMicrophone && cancelled) mic.close() else mic.resume() }
            if (done) { if (closeMicrophone) mic.close(); return }
        }
        val room = InputLevel(prefs.getInt("sensitivity",1))
        val firstSpeechTimeoutFrames = if (activationPhrase == null) 350 else 135
        val captions = TurnCaptions { if (!cancelled) onPartial(it) }
        val live = LiveTranscript(context.applicationContext) { captions.publish(withoutCall(it), fromCloud = false) }
        var localListening = true
        // With Tuya configured, classify locally before sending any audio to a cloud recognizer.
        val cloud = if (cloudEnabled && transcribe == null && tuyaNames.isEmpty()) runCatching {
            streaming(vault.read()) { captions.publish(withoutCall(it), fromCloud = true) }
        }.getOrNull() else null
        cloudCapture = cloud
        if (cancelled) cloud?.close()
        // The offline words are often wrong and get corrected in front of the person. They only show if Gemini is late.
        if (cloud != null) captions.localFrom = Long.MAX_VALUE
        var checked = ""
        var whole = false
        var sound = 0.0
        var loud = 0.0
        var calm = 0
        var peak = 0.0
        var softFrames = 0
        var aboveGate = 0
        var sentAudio = false
        try {
            status("Ouvindo…")
            val block = ByteArray(FRAME)
            while (!finished && pcm.size() < 32000 * 25) {
                mic.read(block)
                pcm.write(block)
                val level = energy(block)
                peak = maxOf(peak,level)
                sound += (level - sound) * .1
                loud = maxOf(loud, sound)
                calm = if (sound < loud * .45) calm + 1 else 0
                softFrames = if (level > room.sustainedThreshold()) softFrames + 1 else 0
                aboveGate = if (level > room.threshold()) aboveGate + 1 else 0
                // A click or a brief pulse of noise does not restart the silence timer.
                val speaking = aboveGate >= 2 || softFrames >= 3
                room.observe(level,lastSpeech != 0)
                if (localListening) {
                    live.feed(block,speaking)
                    // Gemini is hearing: the offline decoder leaves the processor to the rest.
                    if (captions.cloud) { localListening = false; live.cancel() }
                    else if (cloud != null && !cloud.open) captions.localFrom = 0
                }
                if (pcm.size() % (3 * FRAME) == 0)
                    onLevel((kotlin.math.ln(maxOf(1.0, level / room.noise)) / kotlin.math.ln(30.0)).toFloat().coerceIn(0f, 1f))
                if (speaking) {
                    if (first < 0) {
                        first = pcm.size()
                        if (cloud?.open == true) captions.localFrom = SystemClock.elapsedRealtime() + 1800
                    }
                    lastSpeech = pcm.size()
                    // Retain the complete onset, but a startup pop while the room
                    // estimate settles must not count as a command on its own.
                    if (pcm.size() > 4*FRAME) spoken++
                }
                if (cloud != null) {
                    if (sentAudio) cloud.feed(block)
                    else if (spoken >= 5) {
                        // Send the onset along with the current frame, after confirming sustained speech.
                        val start = maxOf(0, first - 10 * FRAME)
                        cloud.feed(pcm.toByteArray(), start)
                        sentAudio = true
                    }
                }
                val quietFrames = (pcm.size() - lastSpeech) / FRAME
                if (captions.cloud && spoken >= 5) {
                    val words = captions.latest
                    if (words != checked) { checked = words; whole = wholeCommand(words) }
                    // Music or noise can sound like a voice that never stops. Words that no longer change, in a room that
                    // stays quieter than the voice was, say it did. A breath is short, and the captions may only be late.
                    val still = SystemClock.elapsedRealtime() - captions.changedAt
                    if (still >= (if (whole) 700 else 1200) && calm >= (if (whole) 25 else 40) || still >= if (whole) 2500 else 5000) break
                    if (whole && lastSpeech > 0 && quietFrames >= 17) break
                }
                if (lastSpeech > 0 && quietFrames >= 19 && quietFrames >= silenceFrames(captions.latest)) {
                    if (spoken >= 5) break
                    spoken = 0; lastSpeech = 0; first = -1
                }
                if (lastSpeech == 0 && pcm.size() >= firstSpeechTimeoutFrames * FRAME) break
            }
        } catch (e: Exception) {
            live.cancel()
            cloud?.close()
            throw e
        } finally { if (closeMicrophone) mic.close() }
        try {
            if (cancelled || spoken < 5 || peak < room.noise * 1.5) {
                live.cancel()
                if (!cancelled) noCommand()
                return
            }
            status("Um instante…")
            endedAt = SystemClock.elapsedRealtime()
            if (localListening) live.end()
            cloud?.end()
            val captured = pcm.toByteArray()
            val clip by lazy {
                val clipStart = maxOf(0, first - 10 * FRAME)
                val clipEnd = minOf(lastSpeech + 9 * FRAME, captured.size)
                louder(captured.copyOfRange(clipStart, clipEnd), if (peak < 300) 32.0 else 12.0)
            }
            val remote = cloud?.let { cloudText(it, { captions.fromCloud }) { SpeechApi.listen(vault, clip) } }
            if (cancelled) return
            if (remote != null) logged(remote.source)
            if (!remote?.text.isNullOrBlank()) {
                live.cancel()
                deliver(withoutCall(remote!!.text!!), remote.text)
                return
            }
            cloud?.close()
            val local = live.finish(if (cloud == null) 1100 else 450)
            if (cancelled) return
            val quick = withoutCall(local)
            if (activationOnly(local)) {
                noCommand()
                return
            }
            var offline = quick
            val retryLocal = route(quick, tuyaNames = tuyaNames).target in setOf(Target.HELP, Target.UNKNOWN)
            if (retryLocal) {
                val retried = SpeechDecoder.transcribe(context, clip)
                // The whole recording at one volume is heard better than it was live, so it also wins when nobody else will check.
                if (offline.isBlank() || retried.isNotBlank() && (cloud == null && !cloudEnabled ||
                    route(withoutCall(retried), tuyaNames = tuyaNames).target !in setOf(Target.HELP, Target.UNKNOWN)))
                    offline = withoutCall(retried)
            }
            if (cancelled) return
            val needsCloud = needsCloudTranscript(route(offline, tuyaNames = tuyaNames).target, tuyaNames.isNotEmpty())
            val heard = if (cloud != null) remote?.text else if (cloudEnabled && needsCloud) {
                val request = transcribe ?: SpeechApi::listen
                val task = FutureTask { request(vault, clip) }
                thread(name = "lume-transcricao") { task.run() }
                try { runCatching { task.get(1800, TimeUnit.MILLISECONDS) }.getOrNull() }
                finally { task.cancel(true) }
            } else null
            logged("no aparelho")
            deliver(bestTranscript(heard?.let(::withoutCall), offline, tuyaNames).orEmpty(), heard ?: local)
        } finally {
            cloud?.close()
            cloudCapture = null
        }
    }

    /** True when the turn is over. False when Android could not listen and nobody had spoken yet: the Lume goes on by itself. */
    private fun heardByAndroid(): Boolean {
        status("Ouvindo…")
        endedAt = SystemClock.elapsedRealtime()
        val heard = AndroidSpeech.listen(context, object : AndroidSpeech.Turn {
            override val cancelled get() = this@Voice.cancelled
            override val finished get() = this@Voice.finished
            override fun partial(text: String) { if (!cancelled) onPartial(withoutCall(text)) }
            override fun level(value: Float) { if (!cancelled) onLevel(value) }
            override fun ended() { endedAt = SystemClock.elapsedRealtime(); if (!cancelled) status("Um instante…") }
        })
        if (cancelled) return true
        val text = heard.text
        if (text == null && !heard.begun && !finished) return false
        when {
            text == null -> error("Não entendi. Pode repetir?")
            text.isBlank() -> noCommand()
            else -> { logged("no Android"); deliver(withoutCall(text), text) }
        }
        return true
    }

    private fun logged(source: String) { android.util.Log.i("LumeVoz", "texto em ${SystemClock.elapsedRealtime() - endedAt} ms ($source)") }

    companion object {
        /** When the last request ended, to know how long its answer took. */
        @Volatile internal var endedAt = 0L
    }

    private fun deliver(text: String, original: String) {
        when {
            cancelled -> return
            activationOnly(original) || activationOnly(text) -> noCommand()
            text.isBlank() -> error("Não entendi. Pode repetir?")
            else -> onText(text)
        }
    }

    /** "Olá, Lume, que horas são?" said in one breath: keep only the request. */
    private fun withoutCall(text: String) = if (activationPhrase == null) text else stripCall(text)

    private fun noCommand() {
        emptyCapture = true
        error("Não ouvi nada. Pode repetir?")
    }

    private fun activationOnly(text: String) = activationPhrase != null && text.isNotBlank() && stripCall(text).isBlank()
}

private class TurnCaptions(private val show: (String) -> Unit) {
    @Volatile var latest = ""
        private set
    /** Gemini already said something in this turn. */
    @Volatile var cloud = false
        private set
    @Volatile var changedAt = 0L
        private set
    /** Until then the offline words wait for Gemini's. */
    @Volatile var localFrom = 0L
    val fromCloud get() = if (cloud) latest else ""

    @Synchronized fun publish(text: String, fromCloud: Boolean) {
        if (text.isBlank() || (cloud && !fromCloud)) return
        if (!fromCloud && SystemClock.elapsedRealtime() < localFrom) return
        cloud = fromCloud
        if (text == latest) return
        latest = text
        changedAt = SystemClock.elapsedRealtime()
        show(text)
    }
}

interface PcmInput : java.io.Closeable {
    fun read(frame: ByteArray)
    /** Lets another app hear the microphone until [resume]. False when this one cannot. */
    fun pause(): Boolean = false
    fun resume() {}
}

var microphone: (Int) -> PcmInput = ::openMicrophone

// The same path is used during enrollment, standby, button press, local decoding
// and optional transcription. Keep the learned noise state when passing the mic on.
fun Context.focusedInput(): PcmInput {
    val mode = Agenda(this).prefs.getInt("voiceFocus",1).coerceIn(0,2)
    return FilteredInput(microphone(mode),mode)
}

class FilteredInput(private val source: PcmInput, mode: Int) : PcmInput {
    private val rumble = MicFilter()
    private val focus = if (mode > 0) VoiceFocus(mode) else null
    /** The newest frame before any filter. The call model was trained on unprocessed audio. */
    val raw = ByteArray(FRAME)
    override fun read(frame: ByteArray) {
        source.read(frame)
        if (frame.size == raw.size) frame.copyInto(raw)
        rumble.process(frame)
        focus?.process(frame)
    }
    override fun pause() = source.pause()
    override fun resume() = source.resume()
    override fun close() = source.close()
}

// Three seconds of audio buffering keep the first command syllable during keyword decoding.
@SuppressLint("MissingPermission")
private fun openMicrophone(mode: Int): PcmInput = try {
    openSource(MediaRecorder.AudioSource.VOICE_RECOGNITION,mode)
} catch (failure: RuntimeException) {
    if (failure is SecurityException) throw failure
    openSource(MediaRecorder.AudioSource.MIC,mode)
}

@SuppressLint("MissingPermission")
private fun openSource(source: Int, mode: Int): PcmInput {
    val channel = AudioFormat.CHANNEL_IN_MONO
    val format = AudioFormat.ENCODING_PCM_16BIT
    val size = AudioRecord.getMinBufferSize(16000, channel, format).coerceAtLeast(96000)
    val mic = AudioRecord(source, 16000, channel, format, size)
    val requests = MicRequests(mode)
    var echo: AcousticEchoCanceler? = null
    fun release() {
        runCatching { echo?.release() }
        mic.release()
    }
    try {
        check(mic.state == AudioRecord.STATE_INITIALIZED)
        echo = requests.configure(mic)
        mic.startRecording()
        check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        return object : PcmInput, DiagnosableInput {
            override fun report(context: Context) = requests.snapshot(context,mic,echo)
            override fun read(frame: ByteArray) {
                var offset = 0
                while (offset < frame.size) {
                    val n = mic.read(frame,offset,frame.size-offset,AudioRecord.READ_BLOCKING)
                    check(n > 0)
                    offset += n
                }
            }
            override fun pause(): Boolean { mic.stop(); return true }
            override fun resume() {
                mic.startRecording()
                check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            }
            override fun close() = release()
        }
    } catch (e: Exception) {
        release()
        throw e
    }
}
