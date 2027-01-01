package br.com.lume

import android.Manifest
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.media.*
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import kotlin.concurrent.thread
import kotlin.math.*

val focusLevels = listOf("Desligado","Auto","Forte")
/** What each level of [focusLevels] does, for the person choosing. */
val focusHints = listOf("Mantém só o filtro de vibrações graves.",
    "Adapta o filtro a sons contínuos, como ventilador e ar-condicionado.",
    "Para ruído constante mais alto. Se a voz perder clareza, volte ao Auto.")

// Keep one five-second take only while this screen is open. Compare the same
// samples at the same gain. The separate local range check discards audio
// as it goes and never dispatches a command.
class MicCheck(private val app: MainActivity) {
    private val mode get() = app.prefs.getInt("voiceFocus",1).coerceIn(0,2)
    private var take: ByteArray? = null
    private var report: MicReport? = null
    private var showingReport = false
    private var job: Thread? = null
    val active get() = job != null
    private val intro = "Deixe um segundo de silêncio e depois diga “Ei, Lume, que horas são?”"
    private var status = intro
    private val levels = FloatArray(50)
    private lateinit var wave: Waveform
    private lateinit var caption: TextView
    private lateinit var recordButton: TextView
    private lateinit var original: TextView
    private lateinit var filtered: TextView

    fun close() {
        job?.interrupt()
        job = null
        take = null
        report = null
        showingReport = false
        status = intro
        levels.fill(0f)
    }

    fun back() {
        if (showingReport) {
            showingReport = false
            app.show(Page.MIC)
        } else app.show(Page.SETTINGS)
    }

    private fun details(info: MicReport) = with(app.root) {
        app.head("Diagnóstico de áudio") { back() }
        corner("Voltar ao teste", 868, Role.SECONDARY) { back() }
        label("Última gravação · Foco ${focusLevels[info.mode].lowercase(pt)} · Dados informados pelo Android", Type.SUPPORT, 24, 76, 912, tint = muted)
        fun field(index: Int, title: String, value: String) {
            val card = box(24 + index % 2 * 462, 108 + index / 2 * 96, 450, 88, panel, 20)
            card.label(title, Type.SUPPORT, 24, 16, 402, tint = muted)
            card.label(value, Type.STRONG, 24, 44, 402)
        }
        field(0,"Microfones internos · ativos / listados",
            (info.active?.toString() ?: "?") + " / " + (info.internal?.toString() ?: "?") + " · " + info.mapping)
        field(1,"Entrada · " + info.route,info.signal)
        field(2,"Cancelamento de eco",info.echo)
        field(3,"Modo do filtro local",focusLevels[info.mode])
        field(4,"Pedido de foco frontal",info.direction)
        field(5,"Pedido de zoom do microfone",info.zoom)
        label("“?” indica dado ausente. A ROM pode agrupar microfones em um canal.\nUm pedido aceito não mede a redução de ruído ou eco.",
            Type.SUPPORT, 24, 404, 912, 52, muted, center, 2)
    }

    fun render() = with(app.root) {
        if (showingReport) report?.let { return@with details(it) }
        app.head("Testar o microfone") { app.show(Page.SETTINGS) }
        val info = corner("Diagnóstico", 868, Role.SECONDARY) {
            if (job != null) return@corner app.toast("Aguarde o fim do teste.")
            if (report == null) return@corner app.toast("Grave 5 s para consultar o diagnóstico.")
            showingReport = true
            app.show(Page.MIC)
        }
        corner("Testar alcance", (info.layoutParams as android.widget.FrameLayout.LayoutParams).leftMargin - 8, Role.SECONDARY) {
            if (job != null) return@corner
            if (app.hasMic()) rangeCheck()
            else app.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),12)
        }
        val noise = box(24, 84, 912, 140, panel, 20)
        noise.label("Redução de ruído", Type.STRONG, 24, 12, 864)
        noise.label(focusHints[mode.coerceIn(focusHints.indices)], Type.SUPPORT, 24, 40, 864, tint = muted)
        noise.tabs(focusLevels, mode, 24, 76, 864, stretch = true, h = SMALL, rest = Role.RAISED) {
            if (job != null) return@tabs
            app.prefs.edit().putInt("voiceFocus", it).apply()
            WakeService.instance?.reloadProfile()
            app.show(Page.MIC)
        }
        val card = box(24, 236, 912, 124, panel, 20)
        wave = card.place(Waveform(context,levels), 24, 16, 864, 56)
        caption = card.label("", Type.STRONG, 24, 84, 864, align = center)
        val w = (912 - 16) / 3
        recordButton = button("", 24, 376, w) {
            if (job != null) {
                job?.interrupt()
            } else if (app.hasMic()) record()
            else app.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),11)
        }
        original = button("Ouvir original", 32 + w, 376, w, role = Role.SECONDARY) { play(false) }
        filtered = button("Ouvir com filtro", 40 + 2 * w, 376, w, role = Role.SECONDARY) { play(true) }
        label("O teste fica só na memória e é apagado ao sair desta tela.", Type.SUPPORT, 24, 440, 912, tint = muted, align = center)
        refresh()
    }

    private fun refresh() {
        recordButton.text = if (job != null) "Parar" else if (take == null) "Gravar 5 s" else "Gravar de novo"
        caption.text = status
        original.usable(take != null && job == null)
        filtered.usable(take != null && job == null && mode > 0)
    }

    private fun runTest(message: String, action: (Thread) -> String) {
        if (job != null || app.page != Page.MIC) return
        val task = thread(start=false,name="lume-teste-mic") {
            val self = Thread.currentThread()
            val result = try { action(self) }
                catch (_: InterruptedException) { "Teste interrompido." }
                catch (_: Exception) { "Confira o microfone e o áudio do Android." }
            app.runOnUiThread {
                if (job === self) {
                    job = null
                    status = result
                    refresh()
                }
            }
        }
        status = message
        job = task
        refresh()
        task.start()
    }

    private fun awaitMicrophone() {
        repeat(60) { if (WakeService.instance?.usingMic != true) return else Thread.sleep(25) }
        check(WakeService.instance?.usingMic != true)
    }

    fun rangeCheck() {
        if (!app.hasMic()) return app.toast("Permita o uso do microfone para testar.")
        levels.fill(0f)
        wave.invalidate()
        val sensitivity = app.prefs.getInt("sensitivity",1).coerceIn(0,3)
        runTest("Preparando o teste local de 20 s…") { self ->
            val detector = app.wakeDetector()
            var hits = 0
            var candidates = 0
            detector.heard = { candidates++ }
            val block = ByteArray(FRAME)
            awaitMicrophone()
            app.focusedInput().use { mic ->
                val end = SystemClock.elapsedRealtime()+20_000
                var lastUpdate = 0L
                while (SystemClock.elapsedRealtime() < end) {
                    if (self.isInterrupted) throw InterruptedException()
                    mic.read(block)
                    val accepted = detector.accept((mic as? FilteredInput)?.raw ?: block)
                    if (accepted) hits++
                    val now = SystemClock.elapsedRealtime()
                    if (accepted || now-lastUpdate >= 100) {
                        lastUpdate = now
                        val count = hits
                        val seconds = ((end-now+999)/1000).coerceAtLeast(0)
                        val level = (ln(1+energy(block)/3)/5).toFloat().coerceIn(0f,1f)
                        app.runOnUiThread {
                            if (job !== self) return@runOnUiThread
                            levels.copyInto(levels,0,1,levels.size)
                            levels[levels.lastIndex] = level
                            wave.invalidate()
                            caption.text = "Diga “${app.wakePhrase().title}” e faça uma pausa · Acertos $count · $seconds s"
                        }
                    }
                }
            }
            when {
                hits > 0 -> "Reconheci $hits · Sensibilidade ${micLevels[sensitivity].lowercase(pt)}"
                candidates > 0 -> "Quase reconheci. Fale um pouco mais perto ou aumente a sensibilidade."
                else -> "Nenhuma chamada reconhecida. Aumente a sensibilidade em Voz do Lume."
            }
        }
    }

    fun record() {
        if (!app.hasMic()) return app.toast("Permita o uso do microfone para testar.")
        val current = mode
        runTest("Preparando o microfone…") { self ->
            awaitMicrophone()
            val data = ByteArray(250*FRAME)
            val block = ByteArray(FRAME)
            var peak = 0.0
            var snapshot: MicReport? = null
            microphone(current).use { mic ->
                repeat(250) { i ->
                    if (self.isInterrupted) throw InterruptedException()
                    mic.read(block)
                    block.copyInto(data,i*FRAME)
                    val volume = energy(block)
                    peak = maxOf(volume,peak)
                    if (i%5 == 0) app.runOnUiThread {
                        if (job !== self) return@runOnUiThread
                        if (i == 0) levels.fill(0f)
                        levels[i/5] = (ln(1+volume/12)/6).toFloat().coerceIn(0f,1f)
                        wave.invalidate()
                        caption.text = if (i<50) "Medindo o ambiente. Aguarde…" else "Fale agora · "+(5-i/50)+" s"
                    }
                }
                snapshot = runCatching { (mic as? DiagnosableInput)?.report(app) }.getOrNull()
            }
            app.runOnUiThread {
                if (job === self) {
                    take = data
                    report = snapshot
                }
            }
            if (peak < 5) "Som muito baixo. Confira o microfone e a distância."
            else "Compare o áudio ou abra o diagnóstico desta gravação."
        }
    }

    private fun play(withFilter: Boolean) {
        val data = take ?: return
        val selected = mode
        runTest(if (withFilter) "Reproduzindo com filtro…" else "Reproduzindo o original…") { self ->
            val gain = speechGain(data)
            val block = ByteArray(FRAME)
            val rumble = MicFilter()
            val focus = if (withFilter) VoiceFocus(selected) else null
            val track = AudioTrack.Builder()
                .setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setBufferSizeInBytes(maxOf(6400,AudioTrack.getMinBufferSize(16000,AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT))).build()
            try {
                track.play()
                var written = 0
                for (i in data.indices step FRAME) {
                    if (self.isInterrupted) throw InterruptedException()
                    data.copyInto(block,0,i,i+FRAME)
                    if (focus != null) {
                        rumble.process(block)
                        focus.process(block)
                    }
                    // Apply the same gain after processing, so changing the playback
                    // level never changes the noise estimate or masks the difference.
                    if (gain > 1.05) amplify(block,gain)
                    var offset = 0
                    while (offset < FRAME) {
                        val n = track.write(block,offset,FRAME-offset)
                        check(n > 0)
                        written += n
                        offset += n
                    }
                }
                repeat(40) { if (track.playbackHeadPosition < written/2) Thread.sleep(15) }
            } finally {
                track.release()
            }
            "Compare os modos usando a mesma gravação."
        }
    }

    private class Waveform(context: Context, val levels: FloatArray) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()/levels.size
            for (i in levels.indices) {
                val x = (i+.5f)*w
                val h = maxOf(3f,levels[i]*height*.48f)
                paint.color = if (levels[i] > 0) accent else muted
                paint.alpha = if (levels[i] > 0) 255 else 100
                canvas.drawRoundRect(x-4,height/2f-h,x+4,height/2f+h,4f,4f,paint)
            }
        }
    }
}
