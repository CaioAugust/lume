package br.com.lume

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

data class Forecast(val city: String, val current: Int, val feels: Int?, val code: Int, val night: Boolean,
                    val hours: List<Hour>, val source: String = "Open-Meteo", val at: Long = now(), val humidity: Int = 0, val windKmh: Int = 0,
                    val days: List<Day> = emptyList())
data class Hour(val time: String, val temp: Int, val code: Int, val night: Boolean)
/** One day of the forecast, [date] as yyyy-MM-dd in the city's time zone. */
data class Day(val date: String, val low: Int, val high: Int, val code: Int)

class WeatherStore(private val prefs: SharedPreferences) {
    fun read(city: String): Forecast? = runCatching {
        val saved = JSONObject(prefs.getString("forecast", "").orEmpty())
        val at = saved.getLong("at")
        if (saved.getString("query") != city || now()-at !in 0..10800000L) return null
        val hours = saved.getJSONArray("hours")
        val days = saved.optJSONArray("days") ?: JSONArray()
        Forecast(saved.getString("city"), saved.getInt("temp"), if (saved.has("feels")) saved.getInt("feels") else null,
            saved.getInt("code"), saved.getBoolean("night"), List(hours.length()) {
                val h = hours.getJSONArray(it)
                Hour(h.getString(0), h.getInt(1), h.getInt(2), h.getBoolean(3))
            }, saved.getString("source"), at, saved.optInt("humidity"), saved.optInt("wind"), List(days.length()) {
                val d = days.getJSONArray(it)
                Day(d.getString(0), d.getInt(1), d.getInt(2), d.getInt(3))
            })
    }.getOrNull()

    fun save(city: String, f: Forecast) {
        val hours = JSONArray()
        f.hours.forEach { hours.put(JSONArray().put(it.time).put(it.temp).put(it.code).put(it.night)) }
        val days = JSONArray()
        f.days.forEach { days.put(JSONArray().put(it.date).put(it.low).put(it.high).put(it.code)) }
        val json = JSONObject().put("query", city).put("city", f.city).put("temp", f.current)
            .put("feels", f.feels).put("night", f.night).put("code", f.code).put("source", f.source)
            .put("hours", hours).put("at", f.at).put("humidity", f.humidity).put("wind", f.windKmh).put("days", days)
        prefs.edit().putString("forecast", json.toString()).apply()
    }

    private fun place(city: String): JSONObject {
        // Where the device says it is, when the city follows it.
        if (prefs.getBoolean("cityAuto", false))
            runCatching { JSONObject(prefs.getString("here", "").orEmpty()) }.getOrNull()?.takeIf { it.getString("name") == city }?.let { return it }
        if (city.simple() == "sao paulo") return JSONObject().put("latitude", -23.5505).put("longitude", -46.6333)
            .put("name", "São Paulo").put("country_code", "BR").put("timezone", "America/Sao_Paulo")
        if (prefs.getString("geoQuery", "") == city)
            runCatching { return JSONObject(prefs.getString("geo", "").orEmpty()) }
        val name = URLEncoder.encode(city, "UTF-8")
        val place = request("https://geocoding-api.open-meteo.com/v1/search?name=$name&count=1&language=pt", timeout = 4000)
            .optJSONArray("results")?.optJSONObject(0) ?: throw ServiceError("Cidade não encontrada. Tente outro nome.")
        prefs.edit().putString("geoQuery", city).putString("geo", place.toString()).apply()
        return place
    }

    fun tomorrow(city: String): Pair<String,String> {
        val location = place(city)
        val lat = location.getDouble("latitude")
        val lon = location.getDouble("longitude")
        val name = location.getString("name")
        val response = request("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=2", timeout = 4500)
        val daily = response.getJSONObject("daily")
        val low = daily.getJSONArray("temperature_2m_min").getDouble(1).roundToInt()
        val high = daily.getJSONArray("temperature_2m_max").getDouble(1).roundToInt()
        val summary = condition(daily.getJSONArray("weather_code").getInt(1)).lowercase(pt)
        return "Amanhã em $name" to "Amanhã em $name, $summary, entre $low e $high graus."
    }

    fun load(city: String): Forecast {
        val p = place(city)
        val lat = "%.4f".format(java.util.Locale.ROOT, p.getDouble("latitude"))
        val lon = "%.4f".format(java.util.Locale.ROOT, p.getDouble("longitude"))
        val name = listOf(p.getString("name"), p.optString("country_code")).filter { it.isNotBlank() }.joinToString(" · ")
        val zone = ZoneId.of(p.optString("timezone", ZoneId.systemDefault().id))
        val cacheKey = "met:$lat,$lon"
        if (now() >= prefs.getLong(cacheKey, 0)) {
            runCatching {
                val data = request("https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=$lat&lon=$lon",
                    timeout = 3500, onExpiry = { expires ->
                        prefs.edit().putLong(cacheKey, maxOf(expires, now() + 900000)).apply()
                    })
                return metForecast(data, name, zone, now())
            }
        }
        val vars = "temperature_2m,weather_code,is_day"
        val data = request("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=$vars,apparent_temperature,wind_speed_10m,relative_humidity_2m&hourly=$vars" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=7", timeout = 4500)
        val c = data.getJSONObject("current")
        val h = data.getJSONObject("hourly")
        val times = h.getJSONArray("time")
        val start = (0 until times.length()).first { times.getString(it) > c.getString("time") }
        val hours = List(6) {
            val i = it + start
            Hour(times.getString(i).substring(11, 13) + "h", h.getJSONArray("temperature_2m").getDouble(i).roundToInt(),
                h.getJSONArray("weather_code").getInt(i), h.getJSONArray("is_day").getInt(i) == 0)
        }
        val d = data.getJSONObject("daily")
        val days = List(d.getJSONArray("time").length()) {
            Day(d.getJSONArray("time").getString(it), d.getJSONArray("temperature_2m_min").getDouble(it).roundToInt(),
                d.getJSONArray("temperature_2m_max").getDouble(it).roundToInt(), d.getJSONArray("weather_code").getInt(it))
        }
        return Forecast(name, c.getDouble("temperature_2m").roundToInt(), c.getDouble("apparent_temperature").roundToInt(),
            c.getInt("weather_code"), c.getInt("is_day") == 0, hours, humidity = c.optDouble("relative_humidity_2m", 0.0).roundToInt(),
            windKmh = c.optDouble("wind_speed_10m", 0.0).roundToInt(), days = days)
    }
}

fun metForecast(json: JSONObject, name: String, zone: ZoneId, time: Long): Forecast {
    val series = json.getJSONObject("properties").getJSONArray("timeseries")
    val formatter = DateTimeFormatter.ofPattern("HH'h'").withZone(zone)
    fun instant(i: Int) = Instant.parse(series.getJSONObject(i).getString("time"))
    fun data(i: Int) = series.getJSONObject(i).getJSONObject("data")
    fun details(i: Int) = data(i).getJSONObject("instant").getJSONObject("details")
    val start = (0 until series.length()).first { instant(it).toEpochMilli() > time }.minus(1).coerceAtLeast(0)
    fun hour(i: Int): Hour {
        val symbol = data(i).getJSONObject("next_1_hours").getJSONObject("summary").getString("symbol_code")
        return Hour(formatter.format(instant(i)), details(i).getDouble("air_temperature").roundToInt(), metCode(symbol), symbol.endsWith("_night"))
    }
    val current = hour(start)
    return Forecast(name, current.temp, null, current.code, current.night, List(6) { hour(start+1+it) },
        "MET Norway", time, details(start).getDouble("relative_humidity").roundToInt(),
        (details(start).optDouble("wind_speed", 0.0)*3.6).roundToInt(), metDays(series, zone, start))
}

private fun metCode(symbol: String) = when {
    "thunder" in symbol -> 95
    "snow" in symbol || "sleet" in symbol -> 71
    "rain" in symbol -> 61
    "fog" in symbol -> 45
    "clearsky" in symbol -> 0
    "fair" in symbol -> 1
    "partlycloudy" in symbol -> 2
    else -> 3
}

/** Up to seven days from MET Norway's series: the lowest and highest hour, and the sky around midday. */
private fun metDays(series: JSONArray, zone: ZoneId, start: Int): List<Day> {
    class Acc(var low: Double, var high: Double, var code: Int, var noon: Long)
    val days = linkedMapOf<String, Acc>()
    for (i in start until series.length()) {
        val entry = series.getJSONObject(i)
        val at = Instant.parse(entry.getString("time")).atZone(zone)
        val temp = entry.getJSONObject("data").getJSONObject("instant").getJSONObject("details").optDouble("air_temperature", Double.NaN)
        if (temp.isNaN()) continue
        val date = at.toLocalDate().toString()
        if (date !in days && days.size == 7) break
        val acc = days.getOrPut(date) { Acc(temp, temp, -1, Long.MAX_VALUE) }
        acc.low = minOf(acc.low, temp); acc.high = maxOf(acc.high, temp)
        val data = entry.getJSONObject("data")
        val summary = listOf("next_6_hours", "next_1_hours", "next_12_hours").firstNotNullOfOrNull {
            data.optJSONObject(it)?.optJSONObject("summary")?.optString("symbol_code")?.takeIf { s -> s.isNotBlank() }
        }
        val distance = kotlin.math.abs(at.hour * 60L + at.minute - 12 * 60L)
        if (summary != null && distance < acc.noon) { acc.code = metCode(summary); acc.noon = distance }
    }
    return days.filterValues { it.code >= 0 }.map { (date, a) -> Day(date, a.low.roundToInt(), a.high.roundToInt(), a.code) }
}

data class WeatherQuery(val place: String?, val tomorrow: Boolean)
private val localForecast = Regex("""(?:(?:qual(?: e| esta| vai ser)?|como (?:esta|ta|e|estara|vai estar|fica|vai ficar)|(?:me )?(?:diga|diz|fala|fale|conta|conte|mostra|mostre)|veja|ver|quero saber|quero ver|sera que|se) )?(?:o |a )?(?:clima|tempo|previsao(?: do tempo)?|temperatura(?: atual)?|vai chover|esta chovendo|ta chovendo|quantos graus (?:esta|ta|faz|estao fazendo|esta fazendo|vai fazer))(?: (?:de |para |pra )?(?:agora|hoje|amanha|aqui|la fora|ai fora|neste momento|nesse momento|no momento|na minha cidade))*(?: (?:em|no|na) ([a-z][a-z -]{1,49}?))?(?: (?:hoje|agora|amanha|aqui))*""")
fun localWeather(s: String): WeatherQuery? {
    val match = localForecast.matchEntire(s) ?: return null
    val place = match.groups[1]?.value?.takeUnless { it == "minha cidade" }
    return WeatherQuery(place, "amanha" in s)
}

fun condition(code: Int) = when (code) {
    0 -> "Céu limpo"
    1, 2 -> "Parcialmente nublado"
    3 -> "Nublado"
    45, 48 -> "Neblina"
    in 51..57 -> "Garoa"
    in 71..77, 85, 86 -> "Neve"
    in 95..99 -> "Trovoadas"
    else -> "Chuva"
}

enum class Sky(val act: Act) {
    RAIN(Act.RAIN), STORM(Act.STORM), SUN(Act.SUN), HEAT(Act.HEAT), WIND(Act.WIND),
    SNOW(Act.SNOW), MOON(Act.MOON), CLOUD(Act.CLOUD), MIST(Act.MIST)
}

fun Forecast.sky() = when {
    code in 71..77 || code in 85..86 -> Sky.SNOW
    code >= 95 -> Sky.STORM
    code in 51..82 -> Sky.RAIN
    windKmh >= 23 -> Sky.WIND
    code == 45 || code == 48 -> Sky.MIST
    night && code <= 2 -> Sky.MOON
    code <= 1 && current >= 27 -> Sky.HEAT
    code <= 1 -> Sky.SUN
    else -> Sky.CLOUD
}
