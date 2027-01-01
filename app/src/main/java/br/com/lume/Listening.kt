package br.com.lume

fun MainActivity.listenLevel(value: Float) {
    if (page == Page.LISTEN) desk?.level(value)
    else if (chatListening) {
        root.findViewWithTag<ListeningGlow>("glow")?.level = value
        reactions.face?.voice = value
    }
}
