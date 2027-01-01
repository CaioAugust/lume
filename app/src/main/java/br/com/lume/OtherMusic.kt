package br.com.lume

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService

/**
 * Android only shows what other apps play to an app with access to notifications. That is all this service is for:
 * it is empty on purpose and never reads, keeps or sends a notification.
 */
class MusicAccess : NotificationListenerService()

/** What Spotify or any other app plays on this device, and its controls. The sound stays in that app. */
class OtherMusic(private val context: Context, private val changed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val access = ComponentName(context, MusicAccess::class.java)
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var following = false
    private var controllers = emptyList<MediaController>()
    private var chosen: MediaController? = null
    var state = MusicState()
        private set
    var cover: Bitmap? = null
        private set
    val allowed get() = context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(access)

    private val list = MediaSessionManager.OnActiveSessionsChangedListener { take(it.orEmpty()) }
    private val follow = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = read()
        override fun onMetadataChanged(metadata: MediaMetadata?) = read()
        override fun onSessionDestroyed() = refresh()
    }
    // Other apps lower their own sound while Lume listens and speaks.
    private val quiet = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build()

    /** Starts to follow the other apps once the person allows it, and stops when the permission is taken back. */
    fun refresh() {
        if (!allowed) return close()
        runCatching {
            if (!following) { sessions.addOnActiveSessionsChangedListener(list, access, main); following = true }
            take(sessions.getActiveSessions(access))
        }.onFailure { close() }
    }

    private fun take(found: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(follow) }
        controllers = found.filter { it.packageName != context.packageName }
        controllers.forEach { it.registerCallback(follow, main) }
        read()
    }

    private fun MediaController.on() = playbackState?.state in listOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING)

    private fun read() {
        // The one that plays; else the one that was playing, now in pause.
        val pick = controllers.firstOrNull { it.on() } ?: controllers.firstOrNull { it.sessionToken == chosen?.sessionToken }
        chosen = pick
        val about = pick?.metadata
        val now = pick?.playbackState
        val title = about?.run { getString(MediaMetadata.METADATA_KEY_TITLE) ?: getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) }?.trim().orEmpty()
        if (pick == null || now == null || title.isEmpty() || now.state in listOf(PlaybackState.STATE_NONE, PlaybackState.STATE_STOPPED, PlaybackState.STATE_ERROR)) {
            cover = null
            state = MusicState()
            return changed()
        }
        val artist = listOf(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            .firstNotNullOfOrNull { about?.getString(it)?.trim()?.takeIf(String::isNotEmpty) }.orEmpty()
        fun can(action: Long) = now.actions and action != 0L
        val playing = now.state == PlaybackState.STATE_PLAYING
        val since = if (playing) ((SystemClock.elapsedRealtime() - now.lastPositionUpdateTime) * now.playbackSpeed).toLong().coerceAtLeast(0) else 0L
        cover = listOf(MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            .firstNotNullOfOrNull { about?.getBitmap(it) }
        val length = about!!.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0)
        state = MusicState(MusicTrack("app:${pick.packageName}:$title:$artist", title.take(160), artist.take(120),
            about.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty().take(120), length),
            positionMs = (now.position + since).coerceAtLeast(0), playing = playing, loading = now.state == PlaybackState.STATE_BUFFERING,
            seekable = length > 0 && can(PlaybackState.ACTION_SEEK_TO), source = name(pick.packageName),
            previous = can(PlaybackState.ACTION_SKIP_TO_PREVIOUS), next = can(PlaybackState.ACTION_SKIP_TO_NEXT))
        changed()
    }
    private fun name(id: String) = runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(id, 0)).toString() } }.getOrDefault("Outro app")

    fun control(action: String, value: Long) {
        val to = chosen?.transportControls ?: return
        when (action) {
            "play" -> to.play()
            "pause" -> to.pause()
            "stop" -> to.stop()
            "next" -> to.skipToNext()
            "previous" -> to.skipToPrevious()
            "seek" -> to.seekTo(value.coerceAtLeast(0))
            "duck" -> if (value == 1L) { if (state.playing) audio.requestAudioFocus(quiet) } else audio.abandonAudioFocusRequest(quiet)
        }
    }

    fun close() {
        if (following) runCatching { sessions.removeOnActiveSessionsChangedListener(list) }
        following = false
        audio.abandonAudioFocusRequest(quiet)
        if (controllers.isNotEmpty() || state.track != null) take(emptyList())
    }
}
