package ru.ilya174.mobilebot11.agent

/**
 * Small strict RFC 8259 syntax gate before Android's permissive JSONObject parser.
 * Rejects comments, single quotes, unquoted keys, trailing commas, duplicate keys,
 * invalid numbers and any trailing non-whitespace data.
 */
internal object StrictJsonSyntaxValidator {
    fun validate(source: String) {
        Parser(source).parseDocument()
    }

    private class Parser(private val source: String) {
        private var index = 0

        fun parseDocument() {
            skipWhitespace()
            parseValue()
            skipWhitespace()
            requireJson(index == source.length, "После JSON обнаружены лишние данные")
        }

        private fun parseValue() {
            requireJson(index < source.length, "Ожидалось значение JSON")
            when (source[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true")
                'f' -> parseLiteral("false")
                'n' -> parseLiteral("null")
                '-', in '0'..'9' -> parseNumber()
                else -> fail("Недопустимое значение JSON")
            }
        }

        private fun parseObject() {
            index++
            skipWhitespace()
            if (consume('}')) return
            val keys = HashSet<String>()
            while (true) {
                requireJson(index < source.length && source[index] == '"', "Ключ объекта должен быть строкой")
                val key = parseString()
                requireJson(keys.add(key), "Повторяющийся ключ JSON: $key")
                skipWhitespace()
                requireJson(consume(':'), "После ключа ожидалось двоеточие")
                skipWhitespace()
                parseValue()
                skipWhitespace()
                if (consume('}')) return
                requireJson(consume(','), "Ожидалась запятая или закрывающая скобка")
                skipWhitespace()
            }
        }

        private fun parseArray() {
            index++
            skipWhitespace()
            if (consume(']')) return
            while (true) {
                parseValue()
                skipWhitespace()
                if (consume(']')) return
                requireJson(consume(','), "Ожидалась запятая или закрывающая скобка массива")
                skipWhitespace()
            }
        }

        private fun parseString(): String {
            requireJson(consume('"'), "Ожидалась строка")
            val result = StringBuilder()
            while (index < source.length) {
                val char = source[index++]
                when {
                    char == '"' -> return result.toString()
                    char == '\\' -> {
                        requireJson(index < source.length, "Незавершённая escape-последовательность")
                        when (val escaped = source[index++]) {
                            '"', '\\', '/' -> result.append(escaped)
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> {
                                requireJson(index + 4 <= source.length, "Неполный Unicode escape")
                                val hex = source.substring(index, index + 4)
                                requireJson(hex.all { it.digitToIntOrNull(16) != null }, "Некорректный Unicode escape")
                                result.append(hex.toInt(16).toChar())
                                index += 4
                            }
                            else -> fail("Недопустимая escape-последовательность")
                        }
                    }
                    char.code < 0x20 -> fail("Неэкранированный управляющий символ в строке")
                    else -> result.append(char)
                }
            }
            fail("Незакрытая строка JSON")
        }

        private fun parseNumber() {
            consume('-')
            requireJson(index < source.length, "Незавершённое число")
            if (consume('0')) {
                requireJson(index >= source.length || source[index] !in '0'..'9', "Ведущие нули запрещены")
            } else {
                requireJson(index < source.length && source[index] in '1'..'9', "Некорректное число")
                while (index < source.length && source[index] in '0'..'9') index++
            }
            if (consume('.')) {
                requireJson(index < source.length && source[index] in '0'..'9', "После точки ожидались цифры")
                while (index < source.length && source[index] in '0'..'9') index++
            }
            if (index < source.length && source[index] in "eE") {
                index++
                if (index < source.length && source[index] in "+-") index++
                requireJson(index < source.length && source[index] in '0'..'9', "Некорректная экспонента")
                while (index < source.length && source[index] in '0'..'9') index++
            }
        }

        private fun parseLiteral(literal: String) {
            requireJson(source.startsWith(literal, index), "Некорректное JSON-значение")
            index += literal.length
        }

        private fun skipWhitespace() {
            while (index < source.length && source[index] in charArrayOf(' ', '\t', '\r', '\n')) index++
        }

        private fun consume(expected: Char): Boolean {
            if (index >= source.length || source[index] != expected) return false
            index++
            return true
        }

        private fun requireJson(condition: Boolean, message: String) {
            if (!condition) fail(message)
        }

        private fun fail(message: String): Nothing = throw TaskPlanValidationException(message)
    }
}
