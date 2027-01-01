package br.com.lume.agent

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** Something an agent does by itself: at [minute] of the day, on the chosen [days] or once, on [date]. */
data class Habit(val agent: String, val request: String, val minute: Int, val days: Set<DayOfWeek> = emptySet(), val date: LocalDate? = null, val on: Boolean = true,
                 /** Whether it may create and change things in Lume, or only tell. */
                 val act: Boolean = false, val aloud: Boolean = false, val id: String = UUID.randomUUID().toString(),
                 val last: Long = 0, val job: String = "") {
    val time: String get() = "%02d:%02d".format(minute / 60, minute % 60)

    fun next(after: ZonedDateTime): ZonedDateTime? {
        if (!on) return null
        val clock = LocalTime.of(minute / 60, minute % 60)
        if (days.isEmpty()) return date?.atTime(clock)?.atZone(after.zone)?.takeIf { it.isAfter(after) }
        return (0L..7L).map { after.toLocalDate().plusDays(it).atTime(clock).atZone(after.zone) }.firstOrNull { it.dayOfWeek in days && it.isAfter(after) }
    }
    /** "Todos os dias", "Dias úteis", "Seg, qua e sex", "Uma vez, amanhã". */
    fun rhythm(today: LocalDate = LocalDate.now()): String {
        val work = DayOfWeek.entries.take(5).toSet()
        return when {
            days.size == 7 -> "Todos os dias"
            days == work -> "Dias úteis"
            days == DayOfWeek.entries.toSet() - work -> "Fins de semana"
            days.size == 1 -> if (days.single().value > 5) "Todo ${names[days.single().value - 1]}" else "Toda ${names[days.single().value - 1]}"
            days.isNotEmpty() -> days.sorted().map { it.short }.let { it.dropLast(1).joinToString(", ") + " e " + it.last() }.replaceFirstChar { it.uppercase() }
            date == null -> "Uma vez"
            else -> "Uma vez, " + when (date) { today -> "hoje"; today.plusDays(1) -> "amanhã"; else -> date.format(DateTimeFormatter.ofPattern("d 'de' MMMM", br)) }
        }
    }

    fun json(): JSONObject = JSONObject().put("agent", agent).put("request", request).put("minute", minute).put("days", JSONArray(days.sorted().map { it.value }))
        .put("date", date?.toString().orEmpty()).put("on", on).put("act", act).put("aloud", aloud).put("id", id).put("last", last).put("job", job)
    companion object {
        private val names = listOf("segunda", "terça", "quarta", "quinta", "sexta", "sábado", "domingo")
        fun from(o: JSONObject) = Habit(o.getString("agent"), o.getString("request"), o.getInt("minute").coerceIn(0, 1439),
            o.optJSONArray("days").let { all -> (0 until (all?.length() ?: 0)).map { DayOfWeek.of(all!!.getInt(it)) }.toSet() },
            o.optString("date").takeIf { it.isNotEmpty() }?.let(LocalDate::parse), o.optBoolean("on", true), o.optBoolean("act"), o.optBoolean("aloud"), o.getString("id"), o.optLong("last"), o.optString("job"))
    }
}
/** "seg", "ter", "sáb". */
val DayOfWeek.short get() = if (this == DayOfWeek.SATURDAY) "sáb" else weekdays[value - 1]
/** The next day this time comes, for a routine that runs once. */
fun comingDay(minute: Int, now: ZonedDateTime = ZonedDateTime.now()): LocalDate =
    now.toLocalDate().let { if (minute > now.hour * 60 + now.minute) it else it.plusDays(1) }

/** Something the agents know about the person or the home. */
data class Fact(val text: String, val at: Long, val id: String = UUID.randomUUID().toString().take(6))

private fun <T> SharedPreferences.list(key: String, read: (JSONObject) -> T): List<T> =
    runCatching { JSONArray(getString(key, "[]")).objects { it } }.getOrDefault(emptyList()).mapNotNull { runCatching { read(it) }.getOrNull() }
private fun SharedPreferences.keep(key: String, all: List<JSONObject>) { edit().putString(key, JSONArray().apply { all.forEach { put(it) } }.toString()).commit() }

class Memory(private val prefs: SharedPreferences) {
    @Synchronized fun all(): List<Fact> = prefs.list("facts") { Fact(it.getString("text"), it.getLong("at"), it.getString("id")) }
    private fun keep(all: List<Fact>) = prefs.keep("facts", all.map { JSONObject().put("text", it.text).put("at", it.at).put("id", it.id) })
    /** Returns null when there is no more room. */
    @Synchronized fun add(text: String, id: String = Fact("", 0).id): Fact? {
        val clean = text.replace(Regex("\\s+"), " ").trim().take(180)
        val old = all()
        old.firstOrNull { it.id == id || it.text.equals(clean, ignoreCase = true) }?.let { return it }
        return if (old.size >= MOST) null else Fact(clean, System.currentTimeMillis(), id).also { keep(old + it) }
    }
    @Synchronized fun put(fact: Fact) = keep(all().map { if (it.id == fact.id) fact else it })
    @Synchronized fun remove(id: String): Fact? { val old = all(); keep(old.filterNot { it.id == id }); return old.firstOrNull { it.id == id } }
    @Synchronized fun clear() = keep(emptyList())
    companion object { const val MOST = 60 }
}

/** The routines and the alarms of Android that start them, even with Lume closed. */
class Habits(private val app: Context, private val prefs: SharedPreferences) {
    @Synchronized fun all(): List<Habit> = prefs.list("habits", Habit::from).sortedBy { it.minute }
    fun get(id: String) = all().firstOrNull { it.id == id }
    @Synchronized fun put(habit: Habit) {
        prefs.keep("habits", (all().filterNot { it.id == habit.id } + habit).map { it.json() })
        schedule(habit)
    }
    @Synchronized fun remove(id: String) {
        prefs.keep("habits", all().filterNot { it.id == id }.map { it.json() })
        ring(id, 0, PendingIntent.FLAG_NO_CREATE)?.let { app.getSystemService(AlarmManager::class.java).cancel(it); it.cancel() }
    }
    fun restore() = all().forEach(::schedule)

    private fun ring(id: String, at: Long, flag: Int): PendingIntent? = PendingIntent.getBroadcast(app, 0,
        Intent(Bell.RING, Uri.parse("habit:$id"), app, Bell::class.java).putExtra(Bell.DUE, at), PendingIntent.FLAG_IMMUTABLE or flag)
    private fun schedule(habit: Habit) {
        val alarms = app.getSystemService(AlarmManager::class.java)
        ring(habit.id, 0, PendingIntent.FLAG_NO_CREATE)?.let { alarms.cancel(it); it.cancel() }
        val at = habit.next(ZonedDateTime.now())?.toInstant()?.toEpochMilli() ?: return
        val ring = ring(habit.id, at, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
        if (!exact || runCatching { alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring) }.isFailure) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring)
    }
    companion object { const val MOST = 20 }
}

/** The time of a routine came, or the device started or changed its clock. */
class Bell : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Office.open(context)
        when (intent.action) {
            RING -> {
                val due = intent.getLongExtra(DUE, 0)
                val habit = Office.habits.get(intent.data?.schemeSpecificPart.orEmpty())?.takeIf { it.on } ?: return
                val now = System.currentTimeMillis()
                // Off during the hour, the device does not do at night what was for the morning.
                val fits = now - due in -1000L..1_800_000L && habit.next(Instant.ofEpochMilli(due - 1).atZone(ZoneId.systemDefault()))?.toInstant()?.toEpochMilli() == due
                if (fits) Office.run(habit) else Office.habits.put(habit)
            }
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> Office.habits.restore()
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                Office.habits.restore()
                if (Office.pending() != null) runCatching { Office.wake() }
            }
        }
    }
    companion object {
        const val RING = "br.com.lume.agent.RING"
        const val DUE = "due"
    }
}
