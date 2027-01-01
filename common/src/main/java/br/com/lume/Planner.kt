package br.com.lume

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject

/**
 * Timers, alarms, reminders and lists, kept on this device. Each app rings in its own way:
 * [receiver] gets the moment, from AlarmManager.
 */
abstract class Planner(protected val context: Context, private val receiver: Class<out BroadcastReceiver>) {
    val prefs = context.getSharedPreferences("lume", Context.MODE_PRIVATE)
    val checklists by lazy { ChecklistStore(prefs) }
    private val alarms = context.getSystemService(AlarmManager::class.java)
    protected val notifications = context.getSystemService(NotificationManager::class.java)
    val precise get() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    private var previous: String? = null
    private var cached: List<Entry> = emptyList()
    fun entries(): List<Entry> {
        val raw = prefs.getString("entries", "[]")
        if (raw == previous) return cached
        val array = JSONArray(raw)
        previous = raw
        cached = List(array.length()) {
            val o = array.getJSONObject(it)
            Entry(Kind.valueOf(o.getString("kind")), o.getString("title"), o.getLong("due"),
                o.optBoolean("done"), o.getString("id"), o.optLong("paused"), o.optBoolean("daily"), o.optLong("total"))
        }
        return cached
    }

    private fun save(items: List<Entry>) {
        val array = JSONArray()
        items.forEach {
            array.put(JSONObject().put("id", it.id).put("kind", it.kind.name).put("title", it.title)
                .put("due", it.due).put("done", it.done).put("paused", it.paused).put("daily", it.daily).put("total", it.total))
        }
        prefs.edit().putString("entries", array.toString()).apply()
    }

    fun put(entry: Entry) {
        val item = if (entry.kind == Kind.TIMER && entry.left() > entry.total) entry.copy(total = entry.left()) else entry
        val list = entries().toMutableList()
        val index = list.indexOfFirst { it.id == item.id }
        if (index < 0) list.add(item) else {
            cancel(list[index])
            list[index] = item
        }
        save(list)
        if (item.due > 0) schedule(item)
    }

    fun remove(item: Entry) {
        cancel(item)
        save(entries().filterNot { it.id == item.id })
    }

    private fun pending(item: Entry) = PendingIntent.getBroadcast(context, 0,
        Intent(context, receiver).setAction(RING).setData(Uri.parse("lume://alarm/" + item.id)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun cancel(item: Entry) {
        if (item.due == 0L) return
        alarms.cancel(pending(item))
        notifications.cancel(item.id, 1)
    }

    fun schedule(item: Entry) {
        val trigger = pending(item)
        if (precise) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.due, trigger)
                return
            } catch (_: SecurityException) { /* Permission may change between calls. */ }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.due, trigger)
    }

    fun silence(item: Entry) = notifications.cancel(item.id, 1)
    fun ringing(): Entry? {
        val soonest = entries().minByOrNull { if (it.due == 0L) Long.MAX_VALUE else it.due }
        return soonest?.takeIf { it.due in 1..now() }
    }

    companion object { const val RING = "br.com.lume.RING" }
}

fun description(item: Entry) = when (item.kind) {
    Kind.TASK -> "Tarefa · " + item.title
    Kind.SHOP -> "Compras · " + item.title
    Kind.TIMER -> "Timer · " + duration(item.due - now())
    else -> item.title + " · " + item.due.day() + " às " + item.due.fmt("HH:mm")
}
// The same mutations run with the screen on or off. No network calls here.
fun Planner.execute(request: Request): String? {
    return when (request.target) {
        Target.CREATE -> {
            val item = requireNotNull(request.item)
            put(item)
            "Salvei. " + description(item)
        }
        Target.TIME -> "Agora são " + now().fmt("HH:mm") + "."
        Target.DATE -> "Hoje é " + now().fmt("EEEE, d 'de' MMMM") + "."
        Target.START, Target.PAUSE, Target.RESET -> {
            val started = prefs.getLong("started", 0)
            val time = SystemClock.elapsedRealtime()
            when {
                request.target == Target.START && started == 0L -> prefs.edit().putLong("started", time).apply()
                request.target == Target.PAUSE && started != 0L -> prefs.edit().putLong("started", 0)
                    .putLong("elapsed", prefs.getLong("elapsed", 0) + (time-started).coerceAtLeast(0)).apply()
                request.target == Target.RESET -> prefs.edit().remove("started").remove("elapsed").apply()
            }
            when (request.target) {
                Target.START -> "Cronômetro em andamento."
                Target.PAUSE -> "Cronômetro pausado."
                else -> "Cronômetro zerado."
            }
        }
        Target.PAUSE_TIMER, Target.RESUME_TIMER -> {
            val pause = request.target == Target.PAUSE_TIMER
            val item = entries().singleOrNull { it.kind == Kind.TIMER && (it.paused == 0L) == pause }
            if (item != null) put(if (pause) item.copy(due = 0, paused = (item.due - now()).coerceAtLeast(1))
                else item.copy(due = now() + item.paused, paused = 0))
            if (item == null) "Confira seus timers no Lume."
            else if (pause) "Timer pausado." else "Timer retomado."
        }
        Target.CHECKLIST -> checklists.execute(requireNotNull(request.checklist)).message
        Target.HELP -> request.prompt
        else -> null
    }
}
