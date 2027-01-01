package br.com.lume

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.widget.TextView
import kotlin.concurrent.thread

private const val OPT_IN = "wake"
private const val STOP = "br.com.lume.STOP_WAKE"
private const val CHANNEL = "voice"
private const val NOTICE = 22

fun Context.hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
/** On from the first use, as long as the microphone is allowed, until the person turns it off. */
val MainActivity.wakeEnabled get() = !wakeSuspended && hasMic() && prefs.getBoolean(OPT_IN, true)
fun MainActivity.wakeLabel() = if (WakeService.instance?.ready == true) "Diga “${wakePhrase().title}”" else "Preparando…"

fun MainActivity.toggleWake() {
    when {
        wakeEnabled -> {
            WakeService.instance?.cancel()
            prefs.edit().putBoolean(OPT_IN, false).apply()
            stopService(Intent(this, WakeService::class.java))
            show(page)
        }
        !hasMic() -> requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 8)
        else -> enableWake()
    }
}

fun MainActivity.enableWake() {
    wakeSuspended = false
    if (WakeService.instance != null) return
    prefs.edit().putBoolean(OPT_IN, true).apply()
    try {
        startForegroundService(Intent(this, WakeService::class.java))
    } catch (_: RuntimeException) {
        prefs.edit().putBoolean(OPT_IN, false).apply()
        toast("O Android não permitiu a ativação por voz.")
    }
    if (page == Page.SETTINGS && !formOpen) show(page)
}

class WakeService : Service() {
    companion object {
        var instance: WakeService? = null
            private set
    }

    private val handler = Handler(Looper.getMainLooper())
    private val agenda by lazy { Agenda(this) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val lock by lazy { getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lume:voz").apply { setReferenceCounted(false) } }
    private var output: SpeechOutput? = null
    @Volatile var usingMic = false
        private set
    @Volatile private var revision = 0
    fun reloadProfile() { revision++ }
    private var quietUntil = 0L
    private var lastNotice = ""
    @Volatile private var monitorStats = "Aguardando áudio"
    @Volatile private var activations = 0L

    override fun dump(fd: java.io.FileDescriptor, writer: java.io.PrintWriter, args: Array<out String>) {
        writer.println("LumeWake mic=$usingMic paused=$paused ready=$ready activations=$activations $monitorStats")
    }
    @Volatile var ready = false
        private set
    @Volatile private var running = false
    @Volatile private var paused = true
    @Volatile private var capture: Voice? = null
        set(value) { field = value; TalkOver.hold(this, value != null) }

    override fun onBind(intent: Intent?) = null

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 0, Intent(this, WakeService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Lume · Ativação por voz").setContentText(text)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Desligar", stop).build()).build()
    }

    @SuppressLint("MissingPermission")
    private fun notice(text: String) {
        if (!running || lastNotice == text) return
        lastNotice = text
        if (notifications.areNotificationsEnabled()) notifications.notify(NOTICE, notification(text))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !hasMic() || !agenda.prefs.getBoolean(OPT_IN, true)) {
            disable()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Ativação por voz", NotificationManager.IMPORTANCE_LOW))
        try {
            startForeground(NOTICE, notification("Preparando o microfone…"))
        } catch (_: RuntimeException) {
            disable()
            return START_NOT_STICKY
        }
        instance = this
        running = true
        output = SpeechOutput(this)
        handler.post(guard)
        thread(name = "lume-modelo") { SpeechDecoder.prepare(this) }
        thread(name = "lume-chamada") {
            try {
                monitor()
            } catch (_: Exception) {
                handler.post { if (running) disable("Confira o microfone e o espaço livre no Android.") }
            } catch (_: LinkageError) {
                handler.post { if (running) disable("Reconhecimento local indisponível neste Android.") }
            }
        }
        return START_NOT_STICKY
    }

    private fun blocked(): Boolean {
        val screen = MainActivity.current
        val time = SystemClock.elapsedRealtime()
        if (output?.active == true || MainActivity.alive?.speech?.active == true || RoutineService.speaking) quietUntil = time + 500
        return time < quietUntil || (screen != null && (screen.formOpen || screen.busy ||
            screen.page == Page.TRAIN || screen.page == Page.TOUR || screen.tour.linking || screen.page == Page.MIC || screen.page == Page.RING || screen.page == Page.EDIT || screen.voice != null ||
            time < screen.reactions.quietUntil)) || agenda.ringing() != null
    }

    private val guard = object : Runnable {
        override fun run() {
            if (!running) return
            if (!lock.isHeld) lock.acquire(10 * 60 * 1000L)
            paused = blocked()
            handler.postDelayed(this, 200)
        }
    }

    // Only the worker owns the microphone. Transfer its live stream to Voice on activation.
    private fun monitor() {
        var version = -1
        var frames = 0L
        var near = 0L
        var matches = 0L
        var best = 0f
        val frame = ByteArray(FRAME)
        val samples = CallSamples(this)
        while (running) {
            if (paused && capture == null) {
                Thread.sleep(100)
                continue
            }
            if (version != revision) {
                version = revision
                if (paused || !running) continue
            }
            // A new detector follows the current sensitivity and the room level of this AudioRecord.
            var matcher = wakeDetector()
            fun observe(matcher: NeuralWake) {
                matcher.heard = {
                    if (!it.accepted) near++
                    best = maxOf(best, it.confidence.toFloat())
                    samples.save(if (it.accepted) "ativou" else "quase", it.confidence.toFloat())
                }
            }
            observe(matcher)
            usingMic = true
            try {
                focusedInput().use { mic ->
                    handler.post {
                        if (running && !ready) {
                            ready = true
                            MainActivity.current?.let { it.root.findViewWithTag<TextView>("wake")?.text = it.wakeLabel() }
                            notice("Diga “${wakePhrase().title}” e faça uma pausa.")
                        }
                    }
                    var resumeUntil = 0L
                    while (running && revision == version) {
                        val session = capture
                        if (session != null) {
                            try {
                                session.record(mic, closeMicrophone = false)
                            } catch (_: Exception) {
                                handler.post {
                                    if (capture === session) {
                                        cancel()
                                        MainActivity.current?.let { app ->
                                            if (app.page == Page.LISTEN || app.chatListening) {
                                                app.chatListening = false
                                                app.heard("Não consegui ouvir. Tente de novo.")
                                            }
                                        }
                                    }
                                }
                            }
                            if (!session.emptyCapture || session.activationPhrase == null) {
                                while (running && capture === session) Thread.sleep(20)
                                break
                            }
                            // The automatic turn only waited for a command. Keep the same
                            // microphone and its filters warm until the UI has rearmed.
                            resumeUntil = SystemClock.elapsedRealtime() + 900
                            while (running && capture === session && SystemClock.elapsedRealtime() < resumeUntil) {
                                mic.read(frame)
                            }
                            if (capture === session) break
                            matcher = wakeDetector()
                            observe(matcher)
                            continue
                        }
                        if (paused) {
                            if (SystemClock.elapsedRealtime() >= resumeUntil) break
                            mic.read(frame)
                            continue
                        }
                        mic.read(frame)
                        frames++
                        // The call model hears the microphone before the noise filters.
                        val audio = (mic as? FilteredInput)?.raw ?: frame
                        samples.add(audio)
                        val match = matcher.accept(audio)
                        if (match) matches++
                        if (match || frames % 50 == 0L) {
                            monitorStats = "frames=$frames matches=$matches near=$near best=${(best * 100).toInt()} limit=${(matcher.limit * 100).toInt()} work=${matcher.work}% noise=${matcher.noiseLevel.toInt()}"
                        }
                        if (match && capture == null) {
                            val task = java.util.concurrent.FutureTask {
                                if (running && !blocked() && capture == null) trigger(true)
                            }
                            handler.post(task)
                            task.get()
                        }
                    }
                }
            } finally { usingMic = false }
        }
    }

    /** [automatic]: after the wake word. [followUp]: the next turn of a conversation, without it. */
    fun trigger(automatic: Boolean = false, followUp: Boolean = false) {
        if (!running || capture != null || !agenda.prefs.getBoolean(OPT_IN, true)) return
        val screen = MainActivity.current
        if (!followUp) screen?.let { it.followUps = 0; it.confused = 0 }
        output?.stop()
        lateinit var session: Voice
        fun complete(text: String?, error: String?) {
            handler.post {
                if (!running || capture !== session) return@post
                quietUntil = SystemClock.elapsedRealtime() + if (automatic && session.emptyCapture) 100 else 650
                paused = true
                capture = null
                notice("Diga “${wakePhrase().title}” e faça uma pausa.")
                val app = screen
                if (app != null) {
                    val inChat = app.chatListening && app.page == Page.CHAT
                    if (app !== MainActivity.current || app.page != Page.LISTEN && !inChat) return@post
                    app.chatListening = false
                    if (text != null) app.ask(text)
                    else if (followUp || inChat) app.show(Page.CHAT)
                    else if (automatic) app.show(Page.HOME)
                    else app.heard(error.orEmpty())
                } else if (text != null) {
                    val request = route(text, tuyaNames = if (SMART_HOME_ENABLED) TuyaStore(this).names() else emptySet())
                    if (request.target == Target.TUYA_POWER) {
                        if (SMART_HOME_ENABLED) {
                            TuyaHome.power(this, requireNotNull(request.tuyaPower)) { answer, _ -> if (running) notice(answer) }
                        } else notice(SMART_HOME_PAUSED)
                        return@post
                    }
                    val answer = agenda.execute(request) ?: "Abra o Lume para esse pedido."
                    notice(answer)
                    if (output?.readLocal == true) {
                        output?.say(answer, "local")
                    }
                    MainActivity.current?.let { if (it.page == Page.HOME && !it.formOpen) it.show(Page.HOME) }
                }
            }
        }
        session = Voice(applicationContext, { complete(it, null) }, { complete(null, it) }) { message ->
            handler.post {
                if (capture === session) {
                    notice(message)
                    screen?.voiceStatus(message)
                }
            }
        }
        session.onPartial = { partial ->
            handler.post { if (capture === session && screen === MainActivity.current) screen?.caption(partial) }
        }
        session.onLevel = { level ->
            handler.post { if (capture === session && screen === MainActivity.current) screen?.listenLevel(level) }
        }
        if (automatic) session.activationPhrase = wakePhrase()
        capture = session
        if (automatic) activations++
        // Within a conversation the conversation stays on screen.
        fun appear(app: MainActivity) {
            if (app.page == Page.CHAT) {
                app.chatListening = true
                app.listenFrom = Page.CHAT
                app.show(Page.CHAT)
            } else app.show(Page.LISTEN)
        }
        screen?.let(::appear)
        notice("Ouvindo…")
    }

    fun end() { capture?.end() }
    fun cancel() {
        if (capture != null) {
            quietUntil = SystemClock.elapsedRealtime() + 450
            paused = true
            capture?.cancel()
            capture = null
        }
        notice("Diga “${wakePhrase().title}” e faça uma pausa.")
    }

    private fun disable(reason: String? = null) {
        agenda.prefs.edit().putBoolean(OPT_IN, false).apply()
        if (reason != null) MainActivity.current?.toast(reason)
        running = false
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        cancel()
        instance = null
        usingMic = false
        handler.removeCallbacks(guard)
        if (lock.isHeld) lock.release()
        output?.close()
        MainActivity.current?.let {
            if (!it.formOpen && (it.page in listOf(Page.HOME, Page.SETTINGS, Page.LISTEN) || it.chatListening)) {
                it.chatListening = false
                it.show(if (it.page == Page.LISTEN) Page.HOME else it.page)
            }
        }
        super.onDestroy()
    }
}
