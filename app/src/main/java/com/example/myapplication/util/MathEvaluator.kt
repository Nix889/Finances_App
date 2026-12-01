package com.example.myapplication.util

/**
 * Rules for typing an amount expression on the keypad, so a wrong one cannot be built: no operator without
 * a number before it, one decimal point per number, at most [MAX_DECIMALS] decimals and [MAX_DIGITS] digits.
 */
object AmountInput {
    private const val OPERATORS = "+-*/"
    private const val MAX_DIGITS = 12
    private const val MAX_DECIMALS = 2
    private const val MAX_LENGTH = 40
    private val COMPLETE = Regex("""\d+(\.\d+)?([+\-*/]\d+(\.\d+)?)*""")
    private val DIVISOR = Regex("""/(\d+(\.\d+)?)""")

    /** The expression after pressing [key] (a digit, '.', or an operator), or null when that key is not allowed now. */
    fun append(current: String, key: Char): String? {
        val next = when {
            key in OPERATORS -> when {
                current.isEmpty() -> return null
                // A new operator replaces the last one (or the dangling decimal point).
                current.last() in OPERATORS || current.last() == '.' -> current.dropLast(1) + key
                else -> current + key
            }
            key == '.' -> {
                val number = lastNumber(current)
                when {
                    '.' in number -> return null
                    number.isEmpty() -> "${current}0."
                    else -> "$current."
                }
            }
            key.isDigit() -> {
                val number = lastNumber(current)
                when {
                    '.' in number && number.substringAfter('.').length >= MAX_DECIMALS -> return null
                    '.' !in number && number.length >= MAX_DIGITS -> return null
                    number == "0" -> current.dropLast(1) + key
                    else -> current + key
                }
            }
            else -> return null
        }
        return next.takeIf { it.length <= MAX_LENGTH }
    }

    /** True when [expression] is a finished calculation: numbers and operators in order, no division by zero. */
    fun isComplete(expression: String): Boolean {
        if (expression.isEmpty()) return true
        if (!COMPLETE.matches(expression)) return false
        return DIVISOR.findAll(expression).none { it.groupValues[1].toDouble() == 0.0 }
    }

    private fun lastNumber(expression: String) = expression.takeLastWhile { it !in OPERATORS }
}

object MathEvaluator {
    fun evaluate(expression: String): Double {
        try {
            if (expression.isBlank()) return 0.0
            val cleaned = expression.replace(",", ".").replace(" ", "")
            val tokens = tokenize(cleaned)
            val postfix = toPostfix(tokens)
            return evalPostfix(postfix)
        } catch (e: Exception) {
            return expression.toDoubleOrNull() ?: 0.0
        }
    }

    private fun tokenize(expr: String): List<String> {
        val tokens = mutableListOf<String>()
        var i = 0
        while (i < expr.length) {
            val c = expr[i]
            if (c.isDigit() || c == '.') {
                val sb = StringBuilder()
                while (i < expr.length && (expr[i].isDigit() || expr[i] == '.')) {
                    sb.append(expr[i])
                    i++
                }
                tokens.add(sb.toString())
            } else if (c == '+' || c == '-' || c == '*' || c == '/') {
                tokens.add(c.toString())
                i++
            } else {
                i++
            }
        }
        return tokens
    }

    private fun toPostfix(tokens: List<String>): List<String> {
        val output = mutableListOf<String>()
        val ops = mutableListOf<String>()
        val precedence = mapOf("+" to 1, "-" to 1, "*" to 2, "/" to 2)

        for (token in tokens) {
            if (token.toDoubleOrNull() != null) {
                output.add(token)
            } else if (precedence.containsKey(token)) {
                while (ops.isNotEmpty() && (precedence[ops.last()] ?: 0) >= (precedence[token] ?: 0)) {
                    output.add(ops.removeAt(ops.size - 1))
                }
                ops.add(token)
            }
        }
        while (ops.isNotEmpty()) {
            output.add(ops.removeAt(ops.size - 1))
        }
        return output
    }

    private fun evalPostfix(postfix: List<String>): Double {
        val stack = mutableListOf<Double>()
        for (token in postfix) {
            val num = token.toDoubleOrNull()
            if (num != null) {
                stack.add(num)
            } else if (stack.size >= 2) {
                val b = stack.removeAt(stack.size - 1)
                val a = stack.removeAt(stack.size - 1)
                val res = when (token) {
                    "+" -> a + b
                    "-" -> a - b
                    "*" -> a * b
                    "/" -> if (b != 0.0) a / b else 0.0
                    else -> 0.0
                }
                stack.add(res)
            }
        }
        return if (stack.isNotEmpty()) stack.last() else 0.0
    }
}
