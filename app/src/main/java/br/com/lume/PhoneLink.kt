package br.com.lume

import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.*
import java.security.*
import java.util.UUID
import java.util.concurrent.*
import javax.net.ssl.*
import kotlin.concurrent.thread
import kotlin.math.roundToInt

private const val KEY = "lume-companion-tls-v1"
private const val COMPANIONS = "companions"
private const val DEVICE = "pairedPhone"
private const val MAC = "pairedMac"
private const val TUYA_LOG = "LumeTuyaLink"

// Only while Lume is visible, including ambient mode. No network listener until explicitly enabled.
class PhoneLink(private val host: MainActivity) {
    private val prefs get() = host.prefs
    var companions = Companions.read(prefs.getString(COMPANIONS, null))
        private set(value) { field = value; prefs.edit().putString(COMPANIONS, value.save()).remove(DEVICE).remove(MAC).apply() }
    init {
        // Before this version there was one place for a phone and one for a Mac.
        val before = listOf(DEVICE to "Celular", MAC to "Mac").mapNotNull { (key, name) -> prefs.getString(key, null)?.let { it to name } }
        if (before.isNotEmpty()) companions = before.fold(companions) { all, (hash, name) -> all.with(hash, name) }
    }
    val paired get() = companions.all.isNotEmpty()
    var adding = false
        private set
    var pending = ""
        private set
    /** What the app that is asking runs on, as it says. */
    var pendingName = ""
        private set
    var fingerprint = ""
        private set
    var certificate = ""
        private set
    var ip = ""
        private set
    var failure = false
        private set
    private var denied = ""
    private var deadline = 0L
    private var tuyaSetup: JSONObject? = null
    @Volatile private var generation = 0
    @Volatile private var server: SSLServerSocket? = null
    private val pool = ThreadPoolExecutor(0, 3, 15, TimeUnit.SECONDS, SynchronousQueue())

    private fun identity(): Pair<SSLContext, String> {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(KEY)) {
            val gen = KeyPairGenerator.getInstance("EC", "AndroidKeyStore")
            gen.initialize(KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                // Conscrypt delegates the already hashed TLS transcript to NONEwithECDSA.
                .setDigests(KeyProperties.DIGEST_NONE,"SHA-256","SHA-384","SHA-512").build())
            gen.generateKeyPair()
        }
        val hash = digest(store.getCertificate(KEY).encoded)
        // Select this identity only. The Android keystore can contain other EC keys.
        val key = store.getKey(KEY,null) as PrivateKey
        val cert = store.getCertificate(KEY) as java.security.cert.X509Certificate
        val manager = object : X509ExtendedKeyManager() {
            override fun getCertificateChain(alias: String?) = if (alias == KEY) arrayOf(cert) else null
            override fun getPrivateKey(alias: String?) = if (alias == KEY) key else null
            override fun getServerAliases(type: String?, issuers: Array<out Principal>?) = if(type == "EC") arrayOf(KEY) else null
            override fun chooseEngineServerAlias(type: String?, issuers: Array<out Principal>?, engine: SSLEngine?) = getServerAliases(type,issuers)?.first()
            override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, socket: Socket?) = getServerAliases(type,issuers)?.first()
            override fun getClientAliases(type: String?, issuers: Array<out Principal>?): Array<String>? = null
            override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?): String? = null
        }
        return SSLContext.getInstance("TLS").apply { init(arrayOf(manager),null,null) } to hash
    }
    fun resume() {
        if (MainActivity.current !== host || (host.page != Page.LINK && !paired) || server != null) return
        val id = ++generation
        failure = false
        thread(name = "lume-link") {
            runCatching {
                val (tls, hash) = identity()
                val address = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                    .sortedBy { !it.name.startsWith("wlan") }.flatMap { it.inetAddresses.toList() }
                    .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress.orEmpty()
                (tls.serverSocketFactory.createServerSocket() as SSLServerSocket).use { listener ->
                    listener.reuseAddress = true
                    listener.enabledProtocols = arrayOf("TLSv1.3", "TLSv1.2")
                    listener.bind(InetSocketAddress(LUME_PORT), 4)
                    if (id != generation) return@thread
                    server = listener
                    host.runOnUiThread {
                        if (id == generation) {
                            fingerprint = hash.take(12).chunked(4).joinToString(" ")
                            certificate = hash
                            ip = address
                            if (host.page == Page.LINK) host.linkScreen()
                        }
                    }
                    while (id == generation) {
                        val client = listener.accept() as SSLSocket
                        try {
                            pool.execute {
                                runCatching { client.use { sock ->
                                    if (!sock.inetAddress.isSiteLocalAddress && !sock.inetAddress.isLoopbackAddress) return@use
                                    sock.soTimeout = 4000
                                    sock.startHandshake()
                                    val input = sock.readJson(32768)
                                    val operation = FutureTask<JSONObject> {
                                        if (id != generation || MainActivity.current !== host) JSONObject()
                                        else handle(input)
                                    }
                                    host.runOnUiThread(operation)
                                    sock.writeJson(operation.get(4, TimeUnit.SECONDS))
                                } }
                            }
                        } catch (_: RejectedExecutionException) { client.close() }
                    }
                }
            }.onFailure {
                host.runOnUiThread {
                    if (id == generation) {
                        server = null
                        failure = true
                        if (host.page == Page.LINK) host.linkScreen()
                    }
                }
            }
        }
    }

    fun pause() {
        generation++
        val previous = server
        server = null
        pending = ""
        if (previous != null) thread { runCatching { previous.close() } }
    }
    fun close() { pause(); pool.shutdownNow() }
    fun leave() {
        pending = ""
        adding = false
        if (!paired) pause()
    }
    fun addCompanion() {
        adding = true
        host.linkScreen()
    }
    fun confirm(accept: Boolean) {
        if (!accept) denied = pending
        if (accept && pending.isNotBlank() && SystemClock.elapsedRealtime() < deadline) {
            companions = companions.with(pending, pendingName)
            adding = false
        }
        pending = ""
        host.linkScreen()
    }
    fun forget(hash: String) {
        companions = companions.without(hash)
        pending = ""
        tuyaSetup = null
        host.linkScreen()
    }

    private fun handle(input: JSONObject): JSONObject {
        val token = input.optString("token")
        require(token.matches(Regex("[a-f0-9]{64}")))
        val hash = digest(token.toByteArray())
        val op = input.optString("op")
        fun status(code: String) = JSONObject().put("status",code)
        if (hash !in companions) {
            if (op == "tuyaConfigure") Log.i(TUYA_LOG, "setup denied: companion not paired")
            if (hash == denied || op != "pair" || host.page != Page.LINK || (paired && !adding) || companions.full) return status("denied")
            if (SystemClock.elapsedRealtime() >= deadline) pending = ""
            if (pending.isBlank()) {
                pending = hash
                pendingName = Companions.nameOf(input.optString("kind"), input.optString("name"))
                deadline = SystemClock.elapsedRealtime()+60000
                host.linkScreen()
            }
            return status(if (pending == hash) "confirm" else "occupied")
        }
        if (op == "catalog") return catalog().put("status", "ok")
        // This edition has no online music to share with the Companion.
        if (op.startsWith("music")) return JSONObject().put("status", "disabled")
        if (op == "tuyaConfigure" && !SMART_HOME_ENABLED) return status("disabled")
        if (op != "read" && op != "pair") {
            try {
                if (op == "tuyaConfigure") {
                    if (!configureTuya(input, hash)) {
                        Log.i(TUYA_LOG, "setup busy")
                        return status("busy")
                    }
                } else {
                    if (host.page in listOf(Page.RING,Page.TRAIN,Page.TOUR,Page.EDIT,Page.LISTEN) || host.formOpen || host.busy) return status("busy")
                    if (op == "ask") {
                        val request = input.getString("value").trim().also { require(it.length in 1..300) }
                        // Said on the phone: the answer shows and is spoken here, as if it had been said here.
                        if (host.page != Page.CHAT) host.show(Page.HOME)
                        host.ask(request)
                    } else modify(op,input)
                }
            } catch (_: Exception) {
                if (op == "tuyaConfigure") Log.i(TUYA_LOG, "setup rejected: invalid fields")
                return status("invalid")
            }
        }
        return snapshot().put("status","ok")
    }


    private fun configureTuya(input: JSONObject, companion: String): Boolean {
        val id = UUID.fromString(input.getString("id")).toString()
        if (tuyaSetup?.optString("id") == id) return true
        val project = TuyaProject(TuyaRegion.valueOf(input.getString("region")),
            input.getString("accessId"), input.getString("accessSecret"))
        val accepted = TuyaHome.configure(host, project,
            accept = { companion in companions }) { result ->
            val reply = JSONObject().put("id", id)
            result.onSuccess { devices ->
                tuyaSetup = reply.put("phase", "connected").put("count", devices.size)
                Log.i(TUYA_LOG, "setup connected: ${devices.size} devices")
                if (!host.isDestroyed && !host.formOpen && host.page in listOf(Page.SMART_HOME, Page.SMART_HOME_ACCOUNT, Page.SMART_HOME_PICK)) {
                    host.tuya.showLinked(devices)
                }
            }.onFailure { error ->
                tuyaSetup = reply.put("phase", "error").put("message", tuyaError(error))
                val reason = if (error is TuyaApiException) "Tuya API ${error.code} at ${error.stage}" else error.javaClass.simpleName
                Log.i(TUYA_LOG, "setup failed: $reason")
            }
        }
        if (accepted) {
            tuyaSetup = JSONObject().put("id", id).put("phase", "connecting")
            Log.i(TUYA_LOG, "setup received; checking Tuya")
        }
        return accepted
    }

    private fun modify(op: String, input: JSONObject) = with(host) {
        val agenda = host.agenda
        fun text() = input.getString("value").trim().also { require(it.length in 1..100) }
        when (op) {
            "set" -> {
                val key = input.getString("key")
                val value = input.getInt("value")
                val valid = when (key) {
                    "mascot" -> bots.indices
                    "eyes" -> colors.indices
                    "clockFace" -> ClockFace.entries.indices
                    "voiceId" -> voices.indices
                    "voiceFocus" -> focusLevels.indices
                    "sensitivity", "shape", "tone" -> 0..3
                    "speak", "readLocal", "smile", "blush", "body", "cloudMic" -> 0..1
                    "ambient_delay" -> 0..86400
                    "ambient_light" -> 0..40
                    else -> error("setting")
                }
                require(value in valid)
                when (key) {
                    "ambient_delay" -> require(value == 0 || value >= 5)
                    "ambient_light" -> require(value in listOf(0,5,10,20,40))
                }
                val edit = prefs.edit()
                // A brightness chosen on the phone is the one that counts.
                if (key == "ambient_light") edit.putBoolean("ambient_auto", false)
                if (key in listOf("speak","readLocal","smile","blush","body","cloudMic")) edit.putBoolean(key, value == 1)
                else if (key == "voiceId") edit.putInt("geminiVoice",value)
                else edit.putInt(key, if (key == "eyes") colors[value] else value)
                if (key == "clockFace") edit.putInt("clockGroup", ClockFace.entries[value].group.ordinal)
                edit.apply()
                if (key == "sensitivity" || key == "voiceFocus") WakeService.instance?.reloadProfile()
                if (key == "speak" && value == 0) speech.stop()
            }
            "color" -> {
                val hue = input.getInt("hue")
                val vivid = input.getInt("vivid")
                require(hue in 0..360 && vivid in 0..100)
                saveCustom(hue.toFloat(), vivid/100f)
            }
            "city" -> {
                val city = text()
                require(city.length <= 55)
                prefs.edit().putString("city",city).putBoolean("cityAuto",false).apply()
                newCity()
            }
            "task" -> agenda.put(Entry(Kind.TASK,text()))
            "shopping" -> agenda.put(Entry(Kind.SHOP,text()))
            "timer" -> {
                val duration = requireNotNull(parseDuration(text()))
                agenda.put(Entry(Kind.TIMER,"Timer",now()+duration))
            }
            "alarm" -> {
                val time = java.time.LocalTime.parse(text())
                agenda.put(Entry(Kind.ALARM,"Alarme",nextTime(time.hour,time.minute,false)))
            }
            "check" -> {
                val task = agenda.entries().single { it.id == input.getString("id") }
                require(task.kind == Kind.TASK || task.kind == Kind.SHOP)
                agenda.put(task.copy(done=input.getBoolean("done")))
            }
            "watch" -> {
                val cmd = when (text()) { "start" -> Target.START; "pause" -> Target.PAUSE; else -> error("watch") }
                agenda.execute(Request(cmd))
            }
            "routineSave" -> RoutineStore(this).save(Routine.parse(input.getJSONObject("routine")))
            "routineRemove" -> RoutineStore(this).remove(input.getString("id"))
            "routineRun" -> require(RoutineStore(this).execute(input.getString("id")))
            else -> error("operation")
        }
        if (page == Page.AMBIENT && ambientSeconds == 0) show(Page.HOME)
        else if (page !in listOf(Page.CHAT,Page.PLAYER)) show(page)
        Unit
    }
    private fun snapshot(): JSONObject = with(host) {
        val style = look()
        val state = JSONObject().put("version",packageManager.getPackageInfo(packageName, 0).versionName)
            .put("clockCount",ClockFace.entries.size).put("time",now().fmt("HH:mm"))
            .put("screen",page.name).put("wake",wakeEnabled).put("trained",true)
            .put("mascot", style.mascot)
            .put("eyes",colors.indexOf(style.color)).put("color",style.color).put("shape",style.shape)
            .put("smile",style.smile).put("blush",style.blush).put("body",style.body).put("city",city())
            .put("ambient_delay",ambientSeconds).put("ambient_light",prefs.getInt("ambient_light",20))
            .put("clockFace",clockFace.ordinal).put("geminiSpeech",true).put("readLocal",prefs.getBoolean("readLocal",false)).put("voiceId",speech.voice).put("tone",speech.tone.ordinal)
            .put("voiceFocus",prefs.getInt("voiceFocus",1))
            .put("sensitivity", prefs.getInt("sensitivity",1)).put("cloudMic",prefs.getBoolean("cloudMic",true))
            .put("speak",prefs.getBoolean("speak",true)).put("configured",vault.ready)
        if (SMART_HOME_ENABLED) {
            state.put("tuyaConnected", TuyaStore(this).connected)
            tuyaSetup?.let { state.put("tuyaSetup", it) }
        }
        customTone().let { (hue, vivid) -> state.put("hue",hue.roundToInt()).put("vivid",(vivid*100).roundToInt()) }
        weather?.let { state.put("temp",it.current) }
        player.playback?.takeIf { it.playing }?.track?.let { state.put("song",it.title).put("artist",it.artist) }
        val start = prefs.getLong("started",0)
        state.put("watch",prefs.getLong("elapsed",0) + if (start > 0) (SystemClock.elapsedRealtime()-start).coerceAtLeast(0) else 0)
            .put("running",start > 0)
        val items = JSONArray()
        agenda.entries().sortedBy { if (it.due > 0) it.due else Long.MAX_VALUE }.take(80).forEach {
            items.put(JSONObject().put("kind",it.kind.name).put("title",it.title).put("id",it.id).put("done",it.done)
                .put("when",if (it.due > 0) it.due.day()+" · "+it.due.fmt("HH:mm") else "")
                .put("left", if (it.paused > 0) it.paused else (it.due-now()).coerceAtLeast(0)).put("paused",it.paused>0))
        }
        state.put("entries",items).put("routines",RoutineStore(this).snapshot())
    }

    private fun catalog() = JSONObject()
        .put("bots", JSONArray(gallery.map { index ->
            JSONObject().put("value", index).put("id", bots[index].id).put("title", bots[index].title)
        }))
        .put("colors", JSONArray(colorOrder.map { index ->
            JSONObject().put("value", index).put("hex", hex(colors[index])).put("title", colorNames[index])
        }))
        // A Companion from before this version reads the list.
        .put("figures", JSONArray())
        .put("clocks", JSONArray(ClockFace.entries.map { style ->
            JSONObject().put("value", style.ordinal).put("id", style.name.lowercase()).put("title", style.title).put("art", style.art).put("group", style.group.title)
        }))
        .put("voices", JSONArray(voices.map { (name, tone) -> "$name · $tone" }))
        .put("routineTriggers", JSONArray(RoutineTrigger.entries.map { JSONObject().put("value", it.name).put("title", it.title) }))
        .put("routineWeather", JSONArray(RoutineWeather.entries.map { JSONObject().put("value", it.name).put("title", it.title) }))
        .put("routineActions", JSONArray(RoutineAction.entries.map {
            JSONObject().put("value", it.name).put("title", it.title).put("needsText", it.needsText)
        }))
        .put("routineDays", JSONArray(routineDays)).put("routineLimit", ROUTINE_STEP_LIMIT)
}

