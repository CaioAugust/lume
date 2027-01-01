package br.com.lume

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Size
import java.util.concurrent.Executors

/** The permission that lets an app see the music files of the device. */
val musicPermission get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
fun Context.canReadMusic() = checkSelfPermission(musicPermission) == PackageManager.PERMISSION_GRANTED
fun MusicTrack.file(): Uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toLong())

/** Plays the music files kept on the device. Everything here runs on the main thread, except reading the list of files. */
class LocalMusic(private val context: Context, private val changed: (MusicState) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val reader = Executors.newSingleThreadExecutor()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private var player: MediaPlayer? = null
    private var ready = false
    private var resume = false
    private var ducked = false
    private var closed = false
    private var broken = 0
    var state = MusicState()
        private set
    /** The audio session of the song, to draw its sound; 0 without one. */
    @Volatile var audioSession = 0
        private set

    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(media)
        .setOnAudioFocusChangeListener({ change ->
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> if (resume) { resume = false; play() }
                AudioManager.AUDIOFOCUS_LOSS -> { resume = false; hush() }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (state.playing) { hush(); resume = true }
            }
        }, main).build()
    /** Headphones that come off do not leave the song to the speaker. */
    private val unplugged = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = control("pause", 0) }
    private val session = MediaSession(context, "Lume").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPlay() = control("play", 0)
            override fun onPause() = control("pause", 0)
            override fun onStop() = control("stop", 0)
            override fun onSkipToNext() = control("next", 0)
            override fun onSkipToPrevious() = control("previous", 0)
            override fun onSeekTo(pos: Long) = control("seek", pos)
        }, main)
    }
    init { context.registerReceiver(unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)) }

    /** Every song of the device, by title. */
    fun songs(result: (List<MusicTrack>) -> Unit) {
        if (closed) return
        reader.execute {
            val found = runCatching { read() }.onFailure { android.util.Log.w("LumeMusica", "Não li as músicas", it) }.getOrDefault(emptyList())
            main.post { if (!closed) result(found) }
        }
    }

    private fun read(): List<MusicTrack> {
        if (!context.canReadMusic()) return emptyList()
        val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION)
        val list = mutableListOf<MusicTrack>()
        context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, columns, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, null)?.use { row ->
            while (row.moveToNext()) {
                fun text(i: Int) = row.getString(i)?.takeUnless { it == MediaStore.UNKNOWN_STRING }?.trim().orEmpty()
                list += MusicTrack(row.getLong(0).toString(), text(1).ifEmpty { "Sem título" }.take(160), text(2).take(120), text(3).take(120),
                    row.getLong(4).coerceAtLeast(0))
            }
        }
        // Android 11 refuses to sort by the rules of a language, so it is done here.
        val letters = java.text.Collator.getInstance(pt)
        return list.sortedWith { a, b -> letters.compare(a.title, b.title) }
    }

    fun playQueue(tracks: List<MusicTrack>, index: Int) {
        if (index !in tracks.indices) return
        broken = 0
        update(state.copy(queue = tracks))
        select(index)
    }

    private fun select(index: Int) {
        val track = state.queue.getOrNull(index) ?: return
        resume = false
        drop()
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            return update(MusicState(track, queue = state.queue, index = index, error = "Outro app está usando o som agora."))
        update(MusicState(track, loading = true, queue = state.queue, index = index))
        val output = MediaPlayer()
        player = output
        output.setAudioAttributes(media)
        output.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
        output.setOnPreparedListener {
            if (player !== output) return@setOnPreparedListener
            ready = true
            broken = 0
            loudness()
            output.start()
            audioSession = output.audioSessionId
            val length = output.duration.toLong().coerceAtLeast(0)
            update(state.copy(track = if (length > 0) track.copy(durationMs = length) else track, playing = true, loading = false, seekable = length > 0))
        }
        output.setOnCompletionListener { if (player === output) { if (state.next) select(state.index + 1) else finish() } }
        output.setOnErrorListener { _, _, _ -> if (player === output) failed(); true }
        runCatching { output.setDataSource(context, track.file()); output.prepareAsync() }.onFailure { failed() }
    }

    /** A file that does not play is skipped, unless the whole queue is like that. */
    private fun failed() {
        broken++
        if (state.next && broken < 4) select(state.index + 1)
        else { drop(); audio.abandonAudioFocusRequest(focus); update(state.copy(playing = false, loading = false, error = "Não consegui abrir este arquivo.")) }
    }

    /** The end of the queue: the last song waits at its start. */
    private fun finish() {
        player?.seekTo(0)
        audio.abandonAudioFocusRequest(focus)
        update(state.copy(playing = false, positionMs = 0))
    }

    private fun position() = if (ready) runCatching { player?.currentPosition?.toLong() }.getOrNull() ?: 0L else 0L
    private fun loudness() { val gain = if (ducked) DUCKED else 1f; runCatching { player?.setVolume(gain, gain) } }
    private fun play() {
        if (!ready) return
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        player?.start()
        update(state.copy(playing = true, positionMs = position(), error = ""))
    }
    private fun hush() {
        if (!ready || !state.playing) return
        player?.pause()
        update(state.copy(playing = false, positionMs = position()))
    }

    fun control(action: String, value: Long) {
        if (action == "duck") { ducked = value == 1L; loudness(); return }
        if (state.track == null) return
        when (action) {
            "stop" -> { resume = false; drop(); audio.abandonAudioFocusRequest(focus); update(MusicState()) }
            "next" -> if (state.next) select(state.index + 1)
            "previous" -> if (state.previous && position() < 4000) select(state.index - 1) else control("seek", 0)
            "pause" -> { resume = false; hush(); audio.abandonAudioFocusRequest(focus) }
            "play" -> { resume = false; if (ready) play() else if (!state.loading) select(state.index) }
            "seek" -> if (ready) {
                val to = value.coerceIn(0L, state.track!!.durationMs)
                player?.seekTo(to, MediaPlayer.SEEK_CLOSEST)
                update(state.copy(positionMs = to))
            }
        }
    }

    fun fail(text: String) = update(state.copy(loading = false, error = text))
    /** Shows that a search is on its way. */
    fun searching() = update(state.copy(loading = !state.playing, error = ""))

    private fun drop() {
        ready = false
        audioSession = 0
        player?.release()
        player = null
    }

    private fun update(next: MusicState) {
        if (closed) return
        val before = state.track
        // The default values of the class follow the queue; a copy has to work them out again.
        state = next.copy(positionMs = if (next.positionMs == state.positionMs && next.track == before) position() else next.positionMs,
            previous = next.index > 0, next = next.index + 1 in next.queue.indices)
        val track = state.track
        session.isActive = track != null
        if (track != before && track != null) session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist).putString(MediaMetadata.METADATA_KEY_ALBUM, track.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, track.durationMs).build())
        session.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(if (track == null) PlaybackState.STATE_STOPPED else if (state.loading) PlaybackState.STATE_BUFFERING
                else if (state.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, state.positionMs, if (state.playing) 1f else 0f).build())
        changed(state)
    }

    fun close() {
        drop()
        closed = true
        audio.abandonAudioFocusRequest(focus)
        context.unregisterReceiver(unplugged)
        session.release()
        reader.shutdownNow()
    }

    private companion object {
        /** About half as loud to the ear: 10 dB down. */
        const val DUCKED = .32f
    }
}

/** The cover of a file: the one Android keeps for it or, without it, the picture inside the file. Away from the main thread. */
fun Context.cover(track: MusicTrack): Bitmap? = runCatching { contentResolver.loadThumbnail(track.file(), Size(512, 512), null) }.getOrElse {
    runCatching {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(this, track.file())
            reader.embeddedPicture?.let { data ->
                val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data, 0, data.size, size)
                size.inJustDecodeBounds = false
                size.inSampleSize = (minOf(size.outWidth, size.outHeight) / 512).coerceAtLeast(1)
                BitmapFactory.decodeByteArray(data, 0, data.size, size)
            }
        } finally { reader.release() }
    }.onFailure { android.util.Log.w("LumeMusica", "Sem capa", it) }.getOrNull()
}
