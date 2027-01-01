package br.com.lume

import android.Manifest
import android.content.pm.PackageManager

/**
 * After a reply in Conversa, once it has been said: listen again without "Lume", or go home when
 * the user said goodbye. Two misunderstandings in a row or too many turns also stop it.
 */
fun MainActivity.continueConversation() {
    if (page != Page.CHAT || chatListening || busy || formOpen || pendingQuestion != null || !MainActivity.visible) return
    if (history.lastOrNull { it.user }?.let { endsConversation(it.message) } == true) { show(Page.HOME); return }
    if (!prefs.getBoolean("followUp", true) || followUps >= FOLLOW_UPS || confused >= 2 ||
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
    // A short pause so the end of the reply is not taken for the next request.
    root.postDelayed({
        if (page == Page.CHAT && !chatListening && !busy && !formOpen && !speech.active && pendingQuestion == null) {
            followUps++
            listen(followUp = true)
        }
    }, 400)
}
