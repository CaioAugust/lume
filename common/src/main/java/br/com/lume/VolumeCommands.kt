package br.com.lume

/** A spoken change to the media volume, the stream that also carries Lume's own voice. */
sealed interface VolumeChange {
    /** "volume em 50%": a level from 0 to 100. */
    data class To(val percent: Int) : VolumeChange
    /** "aumente o volume" moves one step; "aumente o volume em 20%" moves that much. */
    data class Step(val up: Boolean, val percent: Int? = null) : VolumeChange
    /** "volume no mínimo": the quietest level that still makes sound. */
    object Lowest : VolumeChange
    /** "qual é o volume?" */
    object Check : VolumeChange
}

private const val raise = """(?:aumente|aumenta|aumentar|suba|sobe|subir|levante|levanta|levantar)"""
private const val lower = """(?:abaixe|abaixa|abaixar|diminua|diminui|diminuir|baixe|baixa|baixar|reduza|reduz|reduzir)"""
private const val put = """(?:coloque|coloca|colocar|bote|bota|botar|ponha|poe|por|deixe|deixa|deixar|mude|muda|mudar|ajuste|ajusta|ajustar|defina|define|definir|altere|altera|alterar|configure|configura|configurar)"""
private const val sound = """(?:o )?(?:volume|som)(?: (?:da musica|do lume(?: device)?|do device|do aparelho|do dispositivo))?"""
private val change = Regex("""^(?:($raise|$lower|$put) (?:mais |um pouco |1 pouco )?)?$sound""" +
    """(?: (?:(em|no|na|para|pra|a|ao|ate|pela) )?(?:o |a )?(?:(\d{1,3})%?|(maximo|minimo|metade|meio)))?$""")
private val louder = Regex("""^(?:(?:fale|fala)(?: ai)? |(?:o )?(?:volume|som) )?mais (alto|baixo)$""")
private val question = Regex("""^(?:qual (?:e )?o (?:volume|som)|(?:em )?quanto (?:esta|ta) o (?:volume|som)|(?:o )?volume)(?: atual| agora)?$""")

/** Reads volume phrases after [clean]: "aumente o volume", "volume em 10%", "volume no máximo". */
fun volumeCommand(text: String): Request? {
    val s = numerical(text.simple()).replace(Regex("""\s*(?:%|por cento)"""), "%").trim()
    if (question.matches(s)) return Request(Target.VOLUME, volume = VolumeChange.Check)
    louder.matchEntire(s)?.let { return Request(Target.VOLUME, volume = VolumeChange.Step(it.groupValues[1] == "alto")) }
    val match = change.matchEntire(s) ?: return null
    val (verb, preposition, number, word) = match.destructured
    if (verb.isEmpty() && preposition.isEmpty() && number.isEmpty() && word.isEmpty()) return null
    val up = Regex("^$raise$").matches(verb)
    val down = Regex("^$lower$").matches(verb)
    val volume = when {
        word == "maximo" -> VolumeChange.To(100)
        word == "minimo" -> VolumeChange.Lowest
        word == "metade" || word == "meio" -> VolumeChange.To(50)
        number.isNotEmpty() -> {
            val percent = number.toInt()
            if (percent > 100) return Request(Target.HELP, prompt = "O volume vai de 0 a 100%. Diga, por exemplo, “volume em 50%”.")
            // "Aumente o volume em 20%" moves it; "aumente o volume para 80%" and "volume em 30%" set it.
            if ((up || down) && preposition == "em") VolumeChange.Step(up, percent) else VolumeChange.To(percent)
        }
        up || down -> VolumeChange.Step(up)
        else -> return null
    }
    return Request(Target.VOLUME, volume = volume)
}

/** The level a change lands on, in steps of a stream that runs from 0 to [max]. */
fun volumeLevel(change: VolumeChange, current: Int, max: Int): Int = when (change) {
    is VolumeChange.To -> if (change.percent == 0) 0 else maxOf(1, (change.percent * max + 50) / 100)
    is VolumeChange.Step -> {
        val steps = change.percent?.let { maxOf(1, (it * max + 50) / 100) } ?: 1
        current + if (change.up) steps else -steps
    }
    VolumeChange.Lowest -> 1
    VolumeChange.Check -> current
}.coerceIn(0, max)

fun volumeSpeech(change: VolumeChange, current: Int, level: Int, max: Int): String {
    val percent = (100 * level + max / 2) / max
    return when {
        change is VolumeChange.Check -> if (level == 0) "O som está desligado." else "O volume está em $percent%."
        change is VolumeChange.Step && level == current -> if (change.up) "O volume já está no máximo." else "O som já está desligado."
        level == 0 -> "Som desligado."
        level == max -> "Volume no máximo."
        change is VolumeChange.Lowest -> "Volume no mínimo."
        change is VolumeChange.To -> "Volume em ${change.percent}%."
        else -> "Volume em $percent%."
    }
}
