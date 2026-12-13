package it.ergin.obdscanner.obd

/**
 * Evaluates simple PID formula expressions like "((A*256)+B)/100"
 * Variables A..H map to bytes[0]..bytes[7].
 * Supports: + - * / ( ) integer/decimal literals,
 * signed16(A,B) — treats pair as signed 16-bit,
 * bit(A,n) — returns bit n of byte A.
 *
 * No reflection, no script eval.
 */
object FormulaEvaluator {

    fun evaluate(formula: String, bytes: ByteArray): Double? {
        return runCatching {
            Parser(formula.trim(), bytes).parseExpression()
        }.getOrNull()
    }

    private class Parser(private val input: String, private val bytes: ByteArray) {
        private var pos = 0

        fun parseExpression(): Double = parseAddSub()

        private fun parseAddSub(): Double {
            var left = parseMulDiv()
            while (pos < input.length) {
                skipWhitespace()
                val op = input.getOrNull(pos) ?: break
                if (op != '+' && op != '-') break
                pos++
                val right = parseMulDiv()
                left = if (op == '+') left + right else left - right
            }
            return left
        }

        private fun parseMulDiv(): Double {
            var left = parseUnary()
            while (pos < input.length) {
                skipWhitespace()
                val op = input.getOrNull(pos) ?: break
                if (op != '*' && op != '/') break
                pos++
                val right = parseUnary()
                left = if (op == '*') left * right else {
                    if (right == 0.0) throw ArithmeticException("Division by zero")
                    left / right
                }
            }
            return left
        }

        private fun parseUnary(): Double {
            skipWhitespace()
            if (input.getOrNull(pos) == '-') {
                pos++
                return -parsePrimary()
            }
            return parsePrimary()
        }

        private fun parsePrimary(): Double {
            skipWhitespace()
            val ch = input.getOrNull(pos) ?: throw IllegalStateException("Unexpected end at $pos")

            // Parenthesised expression
            if (ch == '(') {
                pos++
                val value = parseExpression()
                skipWhitespace()
                require(input.getOrNull(pos) == ')') { "Expected ')' at $pos" }
                pos++
                return value
            }

            // Named function: signed16(...) or bit(...)
            if (ch.isLetter() && ch.isUpperCase().not()) {
                val funcEnd = input.indexOf('(', pos)
                if (funcEnd > pos) {
                    val funcName = input.substring(pos, funcEnd).trim()
                    pos = funcEnd + 1
                    val args = mutableListOf<Double>()
                    while (true) {
                        skipWhitespace()
                        args.add(parseExpression())
                        skipWhitespace()
                        val sep = input.getOrNull(pos) ?: break
                        if (sep == ')') { pos++; break }
                        if (sep == ',') { pos++; continue }
                        break
                    }
                    return when (funcName) {
                        "signed16" -> {
                            val hi = args.getOrElse(0) { 0.0 }.toInt()
                            val lo = args.getOrElse(1) { 0.0 }.toInt()
                            val raw = (hi shl 8) or lo
                            if (raw and 0x8000 != 0) (raw - 65536).toDouble() else raw.toDouble()
                        }
                        "bit" -> {
                            val byteVal = args.getOrElse(0) { 0.0 }.toInt()
                            val bitN = args.getOrElse(1) { 0.0 }.toInt()
                            ((byteVal shr bitN) and 1).toDouble()
                        }
                        else -> throw IllegalArgumentException("Unknown function: $funcName")
                    }
                }
            }

            // Variable A..H
            if (ch in 'A'..'H') {
                pos++
                val idx = ch - 'A'
                return (bytes.getOrNull(idx)?.toInt()?.and(0xFF) ?: 0).toDouble()
            }

            // Number literal
            val start = pos
            if (ch == '-' || ch.isDigit()) {
                if (ch == '-') pos++
                while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) pos++
                return input.substring(start, pos).toDouble()
            }

            throw IllegalStateException("Unexpected char '$ch' at pos $pos in '$input'")
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }
    }
}
