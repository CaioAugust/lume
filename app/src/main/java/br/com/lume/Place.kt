package br.com.lume

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import org.json.JSONObject
import java.util.TimeZone
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val PLACE_ACCESS = 16
internal val placePermissions = arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

/** Whether the city follows the device. It does until the person types one. */
val MainActivity.followsPlace get() = prefs.getBoolean("cityAuto", !prefs.contains("city"))
val MainActivity.canPlace get() = placePermissions.any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

/** What in this device can tell where it is. Some, like smart displays, have nothing. */
internal fun MainActivity.placeSources(): List<String> {
    val known = getSystemService(LocationManager::class.java).allProviders
    return listOfNotNull(if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null,
        LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter { it in known }
}

/** The permission is asked once by the Lume; after that, only in Ajustes. */
fun MainActivity.shouldAskPlace() = followsPlace && !canPlace && !prefs.getBoolean("placeAsked", false) && placeSources().isNotEmpty()

fun MainActivity.askPlace() {
    prefs.edit().putBoolean("placeAsked", true).apply()
    requestPermissions(placePermissions, PLACE_ACCESS)
}

/** In Ajustes: follow the device, or keep the city it has now. */
fun MainActivity.followPlace(on: Boolean) {
    prefs.edit().putString("city", city()).putBoolean("cityAuto", on).apply()
    if (on) if (canPlace) findPlace(asked = true) else askPlace()
}

/** Looks for where the device is, at most every half hour. [asked]: the person is waiting, so a failure is told. */
@SuppressLint("MissingPermission")
fun MainActivity.findPlace(asked: Boolean = false) {
    if (!followsPlace || !canPlace || !asked && now() - prefs.getLong("placeAt", 0) in 0..1_799_999L) return
    fun failed(why: String) { if (asked && !isDestroyed) toast(why) }
    val manager = getSystemService(LocationManager::class.java)
    val exact = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val sources = placeSources().filter { exact || it != LocationManager.GPS_PROVIDER }
    if (sources.isEmpty()) return failed("Este aparelho não informa onde está. Escolha a cidade em Ajustes.")
    if (!manager.isLocationEnabled) return failed("Ligue a localização nas configurações do Android.")
    prefs.edit().putLong("placeAt", now()).apply()
    sources.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        ?.takeIf { now() - it.time < 1_800_000L }?.let { return placed(it) }
    val stop = CancellationSignal()
    var waiting = sources.size
    for (source in sources) {
        val answer = { spot: Location? ->
            waiting--
            if (!stop.isCanceled) {
                if (spot != null) { stop.cancel(); placed(spot) }
                else if (waiting == 0) failed("Não consegui achar sua cidade. Escolha em Ajustes › Aparelho.")
            }
        }
        runCatching { manager.getCurrentLocation(source, stop, mainExecutor) { answer(it) } }.onFailure { answer(null) }
    }
}

/** Keeps the place to about one kilometre: enough for the weather, and all that leaves the device. */
private fun MainActivity.placed(spot: Location) {
    val lat = (spot.latitude * 100).roundToInt() / 100.0
    val lon = (spot.longitude * 100).roundToInt() / 100.0
    val before = runCatching { JSONObject(prefs.getString("here", "").orEmpty()) }.getOrNull()
    thread(name = "lume-lugar") {
        @Suppress("DEPRECATION")
        val address = runCatching { if (Geocoder.isPresent()) Geocoder(this, pt).getFromLocation(lat, lon, 1)?.firstOrNull() else null }.getOrNull()
        // In Brazil the municipality often comes only as the sub-area.
        val found = address?.run { locality ?: subAdminArea ?: adminArea }?.take(55)
        val near = before != null && abs(before.optDouble("latitude") - lat) < .05 && abs(before.optDouble("longitude") - lon) < .05
        val name = found ?: if (near) before!!.getString("name") else "Sua região"
        val here = JSONObject().put("latitude", lat).put("longitude", lon).put("name", name)
            .put("country_code", address?.countryCode ?: if (near) before!!.optString("country_code") else "")
            .put("timezone", TimeZone.getDefault().id)
        runOnUiThread {
            if (isDestroyed || !followsPlace) return@runOnUiThread
            val same = before?.toString() == here.toString() && city() == name
            prefs.edit().putString("here", here.toString()).putString("city", name).putBoolean("cityAuto", true).apply()
            if (!same) {
                prefs.edit().remove("forecast").apply()
                newCity()
            }
        }
    }
}
