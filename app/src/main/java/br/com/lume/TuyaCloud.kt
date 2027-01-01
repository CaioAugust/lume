package br.com.lume

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal data class TuyaLinked(val deviceId: String, val name: String, val online: Boolean?)
internal data class TuyaSwitch(val code: String, val name: String)
internal class TuyaApiException(val code: Int, val stage: String) : IOException()

private fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }

internal fun tuyaSignature(secret: String, clientId: String, token: String?, time: String,
                           method: String, path: String, body: String): String {
    val hash = MessageDigest.getInstance("SHA-256").digest(body.toByteArray(Charsets.UTF_8)).hex()
    val message = clientId + token.orEmpty() + time + "$method\n$hash\n\n$path"
    return Mac.getInstance("HmacSHA256").apply {
        init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
    }.doFinal(message.toByteArray(Charsets.UTF_8)).hex().uppercase(Locale.ROOT)
}

internal class TuyaCloud(private val project: TuyaProject, private val http: OkHttpClient = transport) {
    private companion object {
        val transport = OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(4, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS).build()
        val switchCode = Regex("switch(?:_(?:[1-9][0-9]*|led|fan|usb)(?:_[1-9][0-9]*)?)?")
        val json = "application/json".toMediaType()
        val invalidTokens = setOf(1010, 1011, 1012, 1400)
    }

    private var token: String? = null
    private var expiresAt = 0L

    fun devices(): List<TuyaLinked> {
        val devices = linkedMapOf<String, TuyaLinked>()
        val visited = mutableSetOf<String>()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25)
        var cursor = ""
        do {
            if (System.nanoTime() >= deadline) throw IOException("Device list timed out")
            check(visited.size < 20 && visited.add(cursor))
            val query = if (cursor.isEmpty()) mapOf("size" to "50") else mapOf("size" to "50", "last_row_key" to cursor)
            val page = request("/v1.0/iot-01/associated-users/devices", query = query) as JSONObject
            for (item in page.getJSONArray("devices").objects()) {
                val id = item.optString("id")
                if (!isTuyaDeviceId(id)) continue
                val name = item.optString("name").ifBlank { "Aparelho ${id.takeLast(6)}" }.take(48)
                devices[id] = TuyaLinked(id, name, item.opt("online") as? Boolean)
            }
            if (!page.optBoolean("has_more")) break
            cursor = page.getString("last_row_key")
            check(cursor.isNotBlank())
        } while (true)
        return devices.values.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    fun switches(deviceId: String): List<TuyaSwitch> {
        val result = request(devicePath(deviceId, "functions")) as JSONObject
        return result.getJSONArray("functions").objects().mapNotNull { item ->
            val code = item.optString("code")
            if (!switchCode.matches(code) || !item.optString("type").equals("Boolean", true)) return@mapNotNull null
            TuyaSwitch(code, item.optString("name").ifBlank { code })
        }.distinctBy { it.code }
    }

    fun state(deviceId: String, code: String): Boolean? =
        (request(devicePath(deviceId, "status")) as JSONArray).objects()
            .firstOrNull { it.optString("code") == code }?.opt("value") as? Boolean

    fun setPower(deviceId: String, code: String, on: Boolean): Boolean {
        val command = JSONObject().put("code", code).put("value", on)
        val payload = JSONObject().put("commands", JSONArray().put(command)).toString()
        return request(devicePath(deviceId, "commands"), body = payload) == true
    }

    private fun devicePath(id: String, operation: String): String {
        require(isTuyaDeviceId(id))
        return "/v1.0/iot-03/devices/$id/$operation"
    }

    private fun request(path: String, query: Map<String, String> = emptyMap(), body: String? = null): Any {
        val access = accessToken()
        return try {
            exchange(path, query, body, access)
        } catch (error: TuyaApiException) {
            if (error.code !in invalidTokens) throw error
            token = null
            exchange(path, query, body, accessToken())
        }
    }

    private fun accessToken(): String {
        token?.takeIf { System.nanoTime() < expiresAt }?.let { return it }
        val grant = exchange("/v1.0/token", mapOf("grant_type" to "1")) as JSONObject
        val value = grant.getString("access_token").also { check(it.isNotBlank()) }
        val seconds = grant.getLong("expire_time").coerceIn(1, 86_400)
        expiresAt = System.nanoTime() + TimeUnit.SECONDS.toNanos((seconds - 60).coerceAtLeast(0))
        token = value
        return value
    }

    private fun exchange(path: String, query: Map<String, String>, body: String? = null, access: String? = null): Any {
        val parameters = query.toSortedMap()
        val url = "https://${project.region.host}$path".toHttpUrl().newBuilder().apply {
            parameters.forEach { (name, value) -> addQueryParameter(name, value) }
        }.build()
        // Tuya signs sorted parameters before URL encoding.
        val target = if (parameters.isEmpty()) path else path + parameters.entries.joinToString("&", "?") { (key, value) -> "$key=$value" }
        val method = if (body == null) "GET" else "POST"
        val time = System.currentTimeMillis().toString()
        val request = Request.Builder().url(url).method(method, body?.toRequestBody(json))
            .header("client_id", project.accessId).header("t", time)
            .header("sign_method", "HMAC-SHA256")
            .header("sign", tuyaSignature(project.secret, project.accessId, access, time, method, target, body.orEmpty()))
            .apply { if (access != null) header("access_token", access) }.build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val result = JSONObject(checkNotNull(response.body).string())
            if (!result.optBoolean("success")) throw TuyaApiException(result.optInt("code", -1), path.substringAfterLast('/'))
            result.get("result")
        }
    }
}

private fun JSONArray.objects() = (0 until length()).mapNotNull(::optJSONObject)
