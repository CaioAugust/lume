package br.com.lume

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context

// A launcher can be relaunched immediately after a native crash. Only react to an
// abnormal exit of our main process during startup, never to Home, an update, a
// normal force-stop or a failure in the isolated voice/WebView processes.
internal object StartupGuard {
    private const val PREFIX = "lume-start:"
    private var recovery: Boolean? = null

    fun begin(context: Context): Boolean {
        recovery?.let { return it }
        val manager = context.getSystemService(ActivityManager::class.java)
        val previous = runCatching {
            manager.getHistoricalProcessExitReasons(context.packageName, 0, 8)
                .firstOrNull { it.processName == context.packageName }
        }.getOrNull()
        val safe = previous != null && needsRecovery(previous.reason, previous.timestamp,
            previous.processStateSummary?.decodeToString())
        recovery = safe
        runCatching { manager.setProcessStateSummary((PREFIX + now()).encodeToByteArray()) }
        return safe
    }

    internal fun needsRecovery(reason: Int, exited: Long, marker: String?): Boolean {
        if (marker == null || !marker.startsWith(PREFIX)) return false
        val started = marker.removePrefix(PREFIX).toLongOrNull() ?: return false
        if (exited - started !in 0L..30000L) return false
        return when (reason) {
            ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_LOW_MEMORY -> true
            else -> false
        }
    }
}
