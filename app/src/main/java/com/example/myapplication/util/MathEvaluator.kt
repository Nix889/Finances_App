package com.example.myapplication.util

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
