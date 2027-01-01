package br.com.lume.agent

/** The result of a task, line by line, as the screen draws it. The AI is told these marks in [instructions]. */
sealed interface Block {
    data class Heading(val text: String) : Block
    data class Text(val text: String) : Block
    data class Item(val text: String) : Block
    data class Step(val number: Int, val text: String) : Block
    data class Hour(val time: String, val text: String) : Block
    data class Option(val name: String, val value: String, val why: String, val best: Boolean) : Block
    data class Tip(val text: String) : Block
}

private val time = Regex("""^(\d{1,2})(?::(\d{2})|h(\d{2})?)$""")
private val step = Regex("""^(\d{1,2})[.)]\s+(.+)$""")

/** The AI is asked for plain text; the marks of markdown that still come are taken off. */
fun plain(text: String) = text.trim().lines().map { it.trim() }.filterNot { it.matches(Regex("""\|?[\s:|-]*---[\s:|-]*""")) }.joinToString("\n") { line ->
    var s = line.replace(Regex("""\*\*(.+?)\*\*"""), "$1").replace(Regex("""\[([^\]]+)]\((?:https?://[^)]+)\)"""), "$1")
    if (s.startsWith("#")) s = "## " + s.trimStart('#').trim()
    if ('|' in s) s = s.trim('|').trim()
    // In a comparison the asterisk marks the best option; anywhere else it is an item.
    s.replace(Regex(if ('|' in s) """^[-•]\s+""" else """^[-*]\s+"""), if ('|' in s) "" else "• ")
}.replace(Regex("\n{3,}"), "\n\n")

fun blocks(text: String): List<Block> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
    val cells = line.removePrefix("* ").removePrefix("• ").split('|').map { it.trim() }.filter { it.isNotEmpty() }
    val hour = time.matchEntire(cells.first())
    val numbered = step.matchEntire(line)
    when {
        line.startsWith("## ") -> Block.Heading(line.drop(3).trimEnd(':'))
        line.startsWith("> ") -> Block.Tip(line.drop(2))
        cells.size > 1 && hour != null -> Block.Hour("%02d:%s".format(hour.groupValues[1].toInt(), hour.groupValues[2].ifEmpty { hour.groupValues[3] }.ifEmpty { "00" }), cells.drop(1).joinToString(". "))
        cells.size > 1 -> Block.Option(cells[0], cells[1], cells.drop(2).joinToString(". "), line.startsWith("* "))
        line.startsWith("• ") -> Block.Item(line.drop(2))
        numbered != null -> Block.Step(numbered.groupValues[1].toInt(), numbered.groupValues[2])
        else -> Block.Text(line.replace("|", " "))
    }
}

/** What can be ticked off, for a checklist: the items and steps, without what was only said about them. */
fun checkable(text: String): List<String> = blocks(text).mapNotNull { when (it) { is Block.Item -> it.text; is Block.Step -> it.text; is Block.Hour -> "${it.time} ${it.text}"; else -> null } }.map { it.take(100) }.take(40)
