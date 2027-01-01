package br.com.lume

import android.content.ContextWrapper

fun ScreenTest.musicTests() {
    check(route("abra a música").target == Target.MUSIC)
    val store = "music-instrumentation-library"
    val scoped = object : ContextWrapper(targetContext) {
        override fun getSharedPreferences(name: String, mode: Int) = targetContext.getSharedPreferences(store, mode)
    }
    try {
        val library = MusicLibrary(scoped)
        val track = MusicTrack("12345", "Faixa de teste", "Artista", "Álbum", 180000)
        val playlist = library.create("Fim de tarde", track)
        library.changeTrack(playlist.id, track, true)
        library.changeTrack(LIKED_MUSIC, track, true)
        val restored = MusicLibrary(scoped)
        check(restored.liked(track.id))
        check(restored.shelf(playlist.id)?.tracks == listOf(track))
        restored.changeTrack(LIKED_MUSIC, track, false)
        check(!restored.liked(track.id) && restored.shelf(playlist.id)?.tracks == listOf(track))
    } finally {
        targetContext.deleteSharedPreferences(store)
    }
    val model = OfflineVoice.model(targetContext)
    for (file in context.assets.list("music").orEmpty().sorted()) {
        val audio = context.assets.open("music/$file").use { it.readBytes() }
        val text = OfflineVoice.transcribe(model, audio)
        android.util.Log.i("MusicTest", "$file $text -> " + route(text))
    }
}

/** Plays files of the device, which scripts/gerar-musicas.sh makes. The permission is given with adb. */
fun ScreenTest.deviceMusicTest(): String {
    val app = mainScreen()
    fun wait(message: String, ready: () -> Boolean) {
        val end = android.os.SystemClock.elapsedRealtime() + 12_000
        while (true) {
            var done = false
            runOnMainSync { done = ready() }
            if (done) return
            check(android.os.SystemClock.elapsedRealtime() < end) { message }
            android.os.SystemClock.sleep(150)
        }
    }
    val player = app.player
    try {
        runOnMainSync { app.show(Page.HOME); app.ask("toque Manhã de Teste") }
        wait("A música não tocou") { player.playback?.let { it.playing && it.track.title == "Manhã de Teste" && it.position() > 800 } == true }
        wait("A capa não chegou") { player.artwork != null }
        val bars = FloatArray(SoundMeter.BARS)
        val tops = List(40) { android.os.SystemClock.sleep(33); if (player.levels(bars) == bars.size) bars.max() else -1f }
        check(tops.count { it > .1f } > 30) { "O som não chegou ao fundo: " + tops.joinToString(" ") { "%.2f".format(it) } }
        capture("musica-inicio") {}
        runOnMainSync { player.voiceControl("pause") }
        wait("Não pausou") { player.playback?.playing == false }
        runOnMainSync { player.voiceControl("play") }
        wait("Não continuou") { player.playback?.playing == true }
        runOnMainSync { player.command("seek", 5000) }
        wait("Não avançou") { player.playback!!.position() >= 5000 }
        runOnMainSync { app.ask("toque Banda de Teste") }
        wait("O artista não tocou") { player.playback?.let { it.playing && it.hasNext && it.track.artist == "Banda de Teste" } == true }
        val first = player.playback!!.track.id
        runOnMainSync { player.voiceControl("next") }
        wait("Não passou para a próxima") { player.playback?.let { it.playing && it.track.id != first } == true }
        runOnMainSync { player.setLiked(player.playback!!.track, true); player.voiceControl("stop") }
        wait("Não parou") { player.playback == null }
        runOnMainSync { app.ask("toque minhas músicas curtidas") }
        wait("As curtidas não tocaram") { player.playback?.playing == true }
        runOnMainSync { app.ask("toque Nada Parecido") }
        android.os.SystemClock.sleep(1200)
        capture("musica-nada") {}
        capture("musica-player") { player.open(Page.HOME) }
        return "Pedido por voz, capa, som do fundo, pausa, avanço, próxima, curtidas e pedido sem resultado."
    } finally {
        runOnMainSync { player.playback?.track?.takeIf { it.own }?.let { player.setLiked(it, false) }; player.voiceControl("stop") }
    }
}
