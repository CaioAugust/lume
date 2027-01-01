package br.com.lume

import android.os.Build
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import java.util.concurrent.Executors

const val MUSIC_ACCESS = 14

data class Playback(
    val track: MusicTrack,
    val playing: Boolean,
    private val progress: Long,
    val seekable: Boolean,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    /** The app that plays, or empty for Lume itself. */
    val source: String = "",
    private val measured: Long = SystemClock.elapsedRealtime()
) {
    fun position() = (progress + if (playing) SystemClock.elapsedRealtime() - measured else 0L)
        .coerceIn(0L, track.durationMs.coerceAtLeast(0L))
}

/** The pages of Música. */
enum class MusicTab(val title: String) { NOW("Tocando agora"), SONGS("Músicas"), ARTISTS("Artistas"), ALBUMS("Álbuns"), SHELVES("Playlists") }

/** Joins the songs of the device and what other apps play: whichever sounds is the one on screen. */
class PlayerPanel(val host: MainActivity) {
    val root get() = host.root
    private var origin = Page.HOME
    private val ui = Handler(Looper.getMainLooper())
    private val covers = Executors.newSingleThreadExecutor()
    private var active = false
    private var disposed = false
    var playback: Playback? = null
        private set
    var artwork: Bitmap? = null
        private set
    private var coverOf = ""
    private var displayedTrack = ""
    private var musicState = MusicState()
    val loading get() = musicState.loading
    val error get() = musicState.error
    private var outside = false
    private var tab = MusicTab.SONGS
    /** The artist, album or playlist that is open, by its name or id. */
    private var opened: String? = null
    private var query = ""
    private var offset = 0
    private var songs: List<MusicTrack>? = null
    val library by lazy { MusicLibrary(host) }
    private val own = LocalMusic(host.applicationContext) { update() }
    private val others = OtherMusic(host.applicationContext) { update() }
    private val watch = SoundWatch()
    private val audio get() = host.getSystemService(AudioManager::class.java)
    val mediaVolume get() = 100 * audio.getStreamVolume(AudioManager.STREAM_MUSIC) /
        audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val canRead get() = host.canReadMusic()
    val canFollow get() = others.allowed

    /** A song was asked for and the player has not answered yet. */
    var awaiting = false
        private set
    private val tick = object : Runnable {
        override fun run() {
            if (!active) return
            progress()
            ui.postDelayed(this, 500)
        }
    }
    private val talkOver: (Boolean) -> Unit = { on -> own.control("duck", if (on) 1 else 0); others.control("duck", if (on) 1 else 0) }
    init {
        TalkOver.listener = talkOver
        if (TalkOver.active) talkOver(true)
        others.refresh()
    }

    /** What is being heard, for the background that follows the song. */
    fun levels(bars: FloatArray) = sound?.invoke(bars) ?: if (musicState.playing) watch.levels(bars, if (outside) 0 else own.audioSession) else 0
    /** A sound to use in place of the real one, in the tests. */
    @Volatile var sound: ((FloatArray) -> Int)? = null

    /** Lume is in front again: files may have been added, and a permission given or taken. */
    fun refresh() {
        others.refresh()
        songs = null
        if (!askingOthers) return
        askingOthers = false
        // Back without the access: most likely Android refused it. After the page on screen is drawn again.
        if (!canFollow && Build.VERSION.SDK_INT >= 33) ui.post { if (!disposed && !host.formOpen) unblockOthers() }
    }
    private var askingOthers = false

    fun open(from: Page) {
        origin = from
        query = ""
        opened = null
        offset = 0
        tab = if (playback != null) MusicTab.NOW else MusicTab.SONGS
        displayedTrack = ""
        host.show(Page.PLAYER)
    }

    fun resume() {
        if (active) return
        active = true
        render()
        ui.post(tick)
    }

    fun pause() {
        active = false
        ui.removeCallbacks(tick)
    }

    fun dispose() {
        disposed = true
        if (TalkOver.listener === talkOver) TalkOver.listener = null
        pause()
        own.close()
        others.close()
        watch.close()
        covers.shutdownNow()
    }

    fun back() {
        when {
            query.isNotEmpty() -> { query = ""; offset = 0; render() }
            opened != null -> { opened = null; offset = 0; render() }
            else -> host.show(origin)
        }
    }

    fun newTrackForDisplay(track: MusicTrack): Boolean {
        if (track.id == displayedTrack) return false
        displayedTrack = track.id
        return true
    }

    fun command(action: String, value: Long = 0) {
        if (action == "volume") return audio.setStreamVolume(AudioManager.STREAM_MUSIC,
            value.coerceIn(0L, 100L).toInt() * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 100, 0)
        if (outside) others.control(action, value) else own.control(action, value)
    }

    fun volumeChanged(percent: Int) {
        root.findViewWithTag<Slider>("volume")?.let { if (!it.dragging) it.value = percent }
    }

    fun voiceControl(action: String) {
        if (musicState.track == null && !musicState.loading) return host.toast("Nenhuma música em reprodução.")
        if (action == "next" && !musicState.next) return host.toast("Você chegou à última faixa.")
        command(action)
    }

    // ---------- Permissions ----------

    fun allow() {
        if (canRead) return open(host.page)
        // Android stops asking after two refusals; its settings still allow it.
        if (host.prefs.getBoolean("musicAsked", false) && !host.shouldShowRequestPermissionRationale(musicPermission))
            return start(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${host.packageName}")
        host.prefs.edit().putBoolean("musicAsked", true).apply()
        host.requestPermissions(arrayOf(musicPermission), MUSIC_ACCESS)
    }
    /** The person answered the question of [allow]. */
    fun allowed() {
        songs = null
        if (host.page == Page.SETTINGS) host.show(Page.SETTINGS) else render()
    }
    fun allowOthers() {
        if (canFollow) return start(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        host.confirm("Música de outros apps", "Na próxima tela, ligue o Lume. O Android chama isso de acesso às notificações, mas o Lume só usa a música.", "Continuar") { askOthers() }
    }
    /** Straight to the switch of the Lume, or to the list of apps where that screen is missing. */
    private fun askOthers() {
        askingOthers = true
        val direct = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(host, MusicAccess::class.java).flattenToString())
        if (runCatching { host.startActivity(direct) }.isFailure) start(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
    /**
     * Since Android 13, an app that did not come from a store has this access blocked until the person allows
     * "restricted settings" in the page of the app. That option only shows up there after the first refusal.
     */
    private fun unblockOthers() = host.dialog(624, 384) {
        label("O Android bloqueou?", Type.HEADLINE, 24, 24, 576)
        label("É a proteção para apps instalados por APK. Libere uma vez:", Type.BODY, 24, 64, 576, tint = muted)
        listOf("Toque em Abrir detalhes e nos três pontos, no alto", "Escolha “Permitir configurações restritas”", "Volte aqui e toque em Tentar de novo").forEachIndexed { i, step ->
            label("${i + 1}", Type.STRONG, 24, 112 + i * 52, 36, 36, accent, center).background = tile(raised, 18)
            label(step, Type.BODY, 76, 112 + i * 52, 524, 36)
        }
        label("Sem os três pontos? Tente de novo e toque antes na chave do Lume.", Type.SUPPORT, 24, 264, 576, tint = muted)
        val retry = fit("Tentar de novo")
        val page = fit("Abrir detalhes")
        button("Abrir detalhes", 600 - page, 304, page) { start(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${host.packageName}") }
        button("Tentar de novo", 588 - page - retry, 304, retry, role = Role.RAISED) { host.closeForm(); askOthers() }
        button("Cancelar", 24, 304, fit("Cancelar"), role = Role.RAISED) { host.closeForm() }
    }
    private fun start(action: String, data: String? = null) {
        runCatching { host.startActivity(Intent(action, data?.let(Uri::parse))) }.onFailure { host.toast("O Android não abriu essa tela.") }
    }

    // ---------- Asking for music ----------

    fun requestMusic(text: String, autoplay: Boolean) {
        host.song = text
        if (!autoplay) {
            query = text
            offset = 0
            tab = MusicTab.SONGS
            opened = null
            follow(Notice.Music(text), false)
            return render()
        }
        follow(Notice.Music(text), true)
        awaiting = true
        if (!canRead) return missed("Para tocar suas músicas, permita o acesso em Aplicativos, Música.")
        own.songs { all ->
            songs = all
            val found = all.matching(text)
            when {
                found.isNotEmpty() -> playTracks(found, 0)
                all.isEmpty() -> missed("Não há músicas guardadas neste aparelho.")
                else -> missed("Não achei “$text” nas músicas do aparelho.")
            }
        }
    }
    private fun missed(text: String) {
        awaiting = false
        if (host.page == Page.HOME || host.page == Page.LISTEN)
            host.showNotice(Notice.Message("Música", text, R.drawable.ic_music, Page.HOME, miss = true), 7000)
        else host.toast(text)
        render()
    }

    /** Asked from the home screen, the pill follows the song from the request to the first note. */
    private fun follow(card: Notice.Music, inPill: Boolean) {
        val listening = host.page == Page.LISTEN
        if (inPill && (host.page == Page.HOME || listening && host.listenFrom !in listOf(Page.PLAYER, Page.CHAT)))
            host.showNotice(card, windowHold(card, null, false))
        else if (host.page != Page.CHAT && host.page != Page.PLAYER) {
            origin = if (host.page == Page.MUSIC || host.listenFrom == Page.MUSIC) Page.MUSIC else Page.HOME
            host.show(Page.PLAYER)
        }
    }

    /** "Toque minhas músicas curtidas": the songs marked with the heart, the newest first. */
    fun playLiked(shuffled: Boolean) {
        val saved = library.shelf(LIKED_MUSIC)?.tracks.orEmpty()
        if (saved.isEmpty()) return host.announce(Notice.Message("Curtidas", "Você ainda não curtiu nenhuma música. Toque no coração do player para guardar.",
            br.com.lume.common.R.drawable.ic_music_heart, Page.HOME, miss = true), "Você ainda não curtiu nenhuma música.", Mood.CONFUSED)
        follow(Notice.Music("curtidas", "Tocando suas curtidas"), true)
        awaiting = true
        playTracks(if (shuffled) saved.shuffled() else saved, 0)
    }

    fun playTracks(tracks: List<MusicTrack>, index: Int) {
        if (index !in tracks.indices) return
        host.song = tracks[index].title
        outside = false
        tab = MusicTab.NOW
        query = ""
        opened = null
        own.playQueue(tracks, index)
    }

    fun setLiked(track: MusicTrack, liked: Boolean) {
        editLibrary { library.changeTrack(LIKED_MUSIC, track, liked) }
    }

    fun addToPlaylist(track: MusicTrack) {
        val shelves = library.shelves().filter { it.id != LIKED_MUSIC }
        host.choose("Adicionar à playlist", shelves.map { it.title } + "Criar playlist", -1) { choice ->
            val shelf = shelves.getOrNull(choice)
            if (shelf == null) createPlaylist(track)
            else editLibrary {
                library.changeTrack(shelf.id, track, true)
                host.toast("Adicionada a ${shelf.title}.")
            }
        }
    }

    private fun createPlaylist(track: MusicTrack? = null) {
        host.input("Nova playlist", "Nome da playlist", action = "Criar", limit = 60) { title ->
            editLibrary {
                val shelf = library.create(title, track)
                if (track != null) host.toast("Adicionada a ${shelf.title}.") else { opened = shelf.id; offset = 0 }
            }
        }
    }

    private fun editLibrary(change: () -> Unit) {
        runCatching(change).onFailure { host.toast(it.message ?: "Não consegui atualizar a playlist.") }
        render()
    }

    // ---------- What plays ----------

    private fun update() {
        if (disposed) return
        val mine = own.state
        val theirs = others.state
        outside = when {
            mine.playing || mine.loading -> false
            theirs.playing || theirs.loading -> true
            // Both in pause: the last that played stays, while it exists.
            outside -> theirs.track != null
            else -> mine.track == null && theirs.track != null
        }
        val now = if (outside) theirs else mine
        val previous = musicState
        musicState = now
        if (now.loading || now.track != previous.track || now.error.isNotBlank() || now.playing) awaiting = false
        playback = now.track?.let { Playback(it, now.playing, now.positionMs, now.seekable, now.previous, now.next, now.source) }
        cover(now.track)
        if (now.copy(positionMs = 0) != previous.copy(positionMs = 0)) {
            if (now.track == null && previous.track != null && tab == MusicTab.NOW) tab = MusicTab.SONGS
            render()
            host.desk?.musicChanged()
        }
        if (host.page == Page.CHAT && previous.error != now.error && now.error.isNotBlank()) host.toast(now.error)
    }

    private fun cover(track: MusicTrack?) {
        if (track != null && !track.own) {
            // An app may send the picture after the name of the song.
            coverOf = track.id
            if (artwork !== others.cover) { artwork = others.cover; host.desk?.artworkChanged(); if (active) showCover(artwork, fade = true) }
            return
        }
        val key = track?.id.orEmpty()
        if (key == coverOf) return
        coverOf = key
        artwork = null
        host.desk?.artworkChanged()
        if (track == null) return
        covers.execute {
            val picture = host.applicationContext.cover(track) ?: return@execute
            ui.post {
                if (disposed || coverOf != key) return@post
                artwork = picture
                host.desk?.artworkChanged()
                if (active) showCover(picture, fade = true)
            }
        }
    }

    // ---------- Screens ----------

    private fun render() {
        if (!active || disposed || host.page != Page.PLAYER || host.formOpen) return
        if (songs == null && canRead) own.songs { songs = it; render() }
        root.removeAllViews()
        if (tab == MusicTab.NOW && playback != null) return nowPlaying(musicState.loading, musicState.error) { go(MusicTab.SONGS) }
        browse()
    }

    private fun go(to: MusicTab) {
        tab = to
        opened = null
        query = ""
        offset = 0
        displayedTrack = ""
        render()
    }

    private fun browse() = with(root) {
        val shown = MusicTab.entries.filter { it != MusicTab.NOW || playback != null }
        val shelf = if (tab == MusicTab.SHELVES) opened?.let(library::shelf) else null
        val title = if (query.isNotEmpty()) "“$query”" else shelf?.title ?: opened ?: tab.title
        val name = shell("Música", title, shown.map { Section(it.icon(), it.title, it == tab) { go(it) } }) { back() }
        (name.layoutParams as android.widget.FrameLayout.LayoutParams).width = 340
        if (tab == MusicTab.SHELVES) {
            if (shelf == null) {
                corner("Nova playlist") { createPlaylist() }
                val shelves = library.shelves()
                val list = rows(SIDE, 84, WIDE, 396, shelves.size * 84 + 16)
                shelves.forEachIndexed { i, one ->
                    list.row(one.title, musicCount(one.tracks.size), i * 84, WIDE, icon = if (one.id == LIKED_MUSIC) br.com.lume.common.R.drawable.ic_music_heart
                        else br.com.lume.common.R.drawable.ic_music_library) { opened = one.id; offset = 0; render() }
                }
            } else tracks(shelf.tracks, "Nenhuma faixa", "Toque no + do player para guardar músicas aqui.") { track ->
                editLibrary { library.changeTrack(shelf.id, track, false) }
            }
            return@with
        }
        if (!canRead) {
            nothing(R.drawable.ic_music, "Suas músicas", "Permita o acesso para tocar os arquivos guardados neste aparelho.", SIDE, WIDE, 108)
            val w = fit("Permitir")
            button("Permitir", SIDE + (WIDE - w) / 2, 320, w) { allow() }
            return@with
        }
        val all = songs ?: return@with nothing(R.drawable.ic_music, "Procurando músicas…", "", SIDE, WIDE)
        if (tab == MusicTab.SONGS) corner("Buscar", role = Role.SECONDARY) {
            host.input("Buscar música", "Faixa, artista ou álbum", query, action = "Buscar", limit = 200) { query = it.trim(); offset = 0; render() }
        }.contentDescription = "Buscar música"
        val key: (MusicTrack) -> String = if (tab == MusicTab.ALBUMS) { t -> t.album.ifEmpty { "Sem álbum" } } else { t -> t.artist.ifEmpty { "Artista desconhecido" } }
        when {
            all.isEmpty() -> nothing(R.drawable.ic_music, "Nenhuma música no aparelho", "Copie arquivos para a pasta Music. Eles aparecem aqui.", SIDE, WIDE)
            query.isNotEmpty() -> tracks(all.matching(query), "Nada encontrado", "Tente só o nome da música ou do artista.")
            tab == MusicTab.SONGS -> tracks(all)
            opened != null -> tracks(all.filter { key(it) == opened })
            else -> {
                val groups = all.groupBy(key).toSortedMap(java.text.Collator.getInstance(pt)).toList()
                paged(groups) { (group, own), _, y ->
                    row(group, musicCount(own.size), y, WIDE, icon = tab.icon()) { opened = group; offset = 0; render() }
                }
            }
        }
    }

    private fun tracks(list: List<MusicTrack>, empty: String = "", hint: String = "", remove: ((MusicTrack) -> Unit)? = null) = with(root) {
        if (list.isEmpty()) return@with nothing(R.drawable.ic_music, empty, hint, SIDE, WIDE)
        if (remove != null || opened != null || query.isNotEmpty()) corner("Aleatório", role = Role.SECONDARY) { playTracks(list.shuffled(), 0) }
        paged(list) { track, index, y ->
            val now = playback?.track?.id == track.id
            val line = row(track.title, track.artist.ifEmpty { "Artista desconhecido" }, y, WIDE,
                icon = if (now) R.drawable.ic_volume_up else R.drawable.ic_play_arrow, taken = if (remove == null) 24 else 88) { playTracks(list, index) }
            if (remove != null) line.action(R.drawable.ic_delete_outline, "Remover faixa", WIDE - 68, 10, role = Role.QUIET) { remove(track) }
        }
    }

    /** A long list in parts, so hundreds of songs open at once. */
    private fun <T> paged(all: List<T>, draw: android.widget.FrameLayout.(T, Int, Int) -> Unit) = with(root) {
        offset = offset.coerceIn(0, (all.lastIndex / MUSIC_PAGE_SIZE) * MUSIC_PAGE_SIZE)
        val part = all.drop(offset).take(MUSIC_PAGE_SIZE)
        val more = all.size > MUSIC_PAGE_SIZE
        val list = rows(SIDE, 84, WIDE, 396, part.size * 84 + if (more) 88 else 16)
        part.forEachIndexed { i, one -> list.draw(one, offset + i, i * 84) }
        if (more) {
            val y = part.size * 84 + 8
            list.action(R.drawable.ic_prev_month, "Anteriores", 200, y) { offset -= MUSIC_PAGE_SIZE; render() }.usable(offset > 0)
            list.label("${offset + 1} a ${offset + part.size} de ${all.size}", Type.SUPPORT, 264, y, 120, 56, muted, center)
            list.action(R.drawable.ic_next_month, "Próximas", 392, y) { offset += MUSIC_PAGE_SIZE; render() }.usable(offset + MUSIC_PAGE_SIZE < all.size)
        }
    }

    private fun MusicTab.icon() = when (this) {
        MusicTab.NOW -> R.drawable.ic_play_arrow
        MusicTab.SONGS -> R.drawable.ic_music
        MusicTab.ARTISTS -> R.drawable.ic_mic
        MusicTab.ALBUMS -> R.drawable.ic_dashboard
        MusicTab.SHELVES -> br.com.lume.common.R.drawable.ic_music_library
    }
}
