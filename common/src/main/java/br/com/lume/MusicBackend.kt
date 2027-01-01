package br.com.lume

/** A song. [id] is the one Android gives to a file of the device, or starts with "app:" when another app plays it. */
data class MusicTrack(val id: String, val title: String, val artist: String, val album: String, val durationMs: Long) {
    /** Only a file of the device can be kept in a playlist. */
    val own get() = !id.startsWith("app:")
}

data class MusicState(
    val track: MusicTrack? = null,
    val positionMs: Long = 0L,
    val playing: Boolean = false,
    val loading: Boolean = false,
    val seekable: Boolean = false,
    val queue: List<MusicTrack> = emptyList(),
    val index: Int = -1,
    val error: String = "",
    /** The name of the app that plays, or empty for Lume itself. */
    val source: String = "",
    val previous: Boolean = index > 0,
    val next: Boolean = index + 1 in queue.indices
)

/** The songs that answer to what someone asked for, the best first. Every word has to be in the title, artist or album. */
fun List<MusicTrack>.matching(query: String): List<MusicTrack> {
    val wanted = query.simple().trim()
    val words = wanted.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in small }
    if (words.isEmpty()) return emptyList()
    return mapNotNull { track ->
        val title = track.title.simple()
        val artist = track.artist.simple()
        val all = "$title $artist ${track.album.simple()}"
        if (words.any { it !in all }) return@mapNotNull null
        track to when {
            title == wanted -> 0
            artist == wanted -> 1
            title.startsWith(wanted) -> 2
            words.all { it in title } -> 3
            words.all { it in artist } -> 4
            else -> 5
        }
    }.sortedBy { it.second }.map { it.first }
}
private val small = setOf("a", "o", "as", "os", "de", "do", "da", "dos", "das", "e")
