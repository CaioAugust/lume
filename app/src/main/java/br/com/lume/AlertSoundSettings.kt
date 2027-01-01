package br.com.lume

private fun fadeLabel(ms: Int) = when (ms) {
    0 -> "Direto"
    500 -> "0,5 s"
    in 1..999 -> "$ms ms"
    else -> "${ms / 1000} s"
}

fun MainActivity.alertSoundSettings() = with(root) {
    head("Toques") { show(Page.SETTINGS) }
    val kind = alertSoundKind
    val profile = kind.profile(prefs)
    fun save(next: AlertSoundProfile) {
        alertPlayback.stopPreview()
        kind.save(prefs, next)
        show(Page.ALERT_SOUNDS)
    }
    tabs(AlertSoundKind.entries.map { it.title }, AlertSoundKind.entries.indexOf(kind), 24, 84, 912, stretch = true) {
        alertPlayback.stopPreview()
        alertSoundKind = AlertSoundKind.entries[it]
        show(Page.ALERT_SOUNDS)
    }
    fun group(title: String, x: Int, y: Int, w: Int, options: List<String>, chosen: Int, pick: (Int) -> Unit) {
        val card = box(x, y, w, 112, panel, 20)
        card.label(title, Type.STRONG, 24, 12, w - 48)
        card.tabs(options, chosen, 16, 52, w - 32, stretch = true, h = SMALL, rest = Role.RAISED, pick = pick)
    }
    group("Estilo de som", 24, 156, 912, kind.styles.map { it.title }, kind.styles.indexOf(profile.style)) { save(profile.copy(style = kind.styles[it])) }
    group("Volume sobe em", 24, 276, 452, kind.fades.map(::fadeLabel), kind.fades.indexOf(profile.fadeIn)) { save(profile.copy(fadeIn = kind.fades[it])) }
    group("Volume desce em", 484, 276, 452, kind.fades.map(::fadeLabel), kind.fades.indexOf(profile.fadeOut)) { save(profile.copy(fadeOut = kind.fades[it])) }
    val w = maxOf(fit("Ouvir prévia"), fit("Parar prévia"))
    lateinit var preview: android.widget.TextView
    preview = button("Ouvir prévia", (960 - w) / 2, 404, w, role = Role.SECONDARY) {
        if (alertPlayback.previewing) alertPlayback.stopPreview()
        else {
            preview.text = "Parar prévia"
            alertPlayback.preview(kind, profile) { preview.text = "Ouvir prévia" }
        }
    }
    Unit
}
