package br.com.lume

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Executors

internal data class TuyaDevice(val id: String, val name: String, val deviceId: String, val switchCode: String?) {
    fun json() = JSONObject().put("id", id).put("name", name).put("deviceId", deviceId).put("switchCode", switchCode)

    companion object {
        fun fromJson(item: JSONObject) = TuyaDevice(item.getString("id"), item.getString("name"), item.getString("deviceId"),
            item.optString("switchCode", "").ifBlank { null })
    }
}

internal class TuyaStore(context: Context) {
    private val prefs = context.getSharedPreferences("lume_tuya", Context.MODE_PRIVATE)
    private val vault = Vault(prefs, "lume_tuya")
    val connection get() = prefs.getString("cloudProject", null)
    val connected get() = connection != null

    fun project(ciphertext: String): TuyaProject {
        val data = JSONObject(vault.decrypt(ciphertext))
        return TuyaProject(TuyaRegion.valueOf(data.getString("region")), data.getString("accessId"), data.getString("secret"))
    }

    fun connect(project: TuyaProject) {
        val data = JSONObject().put("region", project.region.name).put("accessId", project.accessId).put("secret", project.secret)
        check(prefs.edit().putString("cloudProject", vault.encrypt(data.toString())).commit())
    }

    fun disconnect() {
        check(prefs.edit().remove("cloudProject").commit())
    }

    fun devices(): List<TuyaDevice> {
        val saved = JSONArray(prefs.getString("devices", "[]"))
        return (0 until saved.length()).map { TuyaDevice.fromJson(saved.getJSONObject(it)) }
    }

    fun names() = devices().mapTo(HashSet()) { tuyaAlias(it.name) }

    fun save(device: TuyaDevice) {
        val devices = devices()
        require(devices.none { it.id != device.id && (it.deviceId == device.deviceId || tuyaAlias(it.name) == tuyaAlias(device.name)) })
        write(if (devices.any { it.id == device.id }) devices.map { if (it.id == device.id) device else it }
            else devices + device)
    }

    fun remove(id: String) = write(devices().filterNot { it.id == id })

    private fun write(devices: List<TuyaDevice>) {
        check(prefs.edit().putString("devices", JSONArray(devices.map { it.json() }).toString()).commit())
    }
}

internal data class TuyaResult(val state: Boolean? = null, val error: String? = null, val sent: Boolean = false) {
    fun summary() = error ?: when {
        sent -> "Comando enviado"
        state == true -> "Ligado"
        state == false -> "Desligado"
        else -> "Estado desconhecido"
    }
}

private class TuyaSetupException(message: String) : IOException(message)

internal fun tuyaError(error: Throwable): String = when (error) {
    is TuyaSetupException -> error.message.orEmpty()
    is TuyaApiException -> when (error.code) {
        1004 -> if (error.stage == "token")
            "Tuya 1004 ao autenticar. Em Overview → Authorization Key, confira se o Access ID e o Access Secret são do mesmo projeto e se o centro de dados está correto."
        else "Tuya 1004 ao consultar o projeto. A Tuya rejeitou a assinatura da solicitação."
        1001, 1005, 1007, 1008 -> "Confira o Access ID, o Access Secret e o centro de dados."
        1013 -> "Confira se a data e a hora do Android estão corretas."
        1106 -> "Confira a vinculação da conta e a autorização do IoT Core no portal Tuya."
        1114 -> "O projeto Tuya restringe os endereços IP que podem acessar a API."
        28841001, 28841002, 28841102 -> "Confira a assinatura do IoT Core no portal Tuya."
        2001 -> "A Tuya não encontrou esse aparelho no projeto."
        else -> "A Tuya recusou a solicitação (código ${error.code})."
    }
    is IOException -> "Não consegui acessar a Tuya. Confira a conexão com a internet."
    else -> "Não consegui ler a configuração da Tuya. Confira o projeto em Casa inteligente."
}

/** Keep requests off the voice and UI threads and serialize commands to the same device. */
internal object TuyaHome {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { task -> Thread(task, "lume-tuya") }
    private val working = mutableSetOf<String>()
    private val last = mutableMapOf<String, TuyaResult>()
    private var session: Pair<String, TuyaCloud>? = null
    private var configuring = false

    fun busy(id: String) = id in working
    fun last(id: String) = last[id]
    fun clear(id: String) { last.remove(id) }

    fun reset() {
        last.clear()
        worker.execute { session = null }
    }

    fun configure(context: Context, project: TuyaProject, accept: () -> Boolean,
                  done: (Result<List<TuyaLinked>>) -> Unit): Boolean {
        if (configuring) return false
        configuring = true
        val store = TuyaStore(context.applicationContext)
        runAsync({ result: Result<List<TuyaLinked>> ->
            configuring = false
            if (accept()) done(result.mapCatching { devices ->
                try { store.connect(project) } catch (_: Exception) {
                    throw TuyaSetupException("Não foi possível guardar as credenciais no Android.")
                }
                reset()
                devices
            })
        }) { TuyaCloud(project).devices() }
        return true
    }

    fun devices(context: Context, done: (Result<List<TuyaLinked>>) -> Unit) {
        val store = TuyaStore(context)
        runAsync(done) { cloud(store).devices() }
    }

    fun switches(context: Context, deviceId: String, done: (Result<List<TuyaSwitch>>) -> Unit) {
        val store = TuyaStore(context)
        runAsync(done) { cloud(store).switches(deviceId) }
    }

    fun request(context: Context, device: TuyaDevice, on: Boolean?, done: (TuyaResult) -> Unit) {
        if (working.size >= 4 || !working.add(device.id)) {
            done(TuyaResult(error = "Aguarde o comando em andamento."))
            return
        }
        val store = TuyaStore(context)
        val connection = store.connection
        runAsync({ result: Result<TuyaResult> ->
            working.remove(device.id)
            val reply = result.getOrElse { TuyaResult(error = tuyaError(it)) }
            if (connection == store.connection) last[device.id] = reply
            done(reply)
        }) {
            val client = cloud(store, connection)
            val code = device.switchCode ?: client.switches(device.deviceId).singleOrNull()?.code
                ?: throw TuyaSetupException("Abra o aparelho em Casa inteligente e escolha o interruptor.")
            if (on == null) TuyaResult(state = client.state(device.deviceId, code))
            else if (client.setPower(device.deviceId, code, on)) TuyaResult(sent = true)
            else TuyaResult(error = "A Tuya não confirmou o envio do comando.")
        }
    }

    fun power(context: Context, command: TuyaPower, done: (String, Boolean) -> Unit) {
        val device = TuyaStore(context).devices().firstOrNull { tuyaAlias(it.name) == command.name }
        if (device == null) {
            done("Não encontrei esse dispositivo. Use o nome salvo em Casa inteligente.", false)
            return
        }
        request(context, device, command.on) { result ->
            val message = result.error ?: if (command.on) "Enviei o comando para ligar ${device.name}."
            else "Enviei o comando para desligar ${device.name}."
            done(message, result.sent)
        }
    }

    private fun cloud(store: TuyaStore, connection: String? = store.connection): TuyaCloud {
        if (connection == null) throw TuyaSetupException("Conecte o projeto Tuya em Casa inteligente.")
        if (connection != store.connection) throw TuyaSetupException("O projeto Tuya mudou. Tente novamente.")
        session?.let { if (it.first == connection) return it.second }
        return TuyaCloud(store.project(connection)).also { session = connection to it }
    }

    private fun <T> runAsync(done: (Result<T>) -> Unit, action: () -> T) {
        worker.execute {
            val result = runCatching(action)
            main.post { done(result) }
        }
    }
}
