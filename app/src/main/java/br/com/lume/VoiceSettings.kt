package br.com.lume

val micLevels = listOf("Baixa","Auto","Alta","Máxima")

fun MainActivity.voiceSettings() = with(root) {
    head("Voz e tom") { show(Page.SETTINGS) }
    val preview = corner("Ouvir exemplo", 868, Role.SECONDARY) {
        if (speech.active) speech.stop()
        else speech.say("Oi! Eu sou o Lume. Que bom ter você por aqui. Vamos começar?", "preview", true)
    }
    speech.onChange = { preview.text = if (speech.active) "Parar" else "Ouvir exemplo" }
    fun choose(key: String, n: Int) {
        prefs.edit().putInt(key, n).apply()
        show(Page.VOICES)
    }
    fun group(title: String, info: String, y: Int, options: List<String>, chosen: Int, pick: (Int) -> Unit) {
        val card = box(24, y, 912, 140, panel, 20)
        card.label(title, Type.STRONG, 24, 12, 864)
        card.label(info, Type.SUPPORT, 24, 40, 864, tint = muted)
        card.tabs(options, chosen, 24, 76, 864, stretch = true, h = SMALL, rest = Role.RAISED, pick = pick)
    }
    group("Voz", "Do Gemini, em português do Brasil.", 84, voices.map { (name, type) -> "$name · $type" }, speech.voice) { choose("geminiVoice", it) }
    group("Tom", "O jeito de ler as respostas.", 232, Tone.entries.map { it.title }, Tone.entries.indexOf(speech.tone)) { choose("tone", it) }
    label(if (!vault.ready) "Sem a chave do Gemini, o Lume fala com a voz do Android. Estas vozes precisam da chave, em Ajustes › IA e privacidade."
        else "Escolha o que ele lê em Ajustes › Voz e sons. A leitura gasta créditos do Gemini.",
        Type.SUPPORT, 48, 388, 864, 48, muted, lines = 2)
    Unit
}
