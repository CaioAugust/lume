package br.com.lume

import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.*

/** The home screen with a song made up here: what it draws in each state, and that it stops with the song. */
fun ScreenTest.visualTest(): String {
    check(android.os.Build.MODEL.contains("sdk"))
    val app = mainScreen()
    val saved = app.prefs.all
    val player = app.player
    fun playing(value: Playback?, cover: Bitmap?) {
        PlayerPanel::class.java.getDeclaredField("playback").apply { isAccessible = true }.set(player, value)
        player.field("artwork").set(player, cover)
    }
    fun cover(vararg tones: Int) = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 300f, 300f, tones, null, Shader.TileMode.CLAMP) })
    }
    fun song(id: String, title: String, artist: String, on: Boolean = true) = Playback(MusicTrack(id, title, artist, "", 301_000), on, 96_000, true, true, true)
    val begin = SystemClock.uptimeMillis()
    var asked = 0
    val threads = mutableSetOf<String>()
    val drum: (FloatArray) -> Int = { bars ->
        asked++
        threads += Thread.currentThread().name
        val t = (SystemClock.uptimeMillis() - begin) / 1000f
        for (i in bars.indices) bars[i] = when {
            i < 6 -> .06f + .8f * exp(-(t % .5f) / .1f)
            i < 20 -> .1f + .16f * abs(sin(t * 3.1f + i * .8f))
            else -> .01f + .05f * exp(-((t + .25f) % .5f) / .06f) * (1 + sin(i * 2.3f)) / 2
        }
        bars.size
    }
    fun visual() = app.root.findViewWithTag<View>("visualizer") as Visualizer
    fun shot(name: String, wait: Long = 1500) { SystemClock.sleep(wait); capture("visual-$name") {} }
    val sunset = cover(0xffff7a45.toInt(), 0xffd81b60.toInt(), 0xff4a148c.toInt())
    val sea = cover(0xff062a4f.toInt(), 0xff0097a7.toInt(), 0xffa5e65a.toInt())
    val report = StringBuilder()
    // The brightest the lights get behind the clock, in every colour and over every theme.
    val dimmest = colors.minOf { theme -> colors.minOf { first ->
        val palette = Palette(theme)
        coverTones(intArrayOf(first)).minOf { tone ->
            val part = Visualizer.STRONGEST * Visualizer.BEHIND_TEXT
            fun channel(s: Int) = (palette.background shr s and 255).let { it + ((tone shr s and 255) - it) * part }.roundToInt()
            (luminance(palette.secondary) + .05) / (luminance(Color.rgb(channel(16), channel(8), channel(0))) + .05)
        }
    } }
    report.append("contraste da data ${"%.1f".format(dimmest)}, ")
    try {
        player.sound = drum
        runOnMainSync {
            app.prefs.edit().putBoolean("visualizer", true).putInt("ambient_delay", 0).putInt("mascot_sleep_delay", 0).commit()
            playing(null, null); app.show(Page.HOME)
        }
        SystemClock.sleep(400)
        runOnMainSync { check(!visual().isShown) { "Apareceu sem música" } }
        check(asked == 0) { "Ouviu sem música" }
        runOnMainSync { playing(song("um", "Tempo Perdido", "Legião Urbana"), sunset); app.desk!!.artworkChanged(); app.desk!!.musicChanged() }
        SystemClock.sleep(300)
        runOnMainSync { check(visual().presence in .05f..  .95f) { "Não entrou aos poucos: ${visual().presence}" } }
        shot("1-tocando"); shot("2-tocando", 330)
        val from = asked; val since = SystemClock.elapsedRealtime()
        SystemClock.sleep(3000)
        val rate = (asked - from) * 1000f / (SystemClock.elapsedRealtime() - since)
        report.append("som lido ${rate.roundToInt()} vezes por segundo em ${threads.joinToString()}")
        runOnMainSync {
            val node = RenderNode("medida").apply { setPosition(0, 0, 960, 480) }
            val view = visual()
            val start = System.nanoTime()
            repeat(200) { view.draw(node.beginRecording()); node.endRecording() }
            report.append(", quadro montado em ${(System.nanoTime() - start) / 200_000} µs, ${view.pace.late.roundToInt()} ms até sair, um a cada ${view.pace.gap} ms")
        }
        check(rate in 8f..32f && threads == setOf("lume-visualizer")) { report }
        runOnMainSync { app.desk!!.shortcuts(false) }
        shot("3-sem-atalhos", 700); shot("4-sem-atalhos", 270)
        // Another song: its colours arrive with the cover, and until then the ones before stay.
        runOnMainSync { playing(song("dois", "Oceano", "Djavan"), null); app.desk!!.artworkChanged(); app.desk!!.musicChanged() }
        shot("5-outra-sem-capa", 500)
        runOnMainSync { playing(song("dois", "Oceano", "Djavan"), sea); app.desk!!.artworkChanged() }
        shot("6-outra-capa", 1700)
        runOnMainSync { app.showNotice(Notice.Open("music"), 14_000) }
        shot("7-janela", 1200)
        runOnMainSync { app.dismissNotice() }
        // The words of the person come first.
        runOnMainSync { app.show(Page.LISTEN) }
        shot("7b-escuta", 1300)
        runOnMainSync { app.show(Page.HOME) }
        // Leaving the screen stops it, and coming back shows it at once.
        runOnMainSync { app.show(Page.MENU) }
        SystemClock.sleep(300)
        val left = asked
        SystemClock.sleep(600)
        check(asked == left) { "Continuou ouvindo fora da tela inicial" }
        runOnMainSync { app.show(Page.HOME); check(visual().presence == 1f) { "Voltou apagado" } }
        shot("8-de-volta", 600)
        // Paused: it leaves, and nothing keeps running.
        runOnMainSync { playing(song("dois", "Oceano", "Djavan", on = false), sea); app.desk!!.musicChanged() }
        SystemClock.sleep(1600)
        runOnMainSync { check(!visual().isShown && visual().presence == 0f) { "Ficou depois da pausa" } }
        val stopped = asked
        SystemClock.sleep(500)
        check(asked == stopped) { "Continuou ouvindo depois da pausa" }
        shot("9-pausada", 100)
        // Turned off in the settings.
        runOnMainSync { app.prefs.edit().putBoolean("visualizer", false).commit(); playing(song("dois", "Oceano", "Djavan"), sea); app.desk!!.musicChanged() }
        SystemClock.sleep(500)
        runOnMainSync { check(!visual().isShown) { "Apareceu desligado" } }
        check(dimmest >= 4.5) { report }
        return "Visualizador OK, $report"
    } finally {
        player.sound = null
        runOnMainSync {
            playing(null, null)
            app.prefs.edit().apply {
                for (key in listOf("visualizer", "ambient_delay", "mascot_sleep_delay")) when (val old = saved[key]) {
                    null -> remove(key); is Boolean -> putBoolean(key, old); is Int -> putInt(key, old)
                }
            }.commit()
            app.show(Page.HOME)
        }
    }
}
