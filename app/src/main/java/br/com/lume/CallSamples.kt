package br.com.lume

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Optional: the two seconds before each call, saved so the call model can be retrained with the
 * owner's voice and room, as treino/LEIA-ME.md explains. The lessons in Training always record;
 * the everyday calls only when turned on in Ajustes.
 * Kept in the app's own folder (Android/data/br.com.lume/files/chamadas), never uploaded.
 */
class CallSamples(private val context: Context) {
    private val ring = ByteArray(SECONDS * 32000)
    private var cursor = 0
    private var filled = false
    val enabled get() = Agenda(context).prefs.getBoolean(KEY, false)

    fun add(frame: ByteArray) {
        frame.copyInto(ring, cursor)
        cursor = (cursor + frame.size) % ring.size
        if (cursor == 0) filled = true
    }

    /** [kind]: "ativou" after a call, "quase" for a near miss, "chamada" and "parecida" in the lessons.
     *  [always]: the lessons record on purpose, whatever the everyday setting says, even before
     *  two seconds have been heard (the start is then silence). True when the file was written. */
    fun save(kind: String, score: Float, always: Boolean = false): Boolean {
        if (!always && (!enabled || !filled)) return false
        val folder = folder(context) ?: return false
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
        val out = ring.copyOfRange(cursor, ring.size) + ring.copyOfRange(0, cursor)
        return runCatching {
            File(folder, "$kind-$stamp-${(score * 100).toInt()}.pcm").writeBytes(out)
            folder.listFiles()?.sortedBy { it.lastModified() }?.dropLast(LIMIT)?.forEach { it.delete() }
        }.isSuccess
    }

    companion object {
        const val KEY = "saveCalls"
        private const val SECONDS = 2
        private const val LIMIT = 400
        fun folder(context: Context): File? = context.getExternalFilesDir("chamadas")?.apply { mkdirs() }
        fun count(context: Context) = folder(context)?.listFiles()?.size ?: 0
        /** Whether the lessons of Training were recorded. */
        fun taught(context: Context) = folder(context)?.list()?.any { it.startsWith("chamada-") } == true
        fun clear(context: Context) { folder(context)?.listFiles()?.forEach { it.delete() } }
    }
}
