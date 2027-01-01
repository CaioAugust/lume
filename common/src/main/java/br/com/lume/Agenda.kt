package br.com.lume

import java.text.Normalizer
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

val pt = Locale.forLanguageTag("pt-BR")
fun now() = System.currentTimeMillis()
fun Long.local() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault())
fun Long.fmt(pattern: String) = local().format(DateTimeFormatter.ofPattern(pattern, pt))
fun Long.day(): String = when (local().toLocalDate()) {
    LocalDate.now() -> "Hoje"
    LocalDate.now().plusDays(1) -> "Amanhã"
    else -> fmt("dd/MM")
}
fun duration(ms: Long): String {
    val sec = (ms.coerceAtLeast(0) + 999) / 1000
    return "%02d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60)
}

enum class Kind(val title: String, val singular: String) {
    TASK("Tarefas", "Tarefa"), SHOP("Compras", "Item"),
    TIMER("Timers", "Timer"), ALARM("Alarmes", "Alarme"), REMINDER("Lembretes", "Lembrete")
}
/** [total]: how long a timer was set for, so its ring can show the share that is left. */
data class Entry(val kind: Kind, val title: String, val due: Long = 0, val done: Boolean = false,
                 val id: String = java.util.UUID.randomUUID().toString(), val paused: Long = 0, val daily: Boolean = false,
                 val total: Long = 0)
/** What a timer has left, running or paused. */
fun Entry.left(at: Long = now()) = if (paused > 0) paused else (due - at).coerceAtLeast(0)

fun nextTime(hour: Int, minute: Int, tomorrow: Boolean, base: ZonedDateTime = ZonedDateTime.now()): Long {
    val candidate = base.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
    return (if (tomorrow || !candidate.isAfter(base)) candidate.plusDays(1) else candidate).toInstant().toEpochMilli()
}

fun Entry.nextDay(base: ZonedDateTime = ZonedDateTime.now()): Entry {
    val original = Instant.ofEpochMilli(due).atZone(base.zone)
    val today = base.withHour(original.hour).withMinute(original.minute).withSecond(0).withNano(0)
    val next = if (today.isAfter(base)) today else today.plusDays(1)
    return copy(due = next.toInstant().toEpochMilli())
}

fun String.simple() = Normalizer.normalize(lowercase(pt), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "").trim().trimEnd('.', '?', '!')

