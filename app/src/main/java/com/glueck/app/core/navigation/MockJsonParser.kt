package com.glueck.app.core.navigation

/**
 * Pure-Kotlin RFC-8259 JSON parser so mock JSON seeds can be parsed identically
 * in both Android runtime and JVM unit tests without extra Gradle dependencies.
 */
object MockJsonParser {

    fun parseObject(json: String): Map<String, Any?> {
        val parsed = Parser(json).parseRoot()
        @Suppress("UNCHECKED_CAST")
        return parsed as? Map<String, Any?>
            ?: throw IllegalArgumentException("Expected top-level JSON object.")
    }

    fun parseAny(json: String): Any? = Parser(json).parseRoot()

    private class Parser(private val input: String) {
        private var index = 0

        fun parseRoot(): Any? {
            skipWhitespace()
            val value = parseValue()
            skipWhitespace()
            if (index < input.length) {
                throw IllegalArgumentException("Unexpected trailing character '${input[index]}' at position $index.")
            }
            return value
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (index >= input.length) {
                throw IllegalArgumentException("Unexpected end of JSON at position $index.")
            }
            return when (val ch = input[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected token '$ch' at position $index.")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val map = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (peek('}')) {
                index++
                return map
            }
            while (true) {
                skipWhitespace()
                if (!peek('"')) {
                    throw IllegalArgumentException("Expected string key at position $index.")
                }
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when {
                    peek(',') -> index++
                    peek('}') -> {
                        index++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at position $index.")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (peek(']')) {
                index++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                when {
                    peek(',') -> index++
                    peek(']') -> {
                        index++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at position $index.")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (index < input.length) {
                val ch = input[index++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (index >= input.length) {
                            throw IllegalArgumentException("Unterminated escape sequence.")
                        }
                        when (val esc = input[index++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (index + 4 > input.length) {
                                    throw IllegalArgumentException("Invalid unicode escape at position $index.")
                                }
                                val hex = input.substring(index, index + 4)
                                val codePoint = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Invalid unicode hex '$hex'.")
                                sb.append(codePoint.toChar())
                                index += 4
                            }
                            else -> throw IllegalArgumentException("Unsupported escape '\\$esc' at position $index.")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) {
                            throw IllegalArgumentException("Unescaped control character in string at position $index.")
                        }
                        sb.append(ch)
                    }
                }
            }
            throw IllegalArgumentException("Unterminated string literal.")
        }

        private fun parseLiteral(literal: String, result: Any?): Any? {
            if (!input.startsWith(literal, index)) {
                throw IllegalArgumentException("Expected '$literal' at position $index.")
            }
            index += literal.length
            return result
        }

        private fun parseNumber(): Number {
            val start = index
            if (peek('-')) index++
            if (index >= input.length || !input[index].isDigit()) {
                throw IllegalArgumentException("Invalid number at position $start.")
            }
            if (input[index] == '0') {
                index++
            } else {
                while (index < input.length && input[index].isDigit()) index++
            }
            var isFloating = false
            if (index < input.length && input[index] == '.') {
                isFloating = true
                index++
                if (index >= input.length || !input[index].isDigit()) {
                    throw IllegalArgumentException("Invalid fraction in number at position $index.")
                }
                while (index < input.length && input[index].isDigit()) index++
            }
            if (index < input.length && (input[index] == 'e' || input[index] == 'E')) {
                isFloating = true
                index++
                if (index < input.length && (input[index] == '+' || input[index] == '-')) index++
                if (index >= input.length || !input[index].isDigit()) {
                    throw IllegalArgumentException("Invalid exponent in number at position $index.")
                }
                while (index < input.length && input[index].isDigit()) index++
            }
            val raw = input.substring(start, index)
            return if (isFloating) {
                raw.toDouble()
            } else {
                raw.toLongOrNull() ?: raw.toDouble()
            }
        }

        private fun skipWhitespace() {
            while (index < input.length && input[index] in charArrayOf(' ', '\n', '\r', '\t')) {
                index++
            }
        }

        private fun peek(expected: Char): Boolean = index < input.length && input[index] == expected

        private fun expect(expected: Char) {
            if (index >= input.length || input[index] != expected) {
                throw IllegalArgumentException("Expected '$expected' at position $index.")
            }
            index++
        }
    }
}
