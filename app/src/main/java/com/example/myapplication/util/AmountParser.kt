package com.example.myapplication.util

private val PLAIN_NUMBER = Regex("""\d+(\.\d+)?""")

/**
 * Parses an amount typed by the user. Accepts `12.5` and `12,5`; when both separators appear the
 * last one is the decimal point and the other one is grouping (`1.234,50`, `1,234.50`).
 * Returns null for anything that is not a plain number (empty, letters, exponents, `NaN`,
 * several decimal points) and for negatives unless [allowNegative]. The result is rounded to cents.
 */
fun parseAmountOrNull(text: String, allowNegative: Boolean = false): Double? {
    var s = text.filterNot { it.isWhitespace() || it == ' ' }
    if (s.isEmpty()) return null

    var negative = false
    if (s.startsWith("-")) {
        if (!allowNegative) return null
        negative = true
        s = s.substring(1)
    }

    val lastDot = s.lastIndexOf('.')
    val lastComma = s.lastIndexOf(',')
    val normalized = when {
        lastDot >= 0 && lastComma >= 0 -> {
            val decimalIsDot = lastDot > lastComma
            val grouping = if (decimalIsDot) ',' else '.'
            val decimal = if (decimalIsDot) '.' else ','
            // The grouping separator must not appear after the decimal one.
            if (s.lastIndexOf(grouping) > s.lastIndexOf(decimal)) return null
            s.replace(grouping.toString(), "").replace(decimal, '.')
        }
        lastComma >= 0 -> s.replace(',', '.')
        else -> s
    }
    if (!PLAIN_NUMBER.matches(normalized)) return null
    val value = normalized.toDoubleOrNull() ?: return null
    return (if (negative) -value else value).round()
}

/**
 * The text a typed amount field may hold after [raw] was entered: digits and one decimal point, with ',' read
 * as '.', and a leading '-' when [allowNegative]. Null when [raw] must be rejected.
 */
fun sanitizeAmountInput(raw: String, allowNegative: Boolean = false): String? {
    val text = raw.replace(',', '.')
    val body = if (allowNegative && text.startsWith("-")) text.drop(1) else text
    if (body.any { !it.isDigit() && it != '.' } || body.count { it == '.' } > 1) return null
    return text
}

/** Text for pre-filling an amount field: `1200` or `12.5`, never `1200.0`. */
fun formatAmountInput(value: Double): String {
    val rounded = value.round()
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
}
