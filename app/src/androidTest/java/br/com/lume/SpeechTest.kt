package br.com.lume

import android.content.Intent
import android.os.SystemClock
import java.io.File
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

internal fun ScreenTest.mainScreen(): MainActivity {
    targetContext.startActivity(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    return settled()
}

// Invoked explicitly on an emulator only. No API keys are bundled or passed in intent extras.
fun ScreenTest.onlineTest(): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val vault = Vault(Agenda(targetContext).prefs)
    val input = File(targetContext.cacheDir, "private-input")
    if (input.exists()) {
        try {
            val key = input.readText().trim()
            require(key.length in 20..300)
            vault.set(key)
            check(vault.read() == key)
        } finally { check(input.delete()) }
    }
    check(vault.ready)
    val report = StringBuilder()
    fun probe(label: String, test: () -> String) {
        val start = SystemClock.elapsedRealtime()
        val output = try { test() } catch (e: Exception) {
            if (e is ServiceError) e.message else e.javaClass.simpleName
        }
        report.append(label + " " + (SystemClock.elapsedRealtime()-start) + "ms " + output + "\n")
    }
    probe("ASR") {
        val audio = context.assets.open("samples/06.pcm").use { it.readBytes() }
        val text = SpeechApi.listen(vault, audio)
        val match = route(text)
        match.target.toString() + " " + match.item?.kind + " " + (match.item?.due?.minus(now())?.div(1000))
    }
    probe("AI") {
        val reply = Gemini.ask(vault, emptyList(), "Qual é a capital da França? Só o nome.", false)
        if ("paris" in reply.simple()) "OK" else "Resposta inesperada"
    }
    return report.toString()
}

fun ScreenTest.speechTest() {
    val app = mainScreen()
    val prefs = app.prefs
    val vault = app.vault
    check(vault.ready)
    val calls = AtomicInteger(0)
    val original = prefs.getBoolean("speak", true)
    try {
        prefs.edit().putBoolean("speak", false).apply()
        app.consult = { _, _, question, _ ->
            check(question == "Quem inventou o relógio?")
            calls.incrementAndGet()
            "Resposta de teste"
        }
        capture("training16") { app.training.from = Page.SETTINGS; app.show(Page.TRAIN) }
        capture("voices16") { app.show(Page.VOICES) }
        runOnMainSync {
            app.show(Page.HOME)
            app.ask("Lume, que horas são?")
            app.ask("alarme às vinte e cinco")
            check(calls.get() == 0)
            app.ask("Quem inventou o relógio?")
        }
        SystemClock.sleep(850)
        runOnMainSync {
            check(!app.busy && calls.get() == 1 && app.history.last().message == "Resposta de teste")
            app.show(Page.HOME)
            app.show(Page.AMBIENT)
        }
        SystemClock.sleep(650)
        val t = SystemClock.uptimeMillis()
        runOnMainSync {
            for (type in 0..1) {
                val event = android.view.MotionEvent.obtain(t, t+type*30, type, 898f,425f,0)
                check(app.dispatchTouchEvent(event))
                event.recycle()
            }
            check(app.page == Page.HOME && app.voice == null)
        }
        val pcm = context.assets.open("samples/06.pcm").use { it.readBytes() }
        val input = object : PcmInput {
            var pos = 0
            override fun read(frame: ByteArray) {
                frame.fill(0)
                if (pos < pcm.size) pcm.copyInto(frame, 0, pos, minOf(pcm.size, pos+FRAME))
                pos += FRAME
            }
            override fun close() = Unit
        }
        var got = ""
        val session = Voice(targetContext, { got = it }, { error(it) }, {})
        session.transcribe = { _, clip ->
            check(clip.isNotEmpty() && SpeechApi.audioRequest(clip).has("contents"))
            SpeechApi.transcript(JSONObject("""{"candidates":[{"content":{"parts":[{"text":"Crie um timer de cinco minutos."}]}}]}"""))
        }
        session.record(input)
        check(route(got).item?.kind == Kind.TIMER)
        check(SpeechApi.transcript(JSONObject("""{"candidates":[{"content":{"parts":[{"text":"[silêncio]"}]}}]}""")).isEmpty())
        val forecast = Forecast("São Paulo · BR", 24, null, 1, false,
            List(6) { Hour((14+it).toString()+"h", 26-it, it, false) }, "Teste", now(), 65)
        val store = WeatherStore(targetContext.getSharedPreferences("test-forecast",0))
        store.save("Teste", forecast)
        check(store.read("Teste") == forecast && store.read("Outra") == null)
        capture("weather16") {
            app.weather = forecast
            app.show(Page.WEATHER)
        }
    } finally {
        prefs.edit().putBoolean("speak", original).commit()
        runOnMainSync { app.show(Page.HOME) }
    }
}

fun ScreenTest.skyTest() {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val original = app.prefs.getString("skyDay",null)
    val mascot = app.look().mascot
    val before = app.weather
    fun hasScene() = app.root.findViewWithTag<android.view.View>("sky") != null
    // The sky stays for 4.4 s, which a busy emulator may spend before the picture is taken.
    fun scene(name: String) {
        var seen = false
        val end = SystemClock.elapsedRealtime() + 4000
        while (!seen && SystemClock.elapsedRealtime() < end) { runOnMainSync { seen = hasScene() }; SystemClock.sleep(50) }
        check(seen) { "$name: sem céu" }
        capture(name) {}
        while (hasScene() && SystemClock.elapsedRealtime() < end + 6000) SystemClock.sleep(100)
    }
    try {
        capture("bots17") { app.show(Page.MASCOTS) }
        for ((name,code,bot) in listOf(Triple("rain17",61,1),Triple("wind17",2,0),
            Triple("heat17",0,3), Triple("snow17",71,5))) {
            runOnMainSync {
                app.weatherVersion++
                app.weatherLoading = false
                app.weather = Forecast("São Paulo",if (code==71) -1 else 30, null,code,false,
                    List(6) { Hour("$it h", 0,code,false) },windKmh = if (code==2) 35 else 5)
                app.prefs.edit().remove("skyDay").putInt("mascot",bot).apply()
                app.show(Page.HOME)
            }
            scene(name)
        }
        capture("repeat17") { app.show(Page.HOME) }
        runOnMainSync { check(!hasScene()) }
        runOnMainSync { app.show(Page.WEATHER) }
        scene("asked17")
    } finally {
        runOnMainSync {
            app.weather = before
            app.prefs.edit().putString("skyDay",original).putInt("mascot",mascot).commit()
            app.show(Page.HOME)
        }
    }
}

// Each live-activity animation on a mascot and on the classic eyes, two frames apart.
fun ScreenTest.propsTest() {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val mascot = app.look().mascot
    try {
        for (bot in listOf(if (mascot > 0) mascot else 1, 0)) {
            runOnMainSync { app.prefs.edit().putInt("mascot", bot).commit(); app.show(Page.HOME) }
            for (motion in Act.entries) {
                runOnMainSync {
                    val stage = app.root.box(0, 0, 960, 480, bg, 0)
                    stage.tag = "props"
                    stage.place(Eyes(app, app.look(), Mood.CALM), 222, 71, 516, 303).act = motion
                }
                SystemClock.sleep(1800)
                capture("props_${bot}_${motion}_a") {}
                SystemClock.sleep(650)
                capture("props_${bot}_${motion}_b") {}
                runOnMainSync { app.root.removeView(app.root.findViewWithTag("props")) }
            }
        }
    } finally {
        runOnMainSync { app.prefs.edit().putInt("mascot", mascot).commit(); app.show(Page.HOME) }
    }
}

fun ScreenTest.streamTest(): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    check(app.vault.ready)
    val prefs = app.prefs
    val before = prefs.all
    val s = app.speech
    val speak = s.synthesize
    val timer = SystemClock.elapsedRealtime()
    val events = java.util.Collections.synchronizedList(mutableListOf<String>())
    val heard = java.util.concurrent.CountDownLatch(1)
    fun mark(note: String) { events.add(note + " " + (SystemClock.elapsedRealtime()-timer) + "ms") }
    try {
        runOnMainSync {
            prefs.edit().putBoolean("speak",true).putBoolean("followUp",false).apply()
            s.onFirstAudio = { mark("first playback"); heard.countDown() }
            s.synthesize = { vault, text, name, style, emit ->
                mark("request " + text.length)
                var chunks = 0
                try {
                    speak(vault,text,name,style) {
                        if (chunks++ == 0) mark("first PCM")
                        emit(it)
                    }
                    mark("chunks " + chunks)
                } catch (e: Exception) {
                    mark((e as? ServiceError)?.message ?: e.javaClass.simpleName)
                    throw e
                }
            }
            app.show(Page.CHAT)
            app.ask("Qual é a capital da França? Responda em duas frases curtas, com uma curiosidade.")
        }
        var text = false
        var done = false
        while (SystemClock.elapsedRealtime() - timer < 40000 && !done) {
            runOnMainSync {
                val draft = app.root.findViewWithTag<android.widget.TextView>("draft")
                if (!text && !draft?.text.isNullOrEmpty()) { text = true; mark("first text") }
                done = !app.busy && !s.active
            }
            SystemClock.sleep(35)
        }
        capture("chat113") {}
        check(done && heard.count == 0L) { events.toString() }
        return events.toString()
    } finally {
        runOnMainSync {
            s.stop()
            s.synthesize = speak
            s.onFirstAudio = null
            val edit = prefs.edit()
            for (key in listOf("speak","followUp")) {
                val value = before[key]
                if (value is Boolean) edit.putBoolean(key,value) else edit.remove(key)
            }
            edit.commit()
            app.show(Page.HOME)
        }
    }
}

fun ScreenTest.dimTest(): String {
    val app = mainScreen()
    val saved = app.prefs.all["ambient_light"]
    val night = app.prefs.all["ambient_night"]
    val report = mutableListOf<Int>()
    try {
        capture("voices113") { app.show(Page.VOICES) }
        for (level in listOf(0,40,20,10,5,0)) {
            runOnMainSync {
                // The night mode halves the brightness, so the answer would depend on the time of the test.
                app.prefs.edit().putInt("ambient_light",level).putBoolean("ambient_night",false).apply()
                app.show(Page.AMBIENT)
                val target = if (level == 0) -1f else level/100f
                check(app.window.attributes.screenBrightness == target)
            }
            SystemClock.sleep(1050)
            capture("dim$level") {}
            val screen = requireNotNull(uiAutomation.takeScreenshot())
            var max = 0
            for (x in 100 until 860 step 3) for (y in 220 until 440 step 3) {
                val pixel = screen.getPixel(x,y)
                max = maxOf(max,android.graphics.Color.red(pixel),android.graphics.Color.green(pixel),android.graphics.Color.blue(pixel))
            }
            screen.recycle()
            report.add(max)
        }
        capture("bright113") {
            app.show(Page.HOME)
            check(app.window.attributes.screenBrightness == -1f)
        }
        check(report.take(5).zipWithNext().all { (a,b) -> a>b } && report.last()>report[1]) { report.toString() }
        return report.toString()
    } finally {
        runOnMainSync {
            val edit = app.prefs.edit()
            if (saved is Int) edit.putInt("ambient_light",saved) else edit.remove("ambient_light")
            if (night is Boolean) edit.putBoolean("ambient_night",night) else edit.remove("ambient_night")
            edit.commit()
            app.show(Page.HOME)
        }
    }
}

fun ScreenTest.liveTest(): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val result = StringBuilder()
    val saved = app.prefs.all
    SpeechDecoder.prepare(targetContext)
    try {
        capture("clocks20") { app.show(Page.CLOCKS) }
        capture("display20") {
            app.prefs.edit().putInt("ambient_light",5).putInt("clockFace",5).apply()
            app.openSettings(Topic.REST)
        }
        capture("sleep20") { app.show(Page.AMBIENT) }
        runOnMainSync { check(app.window.attributes.screenBrightness == .05f) }
        runOnMainSync { app.show(Page.LISTEN) }
        for (id in listOf("06","04","08","10","11","12","03","05","09")) {
            val pcm = context.assets.open("samples/$id.pcm").use { it.readBytes() }
            var pos = 0
            val mic = object : PcmInput {
                override fun read(frame: ByteArray) {
                    frame.fill(0)
                    if (pos < pcm.size) pcm.copyInto(frame,0,pos,minOf(pcm.size,pos+FRAME))
                    pos += FRAME
                    SystemClock.sleep(20)
                }
                override fun close() = Unit
            }
            var final = ""
            var remote = false
            val session = Voice(targetContext,{ final=it },{ final="(erro)" },{ status -> app.runOnUiThread { app.voiceStatus(status) } })
            session.transcribe = { _,_ -> remote=true; throw IllegalStateException("offline fixture") }
            var count = 0
            session.onPartial = { words ->
                if (pos < pcm.size) count++
                app.runOnUiThread { app.caption(words) }
            }
            session.record(FilteredInput(mic,1))
            if (id == "06") {
                capture("caption20") {}
                check(count > 0) { "Não houve legendas durante a amostra de timer" }
            }

            val expected = when (id) {
                "08" -> Target.START
                "10" -> Target.TIME
                "09" -> Target.SEARCH
                "03" -> Target.CLOCK
                else -> Target.CREATE
            }
            if (route(final).target != expected || (remote && id != "09")) result.append("FAIL ")
            result.append("$id $final "+route(final).target+" cloud=$remote partials=$count\n")
        }
        check("FAIL" !in result) { result.toString() }
    } finally {
        runOnMainSync {
            val edit = app.prefs.edit()
            for (key in listOf("ambient_light","clockFace")) {
                if (saved[key] is Int) edit.putInt(key,saved[key] as Int) else edit.remove(key)
            }
            edit.commit()
            app.show(Page.HOME)
        }
    }
    return result.toString()
}

fun ScreenTest.liveCaptionsTest(): String {
    val text = TranscriptionText()
    fun update(field: String, words: String) = text.update(JSONObject().put(field, JSONObject().put("text", words)))
    check(!update("interimInputTranscription", "Crie um time"))
    check(!update("interimInputTranscription", "Crie um timer"))
    check(text.preview == "Crie um timer" && text.final.isEmpty())
    check(update("inputTranscription", "Crie um timer"))
    check(!update("interimInputTranscription", "de cinco min"))
    check(text.preview == "Crie um timer de cinco min" && text.final == "Crie um timer")
    check(update("inputTranscription", "de cinco minutos."))
    check(text.final == "Crie um timer de cinco minutos.")

    val app = mainScreen()
    val saved = app.prefs.all["cloudMic"] as? Boolean
    val needsDummyKey = !app.vault.ready
    val pcm = context.assets.open("samples/06.pcm").use { it.readBytes() }
    val expected = "Crie um timer de cinco minutos."
    var frameIndex = 0
    var audioBytes = 0
    var lastSpeech = 0
    var dispatched = 0L
    var closed = false
    val before = mutableListOf<String>()
    val mic = object : PcmInput {
        override fun read(frame: ByteArray) {
            frame.fill(0)
            val on = frameIndex * FRAME
            if (on < pcm.size) pcm.copyInto(frame, 0, on, minOf(pcm.size, on + FRAME))
            if (energy(frame) > 80) lastSpeech = frameIndex
            frameIndex++
            SystemClock.sleep(20)
        }
        override fun close() = Unit
    }
    try {
        if (needsDummyKey) app.vault.set("synthetic-captions-key")
        app.prefs.edit().putBoolean("cloudMic", true).commit()
        val voice = Voice(targetContext, { spoken ->
            check(spoken == expected && route(spoken).item?.kind == Kind.TIMER) { spoken }
            dispatched = SystemClock.elapsedRealtime()
        }, { error(it) }, {})
        voice.streaming = { _, caption ->
            object : StreamingTranscript {
                override fun feed(bytes: ByteArray, from: Int) {
                    audioBytes += bytes.size - from
                    if (audioBytes in 5_000..12_000) caption("Crie um timer")
                }
                override fun end() = Unit
                override fun await(timeoutMs: Long) = expected
                override fun close() { closed = true }
            }
        }
        voice.onPartial = { if (frameIndex * FRAME < pcm.size) synchronized(before) { before.add(it) } }
        val started = SystemClock.elapsedRealtime()
        voice.record(mic)
        val pause = (frameIndex - 1 - lastSpeech) * 20
        check("Crie um timer" in before && closed && dispatched in started..SystemClock.elapsedRealtime())
        check(pause in 300..850) { "Encerramento após $pause ms" }
        return "Legendas incrementais e correção final. Encerramento após ${pause} ms de silêncio na amostra."
    } finally {
        if (needsDummyKey) app.vault.set("")
        app.prefs.edit().apply { if (saved == null) remove("cloudMic") else putBoolean("cloudMic", saved) }.commit()
    }
}

/** Opt-in cloud check. Sends a synthetic fixture through the key already saved on the device. */
fun ScreenTest.liveEndpointTest(): String {
    val vault = Vault(Agenda(targetContext).prefs)
    check(vault.ready) { "O aparelho está sem chave configurada." }
    val pcm = context.assets.open("samples/06.pcm").use { it.readBytes() }
    val firstCaptionMs = java.util.concurrent.atomic.AtomicLong(-1L)
    val started = SystemClock.elapsedRealtime()
    CloudTranscript(vault.read()) { firstCaptionMs.compareAndSet(-1L, SystemClock.elapsedRealtime() - started) }.use { stream ->
        for (offset in pcm.indices step FRAME) {
            stream.feed(pcm.copyOfRange(offset, minOf(pcm.size, offset + FRAME)))
            SystemClock.sleep(20)
        }
        val ended = SystemClock.elapsedRealtime()
        stream.end()
        val transcript = stream.await(3500)
        check(!transcript.isNullOrBlank()) { "O endpoint não retornou uma transcrição final." }
        check(route(transcript).item?.kind == Kind.TIMER) { "A amostra não foi reconhecida como timer: $transcript" }
        return "Gemini Transcribe Live: primeira legenda em ${firstCaptionMs.get()} ms, final em " +
            "${SystemClock.elapsedRealtime() - ended} ms após o envio do fim de fala."
    }
}

fun ScreenTest.clocksTest() {
    val app = mainScreen()
    val original = app.prefs.all
    try {
        capture("classic111") {
            app.prefs.edit().putInt("clockGroup",2).apply()
            app.show(Page.CLOCKS)
        }
        runOnMainSync {
            app.prefs.edit().putInt("clockGroup",1).putInt("clockFace",ClockFace.SATURN.ordinal).apply()
            app.show(Page.CLOCKS)
        }
        SystemClock.sleep(1000)
        capture("art111") {}

        capture("settings111") { app.openSettings(Topic.REST) }
        val times = listOf("08:08", "11:11", "23:59", "16:47", "04:26")
        val art = ClockFace.entries.filter { it.art }
        val grid = android.graphics.Bitmap.createBitmap(350*times.size,125*art.size,android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(grid)
        canvas.drawColor(android.graphics.Color.BLACK)
        runOnMainSync {
            art.forEachIndexed { row, face ->
                val clock = AmbientClock(app,face)
                clock.layout(0,0,350,125)
                times.forEachIndexed { col, time ->
                    clock.update(java.time.LocalTime.parse(time))
                    check(clock.contentDescription == time)
                    canvas.save()
                    canvas.translate(350f*col,125f*row)
                    clock.draw(canvas)
                    canvas.restore()
                }
            }
        }
        File(targetContext.cacheDir,"hours111.png").outputStream().use {
            check(grid.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))
        }
        grid.recycle()
        for (face in ClockFace.entries.filter { it.art }) {
            capture(face.name.lowercase()+"111") {
                app.prefs.edit().putInt("clockFace",face.ordinal).apply()
                app.show(Page.AMBIENT)
            }
        }
    } finally {
        runOnMainSync {
            val edit = app.prefs.edit().remove("clockGroup").remove("clockFace")
            (original["clockGroup"] as? Int)?.let { edit.putInt("clockGroup",it) }
            (original["clockFace"] as? Int)?.let { edit.putInt("clockFace",it) }
            check(edit.commit())
            app.show(Page.HOME)
        }
    }
}

// Identical weak calls mixed with deterministic fan harmonics and broadband hiss.
// Use the actual recording pipeline and Vosk without touching the personal voice profile.
fun ScreenTest.focusTest(): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val model = OfflineVoice.model(targetContext)
    val saved = microphone
    val results = mutableListOf<String>()
    fun fixture(bytes: ByteArray, volume: Double = .035): PcmInput = object : PcmInput {
        val random = java.util.Random(987)
        var n = 0
        override fun read(frame: ByteArray) {
            for (j in frame.indices step 2) {
                val k = n*2 - 100*FRAME
                val v = if (k>=0 && k+1<bytes.size) (bytes[k+1].toInt() shl 8) or (bytes[k].toInt() and 255) else 0
                val t = n++*2*Math.PI/16000
                val x = (volume*v + 145*kotlin.math.sin(117*t)+65*kotlin.math.sin(234*t)+random.nextGaussian()*45).toInt()
                frame[j] = x.toByte()
                frame[j+1] = (x shr 8).toByte()
            }
        }
        override fun close() = Unit
    }
    try {
        capture("micVoice114") { app.show(Page.VOICES) }
        capture("micIdle114") { app.show(Page.MIC) }
        SystemClock.sleep(400)
        check(WakeService.instance?.usingMic != true)
        val sample = context.assets.open("wake/a7.pcm").use { it.readBytes() }
        microphone = { fixture(sample,.12) }
        fun tap(text: String) = runOnMainSync {
            val options = ArrayList<android.view.View>()
            app.root.findViewsWithText(options,text,android.view.View.FIND_VIEWS_WITH_TEXT)
            check(options.single().performClick())
        }
        tap("Gravar 5 s")
        SystemClock.sleep(750)
        capture("micTake114") {}
        for (label in listOf("Ouvir original","Ouvir com filtro")) {
            tap(label)
            SystemClock.sleep(300)
            tap("Parar")
            SystemClock.sleep(450)
        }
        microphone = {
            val test = fixture(sample,.12)
            object : PcmInput {
                override fun read(frame: ByteArray) {
                    test.read(frame)
                    Thread.sleep(12)
                }
                override fun close() = test.close()
            }
        }
        tap("Testar alcance")
        SystemClock.sleep(2600)
        capture("range116") {}
        tap("Parar")
        SystemClock.sleep(450)
        microphone = saved
        runOnMainSync { app.show(Page.VOICES) }
    } finally {
        microphone = saved
        runOnMainSync { app.show(Page.HOME) }
    }
    return results.joinToString("\n")
}
