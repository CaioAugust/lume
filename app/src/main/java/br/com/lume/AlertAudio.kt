package br.com.lume

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

enum class AlertSoundKind(val title: String, val usage: Int) {
    ALARM("Alarmes e timers", AudioAttributes.USAGE_ALARM),
    REMINDER("Lembretes", AudioAttributes.USAGE_NOTIFICATION_EVENT),
    NOTIFICATION("Notificações", AudioAttributes.USAGE_NOTIFICATION);

    val key get() = "alert_sound_${name.lowercase()}"
    val styles get() = AlertStyle.entries.filter { it.kind == this }
    val fades get() = when (this) {
        ALARM -> listOf(0, 500, 1000, 2000)
        REMINDER -> listOf(0, 100, 250, 500)
        NOTIFICATION -> listOf(0, 40, 80, 150)
    }
    val attributes get() = AudioAttributes.Builder().setUsage(usage)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    companion object {
        fun forEntry(kind: Kind) = if (kind == Kind.REMINDER) REMINDER else ALARM
    }
}

enum class AlertStyle(val title: String, val kind: AlertSoundKind) {
    CLASSIC("Clássico", AlertSoundKind.ALARM),
    ARGON("Argon", AlertSoundKind.ALARM),
    HELIUM("Helium", AlertSoundKind.ALARM),
    NEON("Neon", AlertSoundKind.ALARM),
    CAPELLA("Capella", AlertSoundKind.REMINDER),
    POLARIS("Polaris", AlertSoundKind.REMINDER),
    PIZZICATO("Pizzicato", AlertSoundKind.REMINDER),
    PROCYON("Procyon", AlertSoundKind.REMINDER),
    DOINK("Doink", AlertSoundKind.NOTIFICATION),
    ADARA("Adara", AlertSoundKind.NOTIFICATION),
    ALYA("Alya", AlertSoundKind.NOTIFICATION),
    SELENIUM("Selenium", AlertSoundKind.NOTIFICATION)
}

data class AlertSoundProfile(val style: AlertStyle, val fadeIn: Int, val fadeOut: Int) {
    val name get() = "lume_alert_${style.kind.name.lowercase()}_${style.name.lowercase()}_${fadeIn}_$fadeOut"
    fun uri(context: Context): Uri = Uri.parse("android.resource://${context.packageName}/raw/$name")
}

fun AlertSoundKind.profile(prefs: SharedPreferences): AlertSoundProfile {
    val style = styles.firstOrNull { it.name == prefs.getString("${key}_style", null) } ?: styles.first()
    val defaults = when (this) {
        AlertSoundKind.ALARM -> 500 to 500
        AlertSoundKind.REMINDER -> 100 to 250
        AlertSoundKind.NOTIFICATION -> 0 to 40
    }
    fun fade(suffix: String, default: Int): Int {
        val stored = prefs.getInt("${key}_$suffix", default).coerceIn(0, 2000)
        return fades.minBy { kotlin.math.abs(it - stored) }
    }
    return AlertSoundProfile(style, fade("in", defaults.first), fade("out", defaults.second))
}

fun AlertSoundKind.save(prefs: SharedPreferences, profile: AlertSoundProfile) {
    require(profile.style.kind == this && profile.fadeIn in fades && profile.fadeOut in fades)
    prefs.edit().putString("${key}_style", profile.style.name).putInt("${key}_in", profile.fadeIn)
        .putInt("${key}_out", profile.fadeOut).apply()
}

fun AlertSoundKind.notificationChannel(context: Context, prefs: SharedPreferences): String {
    val profile = profile(prefs)
    // Android keeps the sound of a channel fixed. Each sound configuration has a stable channel.
    val id = "${key}_${profile.style.name.lowercase()}_${profile.fadeIn}_${profile.fadeOut}"
    val manager = context.getSystemService(NotificationManager::class.java)
    val importance = if (this == AlertSoundKind.NOTIFICATION) NotificationManager.IMPORTANCE_DEFAULT
        else NotificationManager.IMPORTANCE_HIGH
    val channel = NotificationChannel(id, "$title · ${profile.style.title}", importance)
    channel.setSound(profile.uri(context), attributes)
    manager.createNotificationChannel(channel)
    return id
}

class AlertPlayback(private val context: Context) {
    private val ui = Handler(Looper.getMainLooper())
    private var current: Ringtone? = null
    private var ramp: Runnable? = null
    private val clipMonitor = object : Runnable {
        override fun run() {
            if (current?.isPlaying == true) ui.postDelayed(this, 250L) else release()
        }
    }
    private var volume = 1f
    private var fadeOut = 0
    var previewing = false
        private set
    private var onPreviewDone: (() -> Unit)? = null

    fun preview(kind: AlertSoundKind, profile: AlertSoundProfile, finished: () -> Unit = {}) {
        start(kind, profile, sample = true)
        if (current == null) finished() else onPreviewDone = finished
    }

    fun ring(kind: AlertSoundKind, profile: AlertSoundProfile) = start(kind, profile, sample = false)

    private fun start(kind: AlertSoundKind, profile: AlertSoundProfile, sample: Boolean) {
        release()
        val loop = !sample && kind == AlertSoundKind.ALARM
        previewing = sample
        fadeOut = if (sample) 0 else profile.fadeOut
        val file = if (loop) profile.copy(fadeIn = 0, fadeOut = 0) else profile
        val attributes = if (sample) AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build() else kind.attributes
        val tone = RingtoneManager.getRingtone(context, file.uri(context))
            ?: if (!sample) RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(
                if (kind == AlertSoundKind.ALARM) RingtoneManager.TYPE_ALARM else RingtoneManager.TYPE_NOTIFICATION))
            else null
        if (tone == null) { release(); return }
        current = tone
        volume = if (loop && profile.fadeIn > 0) 0f else 1f
        try {
            tone.audioAttributes = attributes
            tone.isLooping = loop
            tone.volume = volume
            tone.play()
            if (volume < 1f) fadeTo(1f, profile.fadeIn) {}
            if (!loop) ui.postDelayed(clipMonitor, 500L)
        } catch (_: RuntimeException) { release() }
    }

    fun stopPreview() {
        if (previewing) release()
    }

    fun stop() {
        if (current == null) return
        if (fadeOut > 0 && volume > 0f) fadeTo(0f, fadeOut, ::release) else release()
    }

    private fun fadeTo(target: Float, duration: Int, complete: () -> Unit) {
        ramp?.let(ui::removeCallbacks)
        val tone = current ?: return
        val from = volume
        val start = SystemClock.elapsedRealtime()
        val step = object : Runnable {
            override fun run() {
                val elapsed = (SystemClock.elapsedRealtime() - start).toFloat() / duration
                val part = elapsed.coerceIn(0f, 1f)
                val eased = part * part * (3f - 2f * part)
                volume = from + (target - from) * eased
                tone.volume = volume
                if (part < 1f) ui.postDelayed(this, 30L) else {
                    ramp = null
                    complete()
                }
            }
        }
        ramp = step
        ui.post(step)
    }

    fun release() {
        ramp?.let(ui::removeCallbacks)
        ramp = null
        ui.removeCallbacks(clipMonitor)
        current?.stop()
        current = null
        previewing = false
        val completed = onPreviewDone
        onPreviewDone = null
        completed?.invoke()
    }
}
