package com.example.data.runtime

import kotlin.math.PI
import kotlin.math.E
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Safe recursive-descent math expression evaluator (no eval/ScriptEngine).
 * Supports + - * / ^ % ( ), unary +/-, constants (pi, e), and common math functions.
 */
object SafeMathEvaluator {
    fun evaluate(input: String): Double {
        val cleaned = input.trim().lowercase()
            .replace("×", "*")
            .replace("÷", "/")
            .replace(",", "")
        require(cleaned.isNotEmpty()) { "Expression is empty." }
        return Parser(cleaned).parse()
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun parse(): Double {
            val value = parseExpression()
            skipWhitespace()
            if (pos < src.length) {
                throw IllegalArgumentException("Unexpected character '${src[pos]}' at position $pos")
            }
            return value
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun eat(ch: Char): Boolean {
            skipWhitespace()
            if (pos < src.length && src[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parsePower()
            while (true) {
                x = when {
                    eat('*') -> x * parsePower()
                    eat('/') -> {
                        val d = parsePower()
                        require(d != 0.0) { "Division by zero." }
                        x / d
                    }
                    eat('%') -> {
                        val d = parsePower()
                        require(d != 0.0) { "Modulo by zero." }
                        x % d
                    }
                    else -> return x
                }
            }
        }

        private fun parsePower(): Double {
            val base = parseUnary()
            return if (eat('^')) base.pow(parsePower()) else base
        }

        private fun parseUnary(): Double = when {
            eat('+') -> parseUnary()
            eat('-') -> -parseUnary()
            else -> parsePrimary()
        }

        private fun parsePrimary(): Double {
            skipWhitespace()
            if (eat('(')) {
                val x = parseExpression()
                require(eat(')')) { "Missing closing parenthesis ')'." }
                return x
            }
            val start = pos
            if (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) {
                while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
                return src.substring(start, pos).toDoubleOrNull()
                    ?: throw IllegalArgumentException("Invalid number near index $start")
            }
            if (pos < src.length && src[pos].isLetter()) {
                while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
                val name = src.substring(start, pos)
                if (name == "pi") return PI
                if (name == "e") return E
                require(eat('(')) { "Unknown identifier '$name'." }
                val arg = parseExpression()
                require(eat(')')) { "Missing ')' after function '$name'." }
                return when (name) {
                    "sqrt" -> sqrt(arg)
                    "abs" -> abs(arg)
                    "sin" -> sin(Math.toRadians(arg))
                    "cos" -> cos(Math.toRadians(arg))
                    "tan" -> tan(Math.toRadians(arg))
                    "log", "log10" -> log10(arg)
                    "ln" -> ln(arg)
                    "round" -> round(arg)
                    "floor" -> floor(arg)
                    "ceil" -> ceil(arg)
                    else -> throw IllegalArgumentException("Unsupported function '$name'.")
                }
            }
            throw IllegalArgumentException("Unexpected end or token at position $pos")
        }
    }
}
