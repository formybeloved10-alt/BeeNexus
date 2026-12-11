package com.eclipse

import com.eclipse.domain.AutoIndent
import com.eclipse.domain.FileInfo
import com.eclipse.domain.LuauLexer
import com.eclipse.domain.ScriptNames
import com.eclipse.domain.SyntaxErrors
import com.eclipse.domain.TextSearch
import com.eclipse.domain.TokenType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainTest {
    private fun types(src: String) = LuauLexer.tokenize(src).map { it.type to src.substring(it.start, it.end) }

    @Test
    fun lexerBasics() {
        val t = types("local x: number = 0x1F + 1.5e3 -- hi\nprint(\"a\\\"b\", 'c') x = true")
        assertTrue(TokenType.KEYWORD to "local" in t)
        assertTrue(TokenType.TYPE to "number" in t)
        assertTrue(TokenType.NUMBER to "0x1F" in t)
        assertTrue(TokenType.NUMBER to "1.5e3" in t)
        assertTrue(TokenType.COMMENT to "-- hi" in t)
        assertTrue(TokenType.BUILTIN to "print" in t)
        assertTrue(TokenType.STRING to "\"a\\\"b\"" in t)
        assertTrue(TokenType.STRING to "'c'" in t)
        assertTrue(TokenType.CONSTANT to "true" in t)
    }

    @Test
    fun lexerLongBracketsAndConcat() {
        val src = "--[==[ long\ncomment ]==] local s = [[multi\nline]] .. 1 ..2"
        val t = types(src)
        assertEquals(TokenType.COMMENT, t[0].first)
        assertTrue(t[0].second.endsWith("]==]"))
        assertTrue(TokenType.STRING to "[[multi\nline]]" in t)
        assertTrue(TokenType.NUMBER to "1" in t)
        assertTrue(TokenType.NUMBER to "2" in t)
        assertTrue(t.count { it == TokenType.OPERATOR to ".." } == 2)
    }

    @Test
    fun lexerUnclosedDoesNotCrash() {
        assertEquals(TokenType.COMMENT, LuauLexer.tokenize("--[[ never closed").single().type)
        assertEquals(TokenType.STRING, LuauLexer.tokenize("\"open").single().type)
        assertEquals(TokenType.FUNCTION, types("local function go() end").first { it.second == "go" }.first)
    }

    @Test
    fun autoIndentOpeners() {
        assertTrue(AutoIndent.opensBlock("if x then"))
        assertTrue(AutoIndent.opensBlock("for i = 1, 10 do -- loop"))
        assertTrue(AutoIndent.opensBlock("local function f(a, b)"))
        assertTrue(AutoIndent.opensBlock("x.onClick = function()"))
        assertTrue(AutoIndent.opensBlock("local t = {"))
        assertFalse(AutoIndent.opensBlock("local function f() end"))
        assertFalse(AutoIndent.opensBlock("print('then')"))
        assertFalse(AutoIndent.opensBlock("local abandon"))
        assertEquals("    ", AutoIndent.indentAfter("  if a then", "  "))
    }

    @Test
    fun newlineAndDedent() {
        val (t, c) = AutoIndent.applyNewline("if a then\n", 9, "    ")
        assertEquals("if a then\n    ", t)
        assertEquals(14, c)
        val text = "if a then\n    print(a)\n    end"
        val r = AutoIndent.dedentIfCloser(text, text.length, "    ")!!
        assertEquals("if a then\n    print(a)\nend", r.first)
        assertNull(AutoIndent.dedentIfCloser("if a then\nend", 13, "    "))
    }

    @Test
    fun searchReplace() {
        val text = "local a = foo(foo_bar, Foo)"
        assertEquals(3, TextSearch.findAll(text, "foo").size)
        assertEquals(2, TextSearch.findAll(text, "foo", wholeWord = true).size)
        assertEquals(1, TextSearch.findAll(text, "Foo", caseSensitive = true, wholeWord = true).size)
        val (out, n) = TextSearch.replaceAll(text, "foo", "bar", wholeWord = true)
        assertEquals("local a = bar(foo_bar, bar)", out)
        assertEquals(2, n)
        assertEquals(4, TextSearch.findAll("aaaa", "a").size)
    }

    @Test
    fun names() {
        assertEquals("main.luau", ScriptNames.sanitize("main"))
        assertEquals("tool.lua", ScriptNames.sanitize("tool.lua"))
        assertEquals("script.luau", ScriptNames.sanitize("  //  "))
        assertEquals("a b.luau", ScriptNames.sanitize("a/ b"))
        assertEquals("main (2).luau", ScriptNames.unique("main.luau", listOf("Main.luau")))
        assertEquals("main (3).luau", ScriptNames.unique("main (2).luau", listOf("main.luau", "main (2).luau")))
        assertTrue(ScriptNames.isScriptFile("X.LUA"))
        assertFalse(ScriptNames.isScriptFile("x.txt"))
    }

    @Test
    fun statsAndErrors() {
        val s = FileInfo.stats("local function a()\n\nend\nprint('ё')")
        assertEquals(4, s.lines); assertEquals(3, s.nonEmptyLines); assertEquals(1, s.functions)
        assertEquals(s.chars + 1, s.bytes)
        assertEquals("1.5 КБ", FileInfo.formatSize(1536))
        val e = SyntaxErrors.parse(":4: Expected 'end' (to close 'then' at line 2), got <eof>")
        assertEquals(4, e.line)
        assertTrue(e.message.startsWith("Expected 'end'"))
        assertEquals(6, SyntaxErrors.lineOffset("abc\nde\nf", 3) - 1)
    }
}
