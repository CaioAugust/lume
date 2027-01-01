package br.com.lume

import android.os.Handler
import android.os.Looper

/**
 * Music steps back while someone talks: from the wake word, through the request and the wait, until Lume
 * has finished answering. Only the song's own gain changes, so Lume's voice and the device volume stay
 * where they are, and "aumente o volume" works in the middle of it.
 */
object TalkOver {
    // The pauses between the request, the answer and the next turn are shorter than this.
    private const val RELEASE = 900L
    private val main = Handler(Looper.getMainLooper())
    private val talking = mutableSetOf<Any>()
    var active = false
        private set
    var listener: ((Boolean) -> Unit)? = null
    private val release = Runnable { set(false) }

    /** [who] talks, listens or thinks from the call with true until the one with false. On the main thread. */
    fun hold(who: Any, on: Boolean) {
        if (if (on) talking.add(who) else talking.remove(who)) {
            main.removeCallbacks(release)
            if (talking.isNotEmpty()) set(true) else main.postDelayed(release, RELEASE)
        }
    }
    private fun set(on: Boolean) {
        if (active == on) return
        active = on
        listener?.invoke(on)
    }
}
