package br.com.lume

import android.content.Intent
import android.media.MediaPlayer
import android.os.SystemClock
import android.view.View

fun ScreenTest.deskAudioTest(): String {
    val app = startActivitySync(Intent(targetContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
    val previousSleep = app.prefs.all["mascot_sleep_delay"] as? Int
    val previousAmbient = app.prefs.all["ambient_delay"] as? Int
    val timer = Entry(Kind.TIMER, "Teste de repouso", now() + 90_000L, id = "test-mascot-sleep")
    fun sleeping() = app.root.findViewWithTag<Eyes>("restingMascot")?.sleeping == true &&
        app.root.findViewWithTag<View>("sleepLetters")?.visibility == View.VISIBLE
    fun waitFor(description: String, timeout: Long, condition: () -> Boolean) {
        val limit = SystemClock.elapsedRealtime() + timeout
        while (SystemClock.elapsedRealtime() < limit) {
            var ready = false
            runOnMainSync { ready = condition() }
            if (ready) return
            SystemClock.sleep(150)
        }
        error(description)
    }
    try {
        runOnMainSync {
            app.prefs.edit().putInt("ambient_delay", 0).putInt("mascot_sleep_delay", 5).apply()
            app.show(Page.HOME)
        }
        waitFor("Mascote não dormiu na Home sem Always On", 8_500L) { app.page == Page.HOME && sleeping() }
        runOnMainSync {
            app.onUserInteraction()
            check(!sleeping())
            app.agenda.put(timer)
        }
        SystemClock.sleep(5_750)
        runOnMainSync {
            check(app.page == Page.HOME && !sleeping()) { "O mascote dormiu durante um timer" }
            app.agenda.remove(timer)
            app.prefs.edit().putInt("ambient_delay", 5).putInt("mascot_sleep_delay", 8).apply()
            app.show(Page.HOME)
        }
        waitFor("Always On não abriu com o mascote acordado", 7_000L) { app.page == Page.AMBIENT && !sleeping() }
        // By day it counts again from when the clock appears.
        waitFor("Mascote não dormiu no Always On", 11_000L) { app.page == Page.AMBIENT && sleeping() }
        capture("lume26-sleep") {}

        val manager = targetContext.getSystemService(android.app.NotificationManager::class.java)
        for (kind in AlertSoundKind.entries) {
            val duration = when (kind) {
                AlertSoundKind.ALARM -> 6_900..20_500
                AlertSoundKind.REMINDER -> 1_300..2_700
                AlertSoundKind.NOTIFICATION -> 300..1_100
            }
            check(kind.styles.size == 4)
            for (style in kind.styles) {
                val preview = AlertSoundProfile(style, kind.fades.last(), kind.fades.last())
                val media = requireNotNull(MediaPlayer.create(targetContext, preview.uri(targetContext))) { preview.name }
                try { check(media.duration in duration) { "${preview.name}: ${media.duration} ms" } }
                finally { media.release() }
            }
            val id = kind.notificationChannel(targetContext, app.prefs)
            try { check(manager.getNotificationChannel(id).sound == kind.profile(app.prefs).uri(targetContext)) }
            finally { manager.deleteNotificationChannel(id) }
        }
        capture("lume26-sounds") { app.show(Page.ALERT_SOUNDS) }
        return "Repouso: Home, Always On, timer ativo e acordar ao toque. Áudio: 12 toques decodificados e canais separados."
    } finally {
        runOnMainSync {
            app.agenda.entries().find { it.id == timer.id }?.let(app.agenda::remove)
            app.prefs.edit().apply {
                if (previousSleep == null) remove("mascot_sleep_delay") else putInt("mascot_sleep_delay", previousSleep)
                if (previousAmbient == null) remove("ambient_delay") else putInt("ambient_delay", previousAmbient)
            }.apply()
            app.finish()
        }
    }
}
