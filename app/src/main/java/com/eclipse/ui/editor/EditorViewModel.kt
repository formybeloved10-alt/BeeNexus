package com.eclipse.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eclipse.AppContainer
import com.eclipse.core.db.ScriptEntity
import com.eclipse.core.prefs.AppSettings
import com.eclipse.core.repo.Templates
import com.eclipse.core.runtime.LuauRuntime
import com.eclipse.domain.AutoIndent
import com.eclipse.domain.SyntaxErrors
import com.eclipse.domain.SyntaxIssue
import com.eclipse.domain.TextSearch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Результат проверки синтаксиса для баннера. */
sealed interface CheckResult {
    data object Ok : CheckResult
    data class Error(val issue: SyntaxIssue) : CheckResult
}

class EditorViewModel(private val c: AppContainer, requestedId: Long?) : ViewModel() {
    var script by mutableStateOf<ScriptEntity?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set
    var value by mutableStateOf(TextFieldValue(""))
        private set
    var dirty by mutableStateOf(false)
        private set
    var check by mutableStateOf<CheckResult?>(null)
        private set
    var savedAt by mutableStateOf(0L)
        private set

    // Поиск и замена
    var searchOpen by mutableStateOf(false)
    var query by mutableStateOf("")
    var replacement by mutableStateOf("")
    var caseSensitive by mutableStateOf(false)
    var wholeWord by mutableStateOf(false)
    var matchIndex by mutableIntStateOf(0)

    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val run = c.runner.state

    private val undo = ArrayDeque<TextFieldValue>()
    private val redo = ArrayDeque<TextFieldValue>()
    private var lastPush = 0L
    private var autosaveJob: Job? = null

    init {
        viewModelScope.launch {
            val id = requestedId ?: c.settings.settings.first().lastScriptId.takeIf { it > 0 }
            val s = id?.let { c.scripts.get(it) }
            script = s
            if (s != null) {
                value = TextFieldValue(s.content, TextRange(0))
                c.settings.update { it.copy(lastScriptId = s.id) }
            }
            loaded = true
        }
    }

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun matches(): List<IntRange> =
        if (!searchOpen || query.isEmpty()) emptyList() else TextSearch.findAll(value.text, query, caseSensitive, wholeWord)

    fun onValueChange(newValue: TextFieldValue) {
        val old = value
        var v = newValue
        val st = settings.value
        if (st.autoIndent && v.text.length == old.text.length + 1 && v.selection.collapsed) {
            val pos = v.selection.start - 1
            if (pos >= 0 && v.text.regionMatches(0, old.text, 0, pos)) {
                val ch = v.text[pos]
                if (ch == '\n') {
                    val (t, cur) = AutoIndent.applyNewline(v.text, pos, st.tab)
                    v = TextFieldValue(t, TextRange(cur))
                } else if (ch.isLetter() || ch == '}' || ch == ')') {
                    AutoIndent.dedentIfCloser(v.text, v.selection.start, st.tab)?.let { (t, cur) -> v = TextFieldValue(t, TextRange(cur)) }
                }
            }
        }
        if (v.text != old.text) {
            recordHistory(old, v)
            dirty = true
            check = null
            scheduleAutosave()
        }
        value = v
    }

    private fun recordHistory(old: TextFieldValue, new: TextFieldValue) {
        val now = System.currentTimeMillis()
        val typedChar = new.text.length == old.text.length + 1
        val boundary = typedChar && new.selection.start > 0 && new.text[new.selection.start - 1].let { it == ' ' || it == '\n' }
        if (undo.isEmpty() || !typedChar || boundary || now - lastPush > 900) {
            undo.addLast(old.copy(composition = null))
            if (undo.size > 300) undo.removeFirst()
            lastPush = now
        }
        redo.clear()
    }

    fun undo() {
        val prev = undo.removeLastOrNull() ?: return
        redo.addLast(value)
        value = prev
        dirty = true
        scheduleAutosave()
    }

    fun redo() {
        val next = redo.removeLastOrNull() ?: return
        undo.addLast(value)
        value = next
        dirty = true
        scheduleAutosave()
    }

    /** Вставка с панели символов; [pairClose] — закрывающая скобка, курсор встаёт между ними. */
    fun insert(text: String, pairClose: String = "") {
        val v = value
        val start = v.selection.min
        val end = v.selection.max
        val selected = v.text.substring(start, end)
        val newText = v.text.substring(0, start) + text + selected + pairClose + v.text.substring(end)
        val cursor = start + text.length + selected.length
        recordHistory(v, TextFieldValue(newText))
        value = TextFieldValue(newText, TextRange(cursor))
        dirty = true
        check = null
        scheduleAutosave()
    }

    fun moveCursor(delta: Int) {
        val p = (value.selection.start + delta).coerceIn(0, value.text.length)
        value = value.copy(selection = TextRange(p))
    }

    fun goToLine(line: Int) {
        val off = SyntaxErrors.lineOffset(value.text, line)
        value = value.copy(selection = TextRange(off))
    }

    fun selectMatch(range: IntRange) {
        value = value.copy(selection = TextRange(range.first, range.last + 1))
    }

    fun nextMatch(step: Int) {
        val m = matches()
        if (m.isEmpty()) return
        matchIndex = ((matchIndex + step) % m.size + m.size) % m.size
        selectMatch(m[matchIndex])
    }

    fun replaceCurrent() {
        val m = matches()
        if (m.isEmpty()) return
        val idx = matchIndex.coerceIn(0, m.size - 1)
        val newText = TextSearch.replaceAt(value.text, m[idx], replacement)
        recordHistory(value, TextFieldValue(newText))
        value = TextFieldValue(newText, TextRange(m[idx].first + replacement.length))
        dirty = true
        scheduleAutosave()
    }

    fun replaceAll(): Int {
        val (newText, n) = TextSearch.replaceAll(value.text, query, replacement, caseSensitive, wholeWord)
        if (n > 0) {
            recordHistory(value, TextFieldValue(newText))
            value = TextFieldValue(newText, TextRange(0))
            dirty = true
            scheduleAutosave()
        }
        return n
    }

    private fun scheduleAutosave() {
        if (!settings.value.autosave) return
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(1200)
            save()
        }
    }

    fun save() {
        val s = script ?: return
        val text = value.text
        viewModelScope.launch {
            c.scripts.saveContent(s.id, text)
            if (value.text == text) dirty = false
            savedAt = System.currentTimeMillis()
        }
    }

    fun checkSyntax() {
        val s = script ?: return
        viewModelScope.launch {
            val err = LuauRuntime.check(value.text, s.name)
            check = if (err == null) CheckResult.Ok else CheckResult.Error(SyntaxErrors.parse(err))
        }
    }

    fun runScript() {
        val s = script ?: return
        save()
        c.runner.run(s.id, s.name, value.text)
    }

    fun stop() = c.runner.stop()

    fun rename(newName: String) {
        val s = script ?: return
        viewModelScope.launch {
            val final = c.scripts.rename(s, newName)
            script = c.scripts.get(s.id) ?: s.copy(name = final)
        }
    }

    fun createNew(onCreated: (Long) -> Unit) = viewModelScope.launch {
        onCreated(c.scripts.create("script.luau", Templates.EMPTY))
    }

    override fun onCleared() {
        // Несохранённое сохраняем при уходе с экрана (в области приложения — она живёт дольше ViewModel).
        val s = script
        if (dirty && s != null) {
            val text = value.text
            c.scope.launch { c.scripts.saveContent(s.id, text) }
        }
    }
}
