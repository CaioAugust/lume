package br.com.lume

private val playVerb = Regex("""^(?:toque|toca|tocar|reproduza|reproduzir|quero ouvir|bote para tocar|coloque para tocar)(?: |$)""")
private val putMusic = Regex("""^(?:coloque|coloca|bota|bote|poe) """)
private val searchVerb = Regex("""^(?:pesquise|pesquisa|busque|busca|procure|procura|buscar) """)
private val musicNoun = Regex("""^(?:(?:uma|a) )?(?:musica|cancao|faixa|playlist)(?: |$)""")
private val artistArticle = Regex("""^(?:do|da|de|dos|das) """)
private val likedSongs = """(?:(?:musicas?|faixas?|cancoes) (?:mais )?(?:curtidas?|favoritas?|(?:de )?que (?:eu )?(?:ja )?(?:curti|gostei|favoritei|marquei))|curtidas|favoritas)"""
private val likedMusic = Regex("""(?:(?:toque|toca|tocar|reproduza|reproduzir|quero ouvir|ouvir|coloque|coloca|bota|bote|poe)(?: para tocar)? )?""" +
    """(?:(?:todas |as |a |minhas? |meus? )*(?:playlist|lista) (?:de |das |com |com as )?)?(?:todas |as |a |minhas? )*$likedSongs""" +
    """( (?:em (?:ordem |modo )?aleatori[ao]|(?:em )?ordem aleatoria|no (?:modo )?aleatorio|aleatoriamente|embaralhad[ao]s?|misturad[ao]s?))?""")
private val musicControls = listOf(
    "next" to Regex("""(?:(?:a )?proxima(?: (?:musica|faixa|cancao))?|(?:avance|avanca|avancar|pule|pula|pular|passe|passa|passar)(?:(?: (?:para|pra))? (?:a )?(?:(?:proxima )?(?:musica|faixa|cancao)|proxima))?)"""),
    "previous" to Regex("""(?:(?:a )?(?:musica|faixa|cancao) anterior|anterior|(?:retroceda|retrocede|retroceder|volte|volta|voltar)(?:(?: (?:para|pra))? (?:a )?(?:musica |faixa |cancao )?anterior| (?:a )?(?:musica|faixa))?)"""),
    "stop" to Regex("""(?:pare|para|parar|interrompa|interrompe|interromper) (?:de tocar|(?:a )?(?:musica|faixa|reproducao)|(?:o )?som)(?: (?:a )?musica)?"""),
    "pause" to Regex("""(?:pause|pausa|pausar) (?:a )?(?:musica|faixa|reproducao)"""),
    "play" to Regex("""(?:continue|continua|continuar|retome|retoma|retomar|despause|despausa) (?:a )?(?:musica|faixa|reproducao)""")
)

fun musicCommand(text: String): Request? {
    var value = text.trim()
    // Match accents case-insensitively, but search with the original spelling.
    fun strip(regex: Regex): Boolean {
        val normalized = value.simple()
        if (normalized.length != value.length) return false
        val match = regex.find(normalized) ?: return false
        value = value.removeRange(match.range).trim()
        return true
    }
    val normalized = value.simple()
    musicControls.firstOrNull { (_, pattern) -> pattern.matches(normalized) }?.let { (control, _) ->
        return Request(Target.MUSIC_CONTROL, value = control)
    }
    // The hearts of the player are a list of the Lume's own, never a search.
    likedMusic.matchEntire(normalized.trimEnd('.', '!', '?'))?.let {
        return Request(Target.LIKED, value = if (it.groupValues[1].isNotEmpty()) "shuffle" else "")
    }
    val action = when {
        strip(playVerb) -> Target.PLAY
        strip(searchVerb) -> Target.FIND_MUSIC
        strip(putMusic) && musicNoun.containsMatchIn(value.simple()) -> Target.PLAY
        musicNoun.containsMatchIn(value.simple()) -> Target.PLAY
        else -> return null
    }
    if (action == Target.FIND_MUSIC && !musicNoun.containsMatchIn(value.simple())) return null
    if (strip(musicNoun)) strip(artistArticle)
    if (value.isEmpty()) return Request(Target.MUSIC)
    if (Regex("""^(?:um |o )?(?:timer|alarme|despertador|lembrete|cronometro)\b""").containsMatchIn(value.simple())) return null
    return Request(action, value = value.take(200))
}
