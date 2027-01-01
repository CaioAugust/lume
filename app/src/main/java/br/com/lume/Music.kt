package br.com.lume

fun MainActivity.handleMusic(request: Request) {
    if (request.target == Target.MUSIC_CONTROL) {
        if (page == Page.LISTEN) show(listenFrom)
        player.voiceControl(request.value)
        return
    }
    if (request.target == Target.LIKED) return player.playLiked(request.value == "shuffle")
    if (request.value.isNotBlank()) player.requestMusic(request.value, request.target == Target.PLAY) else openPlayer()
}

fun MainActivity.openPlayer() {
    player.open(if (page == Page.MUSIC) Page.MUSIC else Page.HOME)
}

fun MainActivity.music() {
    player.open(appsReturn)
}
