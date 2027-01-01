package br.com.lume

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.time.ZoneId
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class RoutineService : Service() {
    companion object {
        const val ID = "routineId"
        const val AUTOMATIC = "automatic"
        private const val CHANNEL = "routine_runs"
        @Volatile var speaking = false
            private set
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val running = mutableSetOf<String>()
    private val store by lazy { RoutineStore(applicationContext) }
    private val prefs by lazy { Agenda(applicationContext).prefs }
    private val speech by lazy { SpeechOutput(applicationContext) }
    private val sources = BriefingSources()
    private var lastStart = 0
    @Volatile private var closed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        val id = intent?.getStringExtra(ID)
        val automatic = intent?.getBooleanExtra(AUTOMATIC, false) == true
        val rule = store.all().firstOrNull { it.id == id && (!automatic || it.enabled) }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Execução de automações", NotificationManager.IMPORTANCE_LOW))
        startForeground(812, notification(CHANNEL, rule?.title ?: "Automação", "Executando no Lume").setOngoing(true).build())
        if (rule == null || !running.add(rule.id)) {
            if (running.isEmpty()) stopSelfResult(lastStart)
            return START_NOT_STICKY
        }
        worker.execute {
            val power = getSystemService(PowerManager::class.java)
            val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Lume:Routines")
            val result = try {
                lock.acquire(8 * 60_000L)
                execute(rule)
            } catch (error: Exception) {
                (error as? ServiceError)?.message ?: "Falha na execução"
            } finally {
                if (lock.isHeld) lock.release()
            }
            main.post {
                if (closed) return@post
                store.record(rule.id, result)
                running.remove(rule.id)
                if (running.isEmpty()) stopSelfResult(lastStart)
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(channel: String, title: String, message: String): Notification.Builder {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, channel).setSmallIcon(R.drawable.ic_schedule).setContentTitle(title)
            .setContentText(message).setContentIntent(open)
    }

    private fun execute(rule: Routine): String {
        val city = prefs.getString("city", "São Paulo") ?: "São Paulo"
        val weather = WeatherStore(prefs)
        var forecast: Forecast? = null
        fun currentForecast(): Forecast {
            forecast?.let { return it }
            val fresh = weather.read(city)?.takeIf { now() - it.at < 600_000L }
            return (fresh ?: weather.load(city)).also { forecast = it }
        }
        if (rule.weather != RoutineWeather.ANY) {
            val current = currentForecast()
            if (!rule.weather.matches(current.code, current.current)) return "Condição de clima não atendida"
        }
        val vault = Vault(prefs)
        var success = 0
        var reason = ""
        for (step in rule.steps) {
            if (closed) return "Execução interrompida"
            try {
                when (step.action) {
                    RoutineAction.SHOW -> showMessage(rule, step.text)
                    else -> {
                        if (!vault.ready && (step.action == RoutineAction.SEARCH || !speech.ready)) throw ServiceError("Chave do Gemini ausente")
                        val message = when (step.action) {
                            RoutineAction.SAY, RoutineAction.SHOW -> step.text
                            RoutineAction.WEATHER -> weatherSpeech(currentForecast())
                            RoutineAction.NEWS -> sources.get(BriefingQuery.News(NewsTopic.GENERAL)).answer(ZoneId.systemDefault())
                            RoutineAction.SEARCH -> {
                                val local = briefingQuery(step.text)
                                if (local != null) sources.get(local).answer(ZoneId.systemDefault())
                                else Gemini.ask(vault, emptyList(), step.text, search = true)
                            }
                        }
                        speak(message)
                    }
                }
                success++
            } catch (error: Exception) {
                reason = (error as? ServiceError)?.message ?: "Ação indisponível"
            }
        }
        return when (success) {
            rule.steps.size -> "Concluída"
            0 -> reason
            else -> "$success de ${rule.steps.size} ações · $reason"
        }
    }

    private fun showMessage(rule: Routine, message: String) {
        val manager = getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) throw ServiceError("Notificações desativadas")
        val prefs = getSharedPreferences("lume", MODE_PRIVATE)
        val channel = AlertSoundKind.NOTIFICATION.notificationChannel(this, prefs)
        manager.notify(rule.id, 813, notification(channel, rule.title, message)
            .setStyle(Notification.BigTextStyle().bigText(message)).setAutoCancel(true).build())
        main.post { MainActivity.current?.toast(message) }
    }

    private fun speak(message: String) {
        val finished = CompletableFuture<Boolean>()
        val expires = android.os.SystemClock.elapsedRealtime() + 90_000L
        val request = object : Runnable {
            override fun run() {
                if (finished.isDone) return
                val app = MainActivity.current
                val busy = app != null && (app.busy || app.speech.active || app.voice != null || app.chatListening ||
                    app.page in listOf(Page.LISTEN, Page.RING, Page.TRAIN, Page.TOUR, Page.MIC))
                if (busy || Agenda(this@RoutineService).ringing() != null) {
                    if (android.os.SystemClock.elapsedRealtime() >= expires) finished.complete(false)
                    else main.postDelayed(this, 1200)
                    return
                }
                speaking = true
                speech.onResult = { finished.complete(it) }
                speech.say(message, "routine")
                if (!speech.active) finished.complete(false)
            }
        }
        main.post(request)
        try {
            if (!finished.get(140, TimeUnit.SECONDS)) throw ServiceError("Não consegui reproduzir a voz")
        } finally {
            finished.cancel(false)
            main.removeCallbacks(request)
            main.post {
                speech.onResult = null
                speech.stop()
                speaking = false
            }
        }
    }

    override fun onDestroy() {
        closed = true
        worker.shutdownNow()
        main.removeCallbacksAndMessages(null)
        speech.close()
        speaking = false
        super.onDestroy()
    }
}
