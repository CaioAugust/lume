package br.com.lume

/** Back to where the pairing was opened: Ajustes, or the first use. */
fun MainActivity.leaveLink() = if (tour.linking) tour.linked() else show(Page.SETTINGS)

fun MainActivity.linkScreen(): Unit = with(root) {
    if (page != Page.LINK) return@with
    removeAllViews()
    if (tour.linking) {
        label("Lume Companion App", Type.TITLE, 24, 12, 640, 56)
        if (!link.paired || link.adding) corner("Agora não", role = Role.SECONDARY) { leaveLink() }
    } else head("Lume Companion App") { leaveLink() }
    val left = box(24, 84, 376, 372, panel, 20)
    val address = link.ip.ifEmpty { if (link.failure) "Falha de conexão" else "Wi-Fi local" }
    // Waiting for a phone: the QR replaces typing the address and the code.
    if ((!link.paired || link.adding) && link.pending.isBlank() && !link.failure && link.ip.isNotEmpty() && link.certificate.isNotEmpty()) {
        val card = left.box(68, 24, 240, 240, white, 20)
        card.place(QrCode(context, pairingLink(link.ip, link.certificate)), 12, 12, 216, 216)
        left.label("Escaneie no Companion", Type.STRONG, 0, 284, 376, align = center)
        left.label(address, Type.BODY, 0, 316, 376, tint = muted, align = center).digits()
    } else {
        left.place(Eyes(context, look(), if (link.paired) Mood.HAPPY else Mood.CURIOUS), 32, 32, 312, 180)
        left.label(if (link.paired) "${link.companions.all.size} de ${Companions.LIMIT} vinculados" else "Conectar Companion", Type.HEADLINE, 0, 240, 376, align = center)
        left.label(address, Type.BODY, 0, 280, 376, tint = muted, align = center).digits()
    }
    val x = 432
    val w = 504
    fun title(text: String, y: Int = 92) = label(text, Type.HEADLINE, x, y, w)
    fun text(value: String, y: Int = 132) = label(value, Type.BODY, x, y, w, 84, muted, android.view.Gravity.TOP, 3)
    when {
        link.failure -> {
            title("Sem conexão")
            text("Não consegui iniciar a conexão. Confira o Wi-Fi e tente de novo.")
            button("Tentar de novo", x, 384, fit("Tentar de novo", LARGE), LARGE) { link.resume() }
        }
        link.pending.isNotBlank() -> {
            title(link.pendingName)
            text("Quer se vincular ao Lume. Autorize se o mesmo código aparecer nele.")
            label(link.pending.take(6), Type.NUMBER, x - 2, 216, w)
            val yes = fit("Autorizar", LARGE)
            button("Autorizar", x, 384, yes, LARGE) { link.confirm(true) }
            button("Recusar", x + yes + 12, 384, fit("Recusar", LARGE), LARGE, Role.SECONDARY) { link.confirm(false) }
        }
        link.paired && !link.adding -> {
            for ((i, one) in link.companions.all.withIndex()) {
                val row = box(x, 84 + i * 58, w, 52, panel, 16)
                val off = row.fit("Desvincular", SMALL)
                row.label(one.name, Type.STRONG, 20, 0, w - off - 32, 52)
                row.button("Desvincular", w - 2 - off, 2, off, SMALL, Role.QUIET) { link.forget(one.hash) }.contentDescription = "Desvincular ${one.name}"
            }
            var next = x
            if (tour.linking) {
                val go = fit("Continuar", LARGE)
                button("Continuar", next, 384, go, LARGE) { leaveLink() }
                next += go + 12
            }
            if (!link.companions.full) button("Vincular outro", next, 384, fit("Vincular outro", LARGE), LARGE,
                if (tour.linking) Role.SECONDARY else Role.PRIMARY) { link.addCompanion() }
        }
        else -> {
            title("Abra o Companion")
            text("No celular ou no computador, na mesma rede Wi-Fi. Leia o QR ou digite o endereço e este código.")
            label(link.fingerprint.ifEmpty { "Preparando…" }, Type.CLOCK, x, 256, w)
            label("Confirme o vínculo nas duas telas.", Type.SUPPORT, x, 316, w, tint = muted)
        }
    }
}
