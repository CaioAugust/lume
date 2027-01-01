package br.com.lume.agent

import kotlin.math.abs
import kotlin.math.pow

/** Works out a sum such as "(129.90*3)*1.1" or "250*12%". Throws when it is not one. */
fun calculate(text: String): Double {
    val s = text.replace(" ", "").replace("×", "*").replace("÷", "/").replace("−", "-").replace(',', '.')
    require(s.length in 1..200) { "A conta está vazia ou longa demais." }
    var at = 0
    fun eat(c: Char) = (at < s.length && s[at] == c).also { if (it) at++ }
    lateinit var sum: () -> Double
    fun one(): Double {
        if (eat('-')) return -one()
        if (eat('+')) return one()
        var value = if (eat('(')) sum().also { require(eat(')')) { "Falta fechar um parêntese." } } else {
            val start = at
            while (at < s.length && (s[at].isDigit() || s[at] == '.')) at++
            requireNotNull(s.substring(start, at).toDoubleOrNull()) { "Não entendi a conta perto de “${s.drop(start).take(8)}”." }
        }
        while (eat('%')) value /= 100
        // The power belongs to what comes right before it, and is read from right to left.
        return if (eat('^')) value.pow(one()) else value
    }
    fun product(): Double {
        var value = one()
        while (true) value = if (eat('*')) value * one() else if (eat('/')) value / one() else return value
    }
    var depth = 0
    sum = {
        require(++depth < 40) { "A conta tem parênteses demais." }
        var value = product()
        while (true) value = if (eat('+')) value + product() else if (eat('-')) value - product() else break
        depth--
        value
    }
    val value = sum()
    require(at == s.length) { "Não entendi a conta perto de “${s.drop(at).take(8)}”." }
    require(value.isFinite()) { "Essa conta não tem resultado." }
    return value
}

/** Up to six decimals, without zeros at the end, as it is written in Brazil. */
fun figure(value: Double): String = java.text.DecimalFormat("#,##0.######", java.text.DecimalFormatSymbols(br)).format(if (abs(value) < 5e-7) 0.0 else value)
