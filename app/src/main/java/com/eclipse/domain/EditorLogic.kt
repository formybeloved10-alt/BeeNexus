package com.eclipse.domain

import java.util.Locale

/** Автоотступы Luau: после строки, открывающей блок, добавляется уровень; «end»/«else»/«until» снимают уровень. */
object AutoIndent {
    private val OPENERS_END = listOf("then", "do", "else", "repeat", "{", "(")
    private val CLOSERS = setOf("end", "else", "elseif", "until", "}", ")")

    fun leadingWhitespace(line: String): String = line.takeWhile { it == ' ' || it == '\t' }

    /** Открывает ли строка новый блок. Комментарий в конце строки не учитывается. */
    fun opensBlock(line: String): Boolean {
        val code = stripComment(line).trim()
        if (code.isEmpty()) return false
        if (OPENERS_END.any { code.endsWith(it) && (it.length == 1 || isWordBoundary(code, code.length - it.length)) }) return true
        // function f(...) / local function f() / = function(...)
        if (Regex("""(^|[^\w])function(\s+[\w.:]+)?\s*\(.*\)(\s*:\s*[^=]+)?$""").containsMatchIn(code) && !code.endsWith("end")) return true
        return false
    }

    /** Отступ для новой строки после [prevLine]. */
    fun indentAfter(prevLine: String, tab: String): String {
        val base = leadingWhitespace(prevLine)
        return if (opensBlock(prevLine)) base + tab else base
    }

    /**
     * Обработка ввода перевода строки: [text] уже содержит вставленный «\n» в позиции [newlineAt].
     * Возвращает новый текст и позицию курсора.
     */
    fun applyNewline(text: String, newlineAt: Int, tab: String): Pair<String, Int> {
        val lineStart = text.lastIndexOf('\n', newlineAt - 1) + 1
        val prevLine = text.substring(lineStart, newlineAt)
        val indent = indentAfter(prevLine, tab)
        val newText = text.substring(0, newlineAt + 1) + indent + text.substring(newlineAt + 1)
        return newText to newlineAt + 1 + indent.length
    }

    /**
     * Когда пользователь дописал «end» (или else/until/}) в начале строки — убираем один уровень отступа.
     * Возвращает null, если ничего менять не нужно.
     */
    fun dedentIfCloser(text: String, cursor: Int, tab: String): Pair<String, Int>? {
        val lineStart = text.lastIndexOf('\n', cursor - 1) + 1
        val lineEndIdx = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
        val line = text.substring(lineStart, lineEndIdx)
        val trimmed = line.trim()
        if (trimmed !in CLOSERS) return null
        if (cursor != lineStart + line.trimEnd().length) return null
        val ws = leadingWhitespace(line)
        // Отступ должен совпадать с отступом строки-открывателя выше; уменьшаем, только если он глубже.
        val opener = findOpenerIndent(text, lineStart) ?: return null
        if (ws.length <= opener.length) return null
        val newLine = opener + trimmed
        val newText = text.substring(0, lineStart) + newLine + text.substring(lineEndIdx)
        return newText to lineStart + newLine.length
    }

    private fun findOpenerIndent(text: String, beforeLineStart: Int): String? {
        var end = beforeLineStart - 1
        var depth = 0
        while (end >= 0) {
            val start = text.lastIndexOf('\n', end - 1) + 1
            val line = text.substring(start, end.coerceAtLeast(start))
            val t = stripComment(line).trim()
            if (t.isNotEmpty()) {
                if (t in CLOSERS || t.startsWith("end")) depth++
                else if (opensBlock(line)) {
                    if (depth == 0) return leadingWhitespace(line)
                    depth--
                }
            }
            end = start - 1
        }
        return null
    }

    private fun isWordBoundary(s: String, idx: Int): Boolean = idx == 0 || !(s[idx - 1].isLetterOrDigit() || s[idx - 1] == '_')

    fun stripComment(line: String): String {
        var inStr: Char? = null
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (inStr != null) {
                if (c == '\\') { i += 2; continue }
                if (c == inStr) inStr = null
            } else {
                if (c == '"' || c == '\'' || c == '`') inStr = c
                else if (c == '-' && i + 1 < line.length && line[i + 1] == '-') return line.substring(0, i)
            }
            i++
        }
        return line
    }
}

/** Поиск и замена в тексте редактора. */
object TextSearch {
    fun findAll(text: String, query: String, caseSensitive: Boolean = false, wholeWord: Boolean = false): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        val out = ArrayList<IntRange>()
        var from = 0
        while (from <= text.length - query.length) {
            val idx = text.indexOf(query, from, ignoreCase = !caseSensitive)
            if (idx < 0) break
            val end = idx + query.length
            val ok = !wholeWord || ((idx == 0 || !isWordChar(text[idx - 1])) && (end == text.length || !isWordChar(text[end])))
            if (ok) out += idx until end
            from = idx + maxOf(1, if (ok) query.length else 1)
        }
        return out
    }

    fun replaceAll(text: String, query: String, replacement: String, caseSensitive: Boolean = false, wholeWord: Boolean = false): Pair<String, Int> {
        val matches = findAll(text, query, caseSensitive, wholeWord)
        if (matches.isEmpty()) return text to 0
        val sb = StringBuilder()
        var last = 0
        for (m in matches) {
            sb.append(text, last, m.first).append(replacement)
            last = m.last + 1
        }
        sb.append(text, last, text.length)
        return sb.toString() to matches.size
    }

    fun replaceAt(text: String, range: IntRange, replacement: String): String =
        text.substring(0, range.first) + replacement + text.substring(range.last + 1)

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_'
}

/** Имена файлов скриптов. */
object ScriptNames {
    val EXTENSIONS = listOf(".luau", ".lua")
    private val ILLEGAL = Regex("""[\\/:*?"<>|\u0000-\u001f]""")

    fun sanitize(raw: String): String {
        val cleaned = raw.replace(ILLEGAL, "").trim().trim('.').take(80)
        return withExtension(cleaned.ifBlank { "script" })
    }

    fun withExtension(name: String): String =
        if (EXTENSIONS.any { name.lowercase(Locale.ROOT).endsWith(it) }) name else "$name.luau"

    fun isScriptFile(name: String): Boolean = EXTENSIONS.any { name.lowercase(Locale.ROOT).endsWith(it) }

    fun baseName(name: String): String {
        val lower = name.lowercase(Locale.ROOT)
        val ext = EXTENSIONS.firstOrNull { lower.endsWith(it) } ?: return name
        return name.dropLast(ext.length)
    }

    fun extension(name: String): String = EXTENSIONS.firstOrNull { name.lowercase(Locale.ROOT).endsWith(it) } ?: ""

    /** «main.luau» → «main (2).luau», если имя занято. */
    fun unique(name: String, existing: Collection<String>): String {
        val taken = existing.map { it.lowercase(Locale.ROOT) }.toSet()
        if (name.lowercase(Locale.ROOT) !in taken) return name
        val base = baseName(name).replace(Regex("""\s\(\d+\)$"""), "")
        val ext = extension(name).ifEmpty { ".luau" }
        var k = 2
        while ("$base ($k)$ext".lowercase(Locale.ROOT) in taken) k++
        return "$base ($k)$ext"
    }
}

data class FileStats(val lines: Int, val chars: Int, val bytes: Int, val nonEmptyLines: Int, val functions: Int)

object FileInfo {
    fun stats(text: String): FileStats {
        val lines = if (text.isEmpty()) 1 else text.count { it == '\n' } + 1
        val nonEmpty = text.lineSequence().count { it.isNotBlank() }
        val functions = Regex("""\bfunction\b""").findAll(text).count()
        return FileStats(lines, text.length, text.toByteArray(Charsets.UTF_8).size, nonEmpty, functions)
    }

    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes Б"
        bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f КБ", bytes / 1024.0)
        else -> String.format(Locale.US, "%.1f МБ", bytes / (1024.0 * 1024.0))
    }
}

/** Ошибка компиляции Luau вида «:4: Expected 'end'…» → номер строки и текст. */
data class SyntaxIssue(val line: Int?, val message: String)

object SyntaxErrors {
    private val LINE = Regex("""^[^:\n]*:(\d+):\s*(.*)$""", RegexOption.DOT_MATCHES_ALL)

    fun parse(raw: String): SyntaxIssue {
        val m = LINE.find(raw.trim())
        return if (m != null) SyntaxIssue(m.groupValues[1].toIntOrNull(), m.groupValues[2].trim()) else SyntaxIssue(null, raw.trim())
    }

    /** Смещение начала строки [line] (с 1) в тексте. */
    fun lineOffset(text: String, line: Int): Int {
        var current = 1
        var i = 0
        while (current < line) {
            val idx = text.indexOf('\n', i)
            if (idx < 0) return text.length
            i = idx + 1
            current++
        }
        return i
    }
}
