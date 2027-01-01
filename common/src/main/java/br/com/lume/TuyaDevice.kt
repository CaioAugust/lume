package br.com.lume

const val SMART_HOME_ENABLED = false
const val SMART_HOME_PAUSED = "O controle da casa inteligente está desativado por enquanto."

data class TuyaPower(val name: String, val on: Boolean)

private val powerWords = Regex("""^(ligue|liga|ligar|acenda|acende|acender|desligue|desliga|desligar|apague|apaga|apagar) (.+)$""")
private val smartDeviceWords = Regex("""^(?:luz(?:es)?|lampadas?|tomadas?|interruptor(?:es)?|abajur(?:es)?|ventilador(?:es)?|refletores?|dispositivos? tuya)\b""")
private val deviceArticle = Regex("""^(?:(?:o|a|os|as|um|uma|meu|minha|meus|minhas) )+""")
private val deviceIdPattern = Regex("[A-Za-z0-9_-]{4,96}")

fun isTuyaDeviceId(id: String) = deviceIdPattern.matches(id)

fun tuyaAlias(name: String) = name.simple().replace(Regex("""[^a-z0-9 ]+"""), " ")
    .trim().replace(Regex(""" +"""), " ").replace(deviceArticle, "")

fun tuyaPowerCommand(normalized: String, names: Set<String>): TuyaPower? {
    val match = powerWords.matchEntire(normalized) ?: return null
    val (verb, subject) = match.destructured
    val name = tuyaAlias(subject)
    if (name !in names && !smartDeviceWords.containsMatchIn(name)) return null
    return TuyaPower(name, verb.startsWith("lig") || verb.startsWith("acend"))
}

