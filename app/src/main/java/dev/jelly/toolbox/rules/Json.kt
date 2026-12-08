package dev.jelly.toolbox.rules

internal sealed interface JsonValue {
    data class Obj(val entries: Map<String, JsonValue>) : JsonValue
    data class Arr(val values: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Num(val value: Double) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
}

internal object Json {
    fun parse(text: String): JsonValue {
        val parser = Parser(text)
        val value = parser.parseValue()
        parser.skipWhitespace()
        require(parser.atEnd()) { "unexpected trailing content at ${parser.position}" }
        return value
    }

    fun parseObject(text: String): JsonValue.Obj =
        parse(text) as? JsonValue.Obj ?: throw IllegalArgumentException("root must be an object")

    fun write(value: JsonValue, pretty: Boolean = false): String {
        val builder = StringBuilder()
        append(builder, value, pretty, 0)
        return builder.toString()
    }

    private fun append(builder: StringBuilder, value: JsonValue, pretty: Boolean, depth: Int) {
        when (value) {
            is JsonValue.Obj -> {
                builder.append('{')
                val entries = value.entries.entries.toList()
                if (entries.isEmpty()) {
                    builder.append('}')
                    return
                }
                entries.forEachIndexed { index, entry ->
                    if (index > 0) builder.append(',')
                    newline(builder, pretty, depth + 1)
                    builder.appendQuoted(entry.key)
                    builder.append(':')
                    if (pretty) builder.append(' ')
                    append(builder, entry.value, pretty, depth + 1)
                }
                newline(builder, pretty, depth)
                builder.append('}')
            }
            is JsonValue.Arr -> {
                builder.append('[')
                if (value.values.isEmpty()) {
                    builder.append(']')
                    return
                }
                value.values.forEachIndexed { index, item ->
                    if (index > 0) builder.append(',')
                    newline(builder, pretty, depth + 1)
                    append(builder, item, pretty, depth + 1)
                }
                newline(builder, pretty, depth)
                builder.append(']')
            }
            is JsonValue.Str -> builder.appendQuoted(value.value)
            is JsonValue.Num -> builder.append(formatNumber(value.value))
            is JsonValue.Bool -> builder.append(if (value.value) "true" else "false")
            JsonValue.Null -> builder.append("null")
        }
    }

    private fun newline(builder: StringBuilder, pretty: Boolean, depth: Int) {
        if (!pretty) return
        builder.append('\n')
        repeat(depth) { builder.append("  ") }
    }

    private fun formatNumber(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "0"
        val asLong = value.toLong()
        return if (value == asLong.toDouble() && kotlin.math.abs(value) < 1e15) {
            asLong.toString()
        } else {
            value.toString()
        }
    }

    private class Parser(private val text: String) {
        var position = 0
            private set

        fun atEnd(): Boolean = position >= text.length

        fun skipWhitespace() {
            while (position < text.length && text[position].isWhitespace()) position++
        }

        fun parseValue(): JsonValue {
            skipWhitespace()
            require(position < text.length) { "unexpected end of input" }
            return when (val char = text[position]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonValue.Str(parseString())
                't' -> literal("true", JsonValue.Bool(true))
                'f' -> literal("false", JsonValue.Bool(false))
                'n' -> literal("null", JsonValue.Null)
                else -> {
                    require(char == '-' || char.isDigit()) { "unexpected character '$char'" }
                    parseNumber()
                }
            }
        }

        private fun parseObject(): JsonValue.Obj {
            expect('{')
            val entries = LinkedHashMap<String, JsonValue>()
            skipWhitespace()
            if (peek() == '}') {
                position++
                return JsonValue.Obj(entries)
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                entries[key] = parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> position++
                    '}' -> {
                        position++
                        return JsonValue.Obj(entries)
                    }
                    else -> throw IllegalArgumentException("expected ',' or '}' at $position")
                }
            }
        }

        private fun parseArray(): JsonValue.Arr {
            expect('[')
            val values = mutableListOf<JsonValue>()
            skipWhitespace()
            if (peek() == ']') {
                position++
                return JsonValue.Arr(values)
            }
            while (true) {
                values += parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> position++
                    ']' -> {
                        position++
                        return JsonValue.Arr(values)
                    }
                    else -> throw IllegalArgumentException("expected ',' or ']' at $position")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val builder = StringBuilder()
            while (true) {
                require(position < text.length) { "unterminated string" }
                when (val char = text[position++]) {
                    '"' -> return builder.toString()
                    '\\' -> builder.append(parseEscape())
                    else -> builder.append(char)
                }
            }
        }

        private fun parseEscape(): Char {
            require(position < text.length) { "unterminated escape" }
            return when (val char = text[position++]) {
                '"' -> '"'
                '\\' -> '\\'
                '/' -> '/'
                'b' -> '\b'
                'f' -> '\u000C'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> {
                    val hex = text.substring(position, position + 4)
                    position += 4
                    hex.toInt(16).toChar()
                }
                else -> throw IllegalArgumentException("unsupported escape '\\$char'")
            }
        }

        private fun parseNumber(): JsonValue.Num {
            val start = position
            while (position < text.length && text[position] in NUMBER_CHARS) position++
            val literal = text.substring(start, position)
            return JsonValue.Num(literal.toDoubleOrNull() ?: throw IllegalArgumentException("bad number $literal"))
        }

        private fun literal(word: String, value: JsonValue): JsonValue {
            require(text.startsWith(word, position)) { "expected $word at $position" }
            position += word.length
            return value
        }

        private fun peek(): Char? = text.getOrNull(position)

        private fun expect(char: Char) {
            require(position < text.length && text[position] == char) { "expected '$char' at $position" }
            position++
        }

        private companion object {
            val NUMBER_CHARS = "-+.eE0123456789".toSet()
        }
    }
}

internal fun jsonObject(build: MutableMap<String, JsonValue>.() -> Unit): JsonValue.Obj {
    val entries = LinkedHashMap<String, JsonValue>()
    entries.build()
    return JsonValue.Obj(entries)
}

internal fun jsonArray(values: List<JsonValue>): JsonValue.Arr = JsonValue.Arr(values)

internal fun jsonStrings(values: Collection<String>): JsonValue.Arr =
    JsonValue.Arr(values.map { JsonValue.Str(it) })

internal fun JsonValue.Obj.optionalObject(name: String): JsonValue.Obj =
    when (val value = entries[name]) {
        null -> JsonValue.Obj(emptyMap())
        is JsonValue.Obj -> value
        else -> throw IllegalArgumentException("$name must be an object")
    }

internal fun JsonValue.Obj.arr(name: String): JsonValue.Arr? = entries[name] as? JsonValue.Arr

internal fun JsonValue.Obj.requiredArray(name: String): JsonValue.Arr =
    when (val value = entries[name]) {
        is JsonValue.Arr -> value
        else -> throw IllegalArgumentException("$name must be an array")
    }

internal fun JsonValue.Obj.optionalString(name: String): String? =
    when (val value = entries[name]) {
        null -> null
        is JsonValue.Str -> value.value
        else -> throw IllegalArgumentException("$name must be a string")
    }

internal fun JsonValue.Obj.optionalStrings(name: String): List<String> =
    when (val value = entries[name]) {
        null -> emptyList()
        is JsonValue.Arr -> value.values.map {
            (it as? JsonValue.Str)?.value
                ?: throw IllegalArgumentException("$name must contain strings")
        }
        else -> throw IllegalArgumentException("$name must be an array")
    }

internal fun JsonValue.Obj.optionalBoolean(name: String, default: Boolean): Boolean =
    when (val value = entries[name]) {
        null -> default
        is JsonValue.Bool -> value.value
        else -> throw IllegalArgumentException("$name must be a boolean")
    }

internal fun JsonValue.Obj.optionalInt(name: String, default: Int): Int =
    optionalNumber(name)?.toInt() ?: default

internal fun JsonValue.Obj.optionalLong(name: String): Long? = optionalNumber(name)?.toLong()

internal fun JsonValue.Obj.optionalDouble(name: String, default: Double): Double =
    optionalNumber(name) ?: default

internal fun JsonValue.Obj.requiredSchemaVersion(): Int {
    val value = entries["schemaVersion"]
        ?: throw IllegalArgumentException("schemaVersion is required")
    val number = (value as? JsonValue.Num)?.value
        ?: throw IllegalArgumentException("schemaVersion must be a number")
    require(number == number.toInt().toDouble()) { "schemaVersion must be an integer" }
    return number.toInt()
}

private fun JsonValue.Obj.optionalNumber(name: String): Double? =
    when (val value = entries[name]) {
        null -> null
        is JsonValue.Num -> value.value
        else -> throw IllegalArgumentException("$name must be a number")
    }

private fun StringBuilder.appendQuoted(value: String) {
    append('"')
    value.forEach { char ->
        when (char) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (char < ' ') {
                append("\\u")
                append(char.code.toString(16).padStart(4, '0'))
            } else {
                append(char)
            }
        }
    }
    append('"')
}
