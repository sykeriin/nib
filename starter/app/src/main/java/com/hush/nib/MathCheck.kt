package com.hush.nib

import kotlin.math.abs

/** a*x + b */
data class Linear(val a: Double, val b: Double)

/** Reads sums like 3(x-2)+4 with one unknown, x. Throws IllegalArgumentException on anything else. */
class LinearParser(text: String) {
    private val s = text.replace(" ", "").replace('−', '-').replace('×', '*').lowercase()
    private var i = 0

    fun parse(): Linear {
        val v = sum()
        require(i == s.length) { "Can't read '${s.substring(i)}'" }
        return v
    }

    private fun sum(): Linear {
        var v = product()
        while (i < s.length && (s[i] == '+' || s[i] == '-')) {
            val sign = if (s[i++] == '+') 1 else -1
            val r = product()
            v = Linear(v.a + sign * r.a, v.b + sign * r.b)
        }
        return v
    }

    private fun product(): Linear {
        var v = factor()
        while (i < s.length && (s[i] == '*' || s[i] == '/' || s[i] == '(' || s[i] == 'x' || s[i].isDigit())) {
            val divide = s[i] == '/'
            if (s[i] == '*' || s[i] == '/') i++
            val r = factor()
            v = if (divide) {
                require(r.a == 0.0 && r.b != 0.0) { "Can't divide by that" }
                Linear(v.a / r.b, v.b / r.b)
            } else {
                require(v.a == 0.0 || r.a == 0.0) { "x squared isn't supported" }
                Linear(v.a * r.b + r.a * v.b, v.b * r.b)
            }
        }
        return v
    }

    private fun factor(): Linear {
        require(i < s.length) { "The line ends too early" }
        if (s[i] == '-') { i++; val r = factor(); return Linear(-r.a, -r.b) }
        if (s[i] == 'x') { i++; return Linear(1.0, 0.0) }
        if (s[i] == '(') {
            i++
            val v = sum()
            require(i < s.length && s[i] == ')') { "Missing )" }
            i++
            return v
        }
        val start = i
        while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
        require(i > start) { "Can't read '${s[i]}'" }
        return Linear(0.0, s.substring(start, i).toDouble())
    }
}

/** The value of x that makes this line true. */
fun solve(line: String): Double {
    val sides = line.split("=")
    require(sides.size == 2) { "Need exactly one =" }
    val l = LinearParser(sides[0]).parse()
    val r = LinearParser(sides[1]).parse()
    require(abs(l.a - r.a) > 1e-9) { "No single answer" }
    return (r.b - l.b) / (l.a - r.a)
}

/** Index (in the list given) of the first line that doesn't follow from the one above it, or null if all is well. Blank lines are skipped. */
fun firstSlip(lines: List<String>): Int? {
    val real = lines.withIndex().filter { it.value.isNotBlank() }
    val answers = real.map { solve(it.value) }
    return (1 until answers.size).firstOrNull { abs(answers[it] - answers[it - 1]) > 1e-6 }?.let { real[it].index }
}

enum class SlipKind { BRACKET, DIVISION, SIGN, OTHER }

/** Looks at the line above the slip, so the hint can ask about the right thing. */
fun slipKind(before: String): SlipKind = when {
    before.contains('(') -> SlipKind.BRACKET
    before.contains('/') -> SlipKind.DIVISION
    before.contains('-') || before.contains('−') -> SlipKind.SIGN
    else -> SlipKind.OTHER
}

/** Ready-made hints are questions about the circled line. They can't leak the fix because they never contain it. */
fun hintFor(kind: SlipKind): Int = when (kind) {
    SlipKind.BRACKET -> R.string.hint_bracket
    SlipKind.DIVISION -> R.string.hint_division
    SlipKind.SIGN -> R.string.hint_sign
    SlipKind.OTHER -> R.string.hint_other
}
