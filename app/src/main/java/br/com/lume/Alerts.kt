package br.com.lume

import android.app.*
import android.content.*

class Agenda(context: Context) : Planner(context, Alerts::class.java) {
    fun notify(item: Entry) {
        val kind = AlertSoundKind.forEntry(item.kind)
        val channel = kind.notificationChannel(context, prefs)
        val show = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_alarm).setContentTitle(item.title)
            .setContentText(item.kind.singular + " · " + item.due.fmt("HH:mm"))
            .setCategory(if (kind == AlertSoundKind.ALARM) Notification.CATEGORY_ALARM else Notification.CATEGORY_REMINDER)
            .setContentIntent(show)
            .setFullScreenIntent(show, true).setOngoing(true).build()
        try { notifications.notify(item.id, 1, notification) } catch (_: SecurityException) {}
    }
}

class Alerts : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Planner.RING -> if (intent.data?.lastPathSegment == null) return
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> Unit
            else -> return
        }
        val agenda = Agenda(context)
        val id = intent.data?.lastPathSegment
        for (item in agenda.entries()) {
            if (item.due == 0L || (id != null && item.id != id)) continue
            if (item.due > now()) agenda.schedule(item)
            else if (!MainActivity.visible) agenda.notify(item)
        }
    }
}
