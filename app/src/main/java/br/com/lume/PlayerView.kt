package br.com.lume

import android.graphics.Bitmap
import android.widget.*

private const val COVER_SIZE = 372
private const val PANEL_X = 428
private const val PANEL_W = 508

private fun PlayerPanel.artworkTile() = root.box(24, 84, COVER_SIZE, COVER_SIZE, panel, 20).apply {
    clipToOutline = true
    icon(R.drawable.ic_music, 150, 150, 72, muted)
}

fun PlayerPanel.showCover(bitmap: Bitmap?, fade: Boolean = false) {
    val cover = root.findViewWithTag<ImageView>("cover") ?: return
    cover.animate().cancel()
    cover.setImageBitmap(bitmap)
    cover.setBackgroundColor(if (bitmap != null) bg else 0)
    cover.alpha = 1f
    if (fade && bitmap != null && animated) {
        cover.alpha = 0f
        cover.animate().alpha(1f).setDuration(ENTER).start()
    }
}

private fun time(ms: Long): String {
    val seconds = ms / 1000
    return (seconds / 60).toString() + ":" + (seconds % 60).toString().padStart(2, '0')
}

fun PlayerPanel.progress() {
    val p = playback ?: return
    val slider = root.findViewWithTag<Slider>("seek") ?: return
    if (slider.dragging) return
    val position = p.position()
    slider.value = position.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    root.findViewWithTag<TextView>("elapsed")?.text = time(position)
}

fun PlayerPanel.nowPlaying(loading: Boolean, error: String, browse: () -> Unit) = with(root) {
    val p = playback ?: return@with
    val s = p.track
    host.head("Música") { back() }
    corner("Suas músicas", 868, Role.SECONDARY) { browse() }
    val art = artworkTile()
    art.place(ImageView(context).apply {
        tag = "cover"
        contentDescription = "Capa de " + s.title
        scaleType = ImageView.ScaleType.FIT_CENTER
    }, 0, 0, COVER_SIZE, COVER_SIZE)
    showCover(artwork)

    val details = box(PANEL_X, 88, PANEL_W, 140)
    details.label(if (error.isNotBlank()) error else if (loading) "Carregando…" else if (p.playing) (if (p.source.isEmpty()) "Tocando agora" else "Tocando no ${p.source}") else if (p.source.isEmpty()) "Em pausa" else "Em pausa no ${p.source}", Type.SUPPORT, 0, 0, PANEL_W,
        tint = if (error.isNotBlank()) DANGER else if (p.playing && !loading) accent else muted)
    // One line leaves the artist right under the title; a longer title takes a second one.
    val long = textWidth(context, s.title, Type.TITLE) > PANEL_W
    details.label(s.title, Type.TITLE, 0, 28, PANEL_W, if (long) 80 else 40, lines = if (long) 2 else 1)
    details.label(s.artist, Type.BODY, 0, if (long) 112 else 72, PANEL_W, tint = muted)
    if (newTrackForDisplay(s)) details.enter(0)

    val duration = s.durationMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    val position = p.position().coerceIn(0L, duration.toLong()).toInt()
    val elapsed = label(time(p.position()), Type.SUPPORT, PANEL_X, 284, 130, tint = muted).digits()
    elapsed.tag = "elapsed"
    label(if (duration > 0) time(s.durationMs) else "—", Type.SUPPORT, 806, 284, 130, tint = muted, align = alignRight).digits()
    place(Slider(context, "Posição da faixa", duration, position) { value, done ->
        elapsed.text = time(value.toLong())
        if (done) command("seek", value.toLong())
    }, PANEL_X, 236, PANEL_W, 56).usable(duration > 0 && p.seekable && !loading).tag = "seek"

    action(R.drawable.ic_prev, "Anterior", PANEL_X, 328, role = Role.SECONDARY) { command("previous") }.usable(p.hasPrevious)
    action(if (p.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow, if (p.playing) "Pausar" else "Continuar",
        PANEL_X + 68, 320, LARGE, Role.PRIMARY) { command(if (p.playing) "pause" else "play") }
    action(R.drawable.ic_next, "Próxima", PANEL_X + 152, 328, role = Role.SECONDARY) { command("next") }.usable(p.hasNext)
    if (s.own) {
        val liked = library.liked(s.id)
        action(if (liked) br.com.lume.common.R.drawable.ic_music_heart else br.com.lume.common.R.drawable.ic_music_heart_outline,
            if (liked) "Remover dos curtidos" else "Curtir", 812, 328, role = Role.QUIET, tint = accent) { setLiked(s, !liked) }
        action(br.com.lume.common.R.drawable.ic_music_add, "Adicionar à playlist", 880, 328, role = Role.QUIET) { addToPlaylist(s) }
    }

    icon(R.drawable.ic_volume_up, PANEL_X, 416, 24, muted)
    place(Slider(context, "Volume", 100, mediaVolume) { value, _ -> command("volume", value.toLong()) }, PANEL_X + 40, 400, PANEL_W - 40, 56).tag = "volume"
    Unit
}
