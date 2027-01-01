package br.com.lume

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

const val LIKED_MUSIC = "liked"
const val MUSIC_PAGE_SIZE = 24
private const val MAX_SHELVES = 32
private const val MAX_TRACKS = 240
private val fileId = Regex("[0-9]{1,18}")

fun musicCount(count: Int) = if (count == 1) "1 faixa" else "$count faixas"

fun MusicTrack.musicJson(): JSONObject = JSONObject()
    .put("id", id).put("title", title.take(160)).put("artist", artist.take(120))
    .put("album", album.take(120)).put("durationMs", durationMs.coerceAtLeast(0))

fun musicTrack(data: JSONObject): MusicTrack {
    val id = data.getString("id")
    val title = data.getString("title").trim()
    require(id.matches(fileId) && title.isNotBlank())
    return MusicTrack(id, title.take(160), data.optString("artist").take(120),
        data.optString("album").take(120), data.optLong("durationMs").coerceAtLeast(0))
}

fun JSONArray.musicTracks(): List<MusicTrack> = (0 until length()).mapNotNull {
    optJSONObject(it)?.let { row -> runCatching { musicTrack(row) }.getOrNull() }
}

data class MusicShelf(val id: String, val title: String, val tracks: List<MusicTrack> = emptyList()) {
    fun summary() = JSONObject().put("id", id).put("title", title)

    internal fun withTrack(track: MusicTrack, present: Boolean): MusicShelf {
        val cleaned = musicTrack(track.musicJson())
        val alreadySaved = tracks.any { it.id == cleaned.id }
        if (present == alreadySaved) return this
        require(!present || tracks.size < MAX_TRACKS) { "Esta playlist está cheia." }
        val updated = if (!present) tracks.filterNot { it.id == cleaned.id }
            else if (id == LIKED_MUSIC) listOf(cleaned) + tracks else tracks + cleaned
        return copy(tracks = updated)
    }
}

class MusicLibrary(context: Context) {
    private val prefs = context.getSharedPreferences("music-library", Context.MODE_PRIVATE)
    private val likes = MusicShelf(LIKED_MUSIC, "Curtidas")
    private var shelves = load()

    private fun load(): List<MusicShelf> {
        val rows = runCatching { JSONArray(prefs.getString("shelves", "[]")) }.getOrDefault(JSONArray())
        val parsed = (0 until rows.length()).mapNotNull { index ->
            rows.optJSONObject(index)?.let { row ->
                val id = row.optString("id")
                val name = row.optString("title").trim()
                if (id.isBlank() || name.isBlank()) null
                else MusicShelf(id, name.take(60), row.optJSONArray("tracks")?.musicTracks().orEmpty()
                    .distinctBy { it.id }.take(MAX_TRACKS))
            }
        }.distinctBy { it.id }
        return listOf(parsed.firstOrNull { it.id == LIKED_MUSIC } ?: likes) +
            parsed.filter { it.id != LIKED_MUSIC }.take(MAX_SHELVES)
    }

    private fun save(updated: List<MusicShelf>) {
        if (updated == shelves) return
        prefs.edit().putString("shelves", JSONArray(updated.map {
            it.summary().put("tracks", JSONArray(it.tracks.map(MusicTrack::musicJson)))
        }).toString()).apply()
        shelves = updated
    }

    @Synchronized fun shelves(): List<MusicShelf> = shelves
    @Synchronized fun shelf(id: String): MusicShelf? = shelves.find { it.id == id }
    @Synchronized fun liked(id: String): Boolean = shelves.first().tracks.any { it.id == id }

    private fun name(title: String, except: String? = null): String {
        val clean = title.trim()
        require(clean.length in 1..60) { "Digite um nome com até 60 caracteres." }
        require(shelves.none { it.id != except && it.title.equals(clean, ignoreCase = true) }) { "Já existe uma playlist com esse nome." }
        return clean
    }

    @Synchronized fun create(title: String, track: MusicTrack? = null): MusicShelf {
        val clean = name(title)
        require(shelves.size <= MAX_SHELVES) { "Você atingiu o limite de playlists." }
        val shelf = MusicShelf(UUID.randomUUID().toString(), clean).let {
            if (track == null) it else it.withTrack(track, true)
        }
        save(shelves + shelf)
        return shelf
    }

    @Synchronized fun changeTrack(id: String, track: MusicTrack, present: Boolean) {
        require(shelves.any { it.id == id }) { "Playlist não encontrada." }
        save(shelves.map { if (it.id == id) it.withTrack(track, present) else it })
    }

    @Synchronized fun rename(id: String, title: String) {
        require(id != LIKED_MUSIC && shelves.any { it.id == id }) { "Playlist não encontrada." }
        val clean = name(title, id)
        save(shelves.map { if (it.id == id) it.copy(title = clean) else it })
    }

    @Synchronized fun remove(id: String) {
        require(id != LIKED_MUSIC) { "As curtidas não podem ser excluídas." }
        save(shelves.filterNot { it.id == id })
    }

}
