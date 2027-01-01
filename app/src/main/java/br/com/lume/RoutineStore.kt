package br.com.lume

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

internal class RoutineStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("routines", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun all(): List<Routine> {
        val list = JSONArray(prefs.getString("list", "[]"))
        return (0 until list.length()).mapNotNull { runCatching { Routine.parse(list.getJSONObject(it)) }.getOrNull() }
    }

    fun result(id: String) = prefs.getString("result:$id", "").orEmpty()

    fun snapshot() = JSONArray(all().map {
        val next = it.next(Instant.now(), ZoneId.systemDefault())
        it.json().put("last", result(it.id)).put("next", next?.toEpochMilli() ?: 0L)
    })

    fun save(rule: Routine) {
        val rules = all()
        require(rules.size < 30 || rules.any { it.id == rule.id })
        val updated = if (rules.any { it.id == rule.id }) rules.map { if (it.id == rule.id) rule else it } else rules + rule
        persist(updated)
        reschedule(rule)
    }

    fun remove(id: String) {
        val rules = all()
        require(rules.any { it.id == id })
        persist(rules.filterNot { it.id == id })
        cancel(id)
        prefs.edit().remove("result:$id").apply()
    }

    fun record(id: String, message: String) {
        if (all().none { it.id == id }) return
        prefs.edit().putString("result:$id", now().fmt("dd/MM HH:mm") + " · " + message).apply()
        MainActivity.current?.let { if (it.page == Page.ROUTINES && !it.formOpen) it.show(Page.ROUTINES) }
    }

    private fun persist(rules: List<Routine>) {
        check(prefs.edit().putString("list", JSONArray(rules.map(Routine::json)).toString()).commit())
    }

    private fun intent(id: String) = Intent(context, RoutineAlarm::class.java)
        .setAction(RoutineAlarm.RUN).setData(Uri.Builder().scheme("lume").authority("routine").appendPath(id).build())

    private fun cancel(id: String) {
        val operation = PendingIntent.getBroadcast(context, 0, intent(id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
        operation?.let { alarms.cancel(it); it.cancel() }
    }

    private fun schedule(id: String, at: Long) {
        val operation = PendingIntent.getBroadcast(context, 0, intent(id).putExtra(RoutineAlarm.DUE, at),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
                return
            } catch (_: SecurityException) { }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
    }

    fun reschedule(rule: Routine, after: Instant = Instant.now()) {
        cancel(rule.id)
        rule.next(after, ZoneId.systemDefault())?.let { schedule(rule.id, it.toEpochMilli()) }
    }

    fun restore(boot: Boolean) {
        val time = Instant.now()
        for (rule in all()) {
            if (rule.trigger == RoutineTrigger.TIME) reschedule(rule, time)
            else if (boot && rule.enabled && rule.allows(time.atZone(ZoneId.systemDefault()).dayOfWeek))
                schedule(rule.id, time.plusSeconds(45).toEpochMilli())
        }
    }

    fun execute(id: String, automatic: Boolean = false): Boolean {
        if (all().none { it.id == id }) return false
        return runCatching {
            context.startForegroundService(Intent(context, RoutineService::class.java).putExtra(RoutineService.ID, id)
                .putExtra(RoutineService.AUTOMATIC, automatic))
            true
        }.getOrElse {
            record(id, "O Android não iniciou a execução")
            false
        }
    }
}

class RoutineAlarm : BroadcastReceiver() {
    companion object {
        const val RUN = "br.com.lume.RUN_ROUTINE"
        const val DUE = "due"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val store = RoutineStore(context)
        when (intent.action) {
            RUN -> {
                val at = intent.getLongExtra(DUE, 0L)
                val rule = store.all().firstOrNull { it.id == intent.data?.lastPathSegment && it.enabled } ?: return
                val time = now()
                val planned = Instant.ofEpochMilli(at)
                val zone = ZoneId.systemDefault()
                if (rule.trigger == RoutineTrigger.TIME) store.reschedule(rule, Instant.ofEpochMilli(maxOf(at, time)))
                if (at <= 0 || time - at !in -1000L..1_800_000L) return
                val matches = when (rule.trigger) {
                    RoutineTrigger.TIME -> rule.next(planned.minusMillis(1), zone) == planned
                    RoutineTrigger.BOOT -> rule.allows(Instant.ofEpochMilli(time).atZone(zone).dayOfWeek)
                }
                if (matches) store.execute(rule.id, automatic = true)
            }
            Intent.ACTION_BOOT_COMPLETED -> store.restore(boot = true)
            Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> store.restore(boot = false)
        }
    }
}
