package br.com.lume

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

enum class RoutineTrigger(val title: String) { TIME("Horário"), BOOT("Ao ligar o Lume Device") }

enum class RoutineWeather(val title: String) {
    ANY("Qualquer clima"), RAIN("Se estiver chovendo"), CLEAR("Se o céu estiver limpo"), HOT("Se estiver 30 °C ou mais");

    fun matches(code: Int, temperature: Int) = when (this) {
        ANY -> true
        RAIN -> code in 51..67 || code in 80..82 || code in 95..99
        CLEAR -> code == 0 || code == 1
        HOT -> temperature >= 30
    }
}

enum class RoutineAction(val title: String, val needsText: Boolean = false) {
    SAY("Falar mensagem", true), WEATHER("Falar o clima"), NEWS("Ler manchetes"), SEARCH("Pesquisar e responder", true),
    SHOW("Mostrar mensagem", true)
}

data class RoutineStep(val action: RoutineAction, val text: String = "") {
    init { require(if (action.needsText) text.isNotBlank() && text.length <= ROUTINE_TEXT_LIMIT else text.isEmpty()) }

    fun json() = JSONObject().put("action", action.name).put("text", text)
}

const val ROUTINE_TEXT_LIMIT = 180
const val ROUTINE_STEP_LIMIT = 5
const val EVERY_DAY = 127
val routineDays = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")
fun dayFlag(day: DayOfWeek) = 1 shl (day.value - 1)

data class Routine(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Bom dia",
    val trigger: RoutineTrigger = RoutineTrigger.TIME,
    val minute: Int = 7 * 60,
    val days: Int = EVERY_DAY,
    val weather: RoutineWeather = RoutineWeather.ANY,
    val enabled: Boolean = true,
    val steps: List<RoutineStep> = listOf(RoutineStep(RoutineAction.SAY, "Bom dia!"))
) {
    init {
        require(id.length == 36 && runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false))
        require(title.isNotBlank() && title.length <= 55 && minute in 0..1439 && days in 1..EVERY_DAY)
        require(steps.size in 1..ROUTINE_STEP_LIMIT)
    }

    fun timeLabel() = String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)
    fun daysLabel() = when (days) {
        EVERY_DAY -> "Todos os dias"
        31 -> "Segunda a sexta"
        96 -> "Fim de semana"
        else -> routineDays.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(", ")
    }
    fun triggerLabel() = if (trigger == RoutineTrigger.TIME) "Às ${timeLabel()}" else trigger.title
    fun allows(day: DayOfWeek) = days and dayFlag(day) != 0

    fun next(after: Instant, zone: ZoneId): Instant? {
        if (!enabled || trigger != RoutineTrigger.TIME) return null
        val today = after.atZone(zone).toLocalDate()
        for (offset in 0L..7L) {
            val date = today.plusDays(offset)
            if (!allows(date.dayOfWeek)) continue
            val candidate = date.atTime(minute / 60, minute % 60).atZone(zone).toInstant()
            if (candidate.isAfter(after)) return candidate
        }
        return null
    }

    fun json() = JSONObject().put("id", id).put("title", title).put("trigger", trigger.name)
        .put("minute", minute).put("days", days).put("weather", weather.name).put("enabled", enabled)
        .put("steps", JSONArray(steps.map(RoutineStep::json)))

    companion object {
        fun parse(row: JSONObject): Routine {
            val steps = row.getJSONArray("steps")
            require(steps.length() in 1..ROUTINE_STEP_LIMIT)
            return Routine(row.getString("id"), row.getString("title").trim(), RoutineTrigger.valueOf(row.getString("trigger")),
                row.getInt("minute"), row.getInt("days"), RoutineWeather.valueOf(row.getString("weather")), row.getBoolean("enabled"),
                List(steps.length()) { index ->
                    val step = steps.getJSONObject(index)
                    RoutineStep(RoutineAction.valueOf(step.getString("action")), step.optString("text").trim())
                })
        }
    }
}
