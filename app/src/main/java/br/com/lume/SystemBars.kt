package br.com.lume

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.view.Window

/**
 * Keeps Android's bars out of reach while Lume is on screen: the shade does not open and the buttons do not appear.
 * Only works where Lume OS grants STATUS_BAR. Elsewhere the bars are just hidden, as Android allows any app to do.
 * Android drops the lock by itself if Lume closes, so the person is never left without buttons.
 */
class SystemBars(private val window: Window) {
    private val context: Context = window.context
    @SuppressLint("WrongConstant")
    private val service = context.getSystemService("statusbar")
    private val allowed = context.checkSelfPermission("android.permission.STATUS_BAR") == PackageManager.PERMISSION_GRANTED
    private var current = 0

    /**
     * Says it on the window too. Android only explains how to leave the full screen, in a notice over the first
     * thing Lume shows, when there are buttons to bring back.
     */
    @Suppress("DEPRECATION")
    fun quiet(typing: Boolean = false) {
        if (!allowed) return
        val all = BACK or HOME or RECENT
        val flags = if (typing) all and BACK.inv() else all
        val now = window.decorView.systemUiVisibility
        val next = now and all.inv() or flags
        if (next != now) window.decorView.systemUiVisibility = next
    }

    /** While typing, the back button stays, because it is what closes the keyboard. */
    fun lock(typing: Boolean) { quiet(typing); apply(if (typing) LOCK and BACK.inv() else LOCK) }
    fun release() = apply(0)

    private fun apply(what: Int) {
        if (!allowed || what == current) return
        runCatching { service.javaClass.getMethod("disable", Int::class.javaPrimitiveType).invoke(service, what) }
            .onSuccess { current = what }
            .onFailure { android.util.Log.w("Lume", "System bars", it) }
    }

    private companion object {
        // StatusBarManager.DISABLE_*
        const val BACK = 0x00400000
        const val HOME = 0x00200000
        const val RECENT = 0x01000000
        const val LOCK = 0x00010000 or 0x00020000 or 0x00100000 or 0x00200000 or BACK or 0x00800000 or 0x01000000 or 0x02000000
    }
}
