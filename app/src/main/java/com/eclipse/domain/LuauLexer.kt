package com.eclipse.domain

/** Тип лексемы Luau для подсветки синтаксиса. */
enum class TokenType { KEYWORD, BUILTIN, STRING, NUMBER, COMMENT, OPERATOR, FUNCTION, CONSTANT, IDENT, TYPE }

data class Token(val type: TokenType, val start: Int, val end: Int)

/**
 * Быстрый лексер Luau для подсветки: однопроходный, не падает на незакрытых строках и комментариях
 * (подсвечивает их до конца файла — так видно, где ошибка).
 */
object LuauLexer {
    val KEYWORDS = setOf(
        "and", "break", "do", "else", "elseif", "end", "for", "function", "if", "in", "local",
        "not", "or", "repeat", "return", "then", "until", "while", "continue", "export", "type", "typeof"
    )
    val CONSTANTS = setOf("true", "false", "nil", "self")
    val BUILTINS = setOf(
        "print", "warn", "wait", "task", "tick", "error", "assert", "pcall", "xpcall", "select", "type",
        "tostring", "tonumber", "pairs", "ipairs", "next", "rawget", "rawset", "rawequal", "rawlen",
        "setmetatable", "getmetatable", "unpack", "require", "string", "table", "math", "os", "debug",
        "coroutine", "bit32", "utf8", "buffer", "vector", "newproxy", "gcinfo", "collectgarbage"
    )
    private val TYPE_NAMES = setOf("number", "string", "boolean", "any", "never", "unknown", "thread", "userdata")

    fun tokenize(src: String): List<Token> {
        val out = ArrayList<Token>(src.length / 4 + 8)
        var i = 0
        val n = src.length
        var afterColonType = false
        while (i < n) {
            val c = src[i]
            when {
                c == '-' && i + 1 < n && src[i + 1] == '-' -> {
                    val start = i
                    i += 2
                    val level = longBracketLevel(src, i)
                    i = if (level >= 0) closeLongBracket(src, i + level + 2, level) else lineEnd(src, i)
                    out += Token(TokenType.COMMENT, start, i)
                }
                c == '"' || c == '\'' || c == '`' -> {
                    val start = i
                    i = closeQuoted(src, i + 1, c)
                    out += Token(TokenType.STRING, start, i)
                }
                c == '[' && longBracketLevel(src, i) >= 0 -> {
                    val start = i
                    val level = longBracketLevel(src, i)
                    i = closeLongBracket(src, i + level + 2, level)
                    out += Token(TokenType.STRING, start, i)
                }
                c.isDigit() || (c == '.' && i + 1 < n && src[i + 1].isDigit()) -> {
                    val start = i
                    i = numberEnd(src, i)
                    out += Token(TokenType.NUMBER, start, i)
                }
                c.isLetter() || c == '_' -> {
                    val start = i
                    while (i < n && (src[i].isLetterOrDigit() || src[i] == '_')) i++
                    val word = src.substring(start, i)
                    val type = when {
                        word in KEYWORDS -> TokenType.KEYWORD
                        word in CONSTANTS -> TokenType.CONSTANT
                        afterColonType && word in TYPE_NAMES -> TokenType.TYPE
                        word in BUILTINS -> TokenType.BUILTIN
                        nextNonSpace(src, i) == '(' -> TokenType.FUNCTION
                        else -> TokenType.IDENT
                    }
                    out += Token(type, start, i)
                    afterColonType = false
                    continue
                }
                c.isWhitespace() -> { i++; continue }
                else -> {
                    val start = i
                    i++
                    // Составные операторы: .. ... == ~= <= >= += -= //
                    if (i < n && (src[i] == '=' || src[i] == '.' || (c == '/' && src[i] == '/') || (c == '-' && src[i] == '>'))) i++
                    if (c == '.' && i < n && src[i] == '.') i++
                    out += Token(TokenType.OPERATOR, start, i)
                    afterColonType = c == ':' || (c == '-' && src.getOrNull(start + 1) == '>')
                    continue
                }
            }
            afterColonType = false
        }
        return out
    }

    /** Уровень длинной скобки «[==[» в позиции i, или -1. */
    fun longBracketLevel(src: String, i: Int): Int {
        if (i >= src.length || src[i] != '[') return -1
        var j = i + 1
        var level = 0
        while (j < src.length && src[j] == '=') { level++; j++ }
        return if (j < src.length && src[j] == '[') level else -1
    }

    private fun closeLongBracket(src: String, from: Int, level: Int): Int {
        val close = "]" + "=".repeat(level) + "]"
        val idx = src.indexOf(close, from)
        return if (idx < 0) src.length else idx + close.length
    }

    private fun closeQuoted(src: String, from: Int, quote: Char): Int {
        var i = from
        while (i < src.length) {
            val c = src[i]
            if (c == '\\') { i += 2; continue }
            if (c == quote) return i + 1
            if (c == '\n' && quote != '`') return i  // незакрытая строка — до конца строки
            i++
        }
        return src.length
    }

    private fun lineEnd(src: String, from: Int): Int {
        val idx = src.indexOf('\n', from)
        return if (idx < 0) src.length else idx
    }

    private fun numberEnd(src: String, from: Int): Int {
        var i = from
        if (src[i] == '0' && i + 1 < src.length && (src[i + 1] == 'x' || src[i + 1] == 'X' || src[i + 1] == 'b' || src[i + 1] == 'B')) {
            i += 2
            while (i < src.length && (src[i].isLetterOrDigit() || src[i] == '_')) i++
            return i
        }
        while (i < src.length) {
            val c = src[i]
            if (c == '.' && i + 1 < src.length && src[i + 1] == '.') break  // 1..2 — конкатенация
            if (c.isDigit() || c == '_' || c == '.') { i++; continue }
            if ((c == 'e' || c == 'E')) {
                i++
                if (i < src.length && (src[i] == '+' || src[i] == '-')) i++
                continue
            }
            break
        }
        return i
    }

    private fun nextNonSpace(src: String, from: Int): Char? {
        var i = from
        while (i < src.length && (src[i] == ' ' || src[i] == '\t')) i++
        return src.getOrNull(i)
    }
}
