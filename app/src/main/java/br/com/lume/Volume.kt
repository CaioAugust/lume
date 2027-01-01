package br.com.lume

import android.media.AudioManager

fun MainActivity.changeVolume(change: VolumeChange) {
    val audio = getSystemService(AudioManager::class.java)
    val stream = AudioManager.STREAM_MUSIC
    val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
    val current = audio.getStreamVolume(stream)
    val level = volumeLevel(change, current, max)
    runCatching {
        if (level != current) audio.setStreamVolume(stream, level, 0)
        if (level > 0 && audio.isStreamMute(stream)) audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
    }
    val reached = audio.getStreamVolume(stream)
    val percent = if (change is VolumeChange.To && reached == level) change.percent else (100 * reached + max / 2) / max
    player.volumeChanged(percent)
    announce(Notice.Volume(percent, reached, max, from = current), volumeSpeech(change, current, reached, max))
}

/** Dragged on the pill's steps. */
fun MainActivity.setVolume(level: Int) {
    val audio = getSystemService(AudioManager::class.java)
    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, level.coerceIn(0, max), 0) }
    val percent = (100 * level + max / 2) / max
    (notice as? Notice.Volume)?.let { notice = it.copy(percent = percent, level = level, dragged = true) }
}
