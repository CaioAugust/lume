package br.com.lume

import org.json.JSONArray
import org.json.JSONObject

/** A phone or a computer allowed to control Lume. [hash] is of its key, never the key itself. */
data class PairedApp(val hash: String, val name: String)

/** The paired Companions, up to [LIMIT]. The app says what it runs on, so there is one way to pair them all. */
data class Companions(val all: List<PairedApp> = emptyList()) {
    val full get() = all.size >= LIMIT
    operator fun contains(hash: String) = all.any { it.hash == hash }

    /** Two with the same name get a number, so one can tell which to remove. */
    fun with(hash: String, name: String): Companions {
        if (full || hash in this) return this
        val names = all.map { it.name }
        val free = if (name !in names) name else (2..LIMIT + 1).map { "$name $it" }.first { it !in names }
        return Companions(all + PairedApp(hash, free))
    }
    fun without(hash: String) = Companions(all.filter { it.hash != hash })

    fun save(): String = JSONArray(all.map { JSONObject().put("hash", it.hash).put("name", it.name) }).toString()

    companion object {
        const val LIMIT = 5
        fun read(text: String?): Companions = runCatching {
            val list = JSONArray(text ?: "[]")
            Companions((0 until list.length()).map { list.getJSONObject(it) }.map { PairedApp(it.getString("hash"), it.getString("name")) }.take(LIMIT))
        }.getOrDefault(Companions())

        /** What the app says about itself. One from before this version only says when it is a Mac. */
        fun nameOf(kind: String, name: String): String {
            val said = name.filter { !it.isISOControl() }.trim().take(24)
            return said.ifEmpty { if (kind == "mac") "Mac" else "Celular" }
        }
    }
}
