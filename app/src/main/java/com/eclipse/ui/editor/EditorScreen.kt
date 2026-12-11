package com.eclipse.ui.editor

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Rule
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eclipse.AppContainer
import com.eclipse.core.runtime.RunStatus
import com.eclipse.design.ButtonKind
import com.eclipse.design.CodeFont
import com.eclipse.design.EclipseButton
import com.eclipse.design.EclipseColors
import com.eclipse.design.EclipseTextField
import com.eclipse.design.EmptyState
import com.eclipse.design.GlassIconButton
import com.eclipse.design.GlassPanel
import com.eclipse.design.metalBorder
import com.eclipse.domain.LuauLexer
import com.eclipse.domain.ScriptNames
import com.eclipse.domain.TokenType
import com.eclipse.ui.common.EclipseDialog
import com.eclipse.ui.common.eclipseViewModel
import kotlinx.coroutines.launch

@Composable
fun EditorScreen(
    container: AppContainer,
    scriptId: Long?,
    onOpenHub: () -> Unit,
    onOpenConsole: () -> Unit,
    onOpenScript: (Long) -> Unit
) {
    val vm = eclipseViewModel(key = "editor-$scriptId") { EditorViewModel(container, scriptId) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val run by vm.run.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var renameOpen by remember { mutableStateOf(false) }

    if (!vm.loaded) return
    val script = vm.script
    if (script == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding(), verticalArrangement = Arrangement.Center) {
            EmptyState("Редактор Luau", "Открой скрипт из Script Hub или создай новый — подсветка, автоотступы, поиск и проверка синтаксиса уже готовы.") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EclipseButton("Script Hub", onOpenHub, icon = Icons.Rounded.FolderOpen, kind = ButtonKind.Secondary)
                    EclipseButton("Новый", { vm.createNew(onOpenScript) }, icon = Icons.Rounded.Add)
                }
            }
        }
        return
    }

    val running = run.running && run.scriptId == script.id
    Column(Modifier.fillMaxSize().imePadding()) {
        // Шапка: имя файла (тап — переименовать), состояние, действия
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).clickable { renameOpen = true }) {
                Text(script.name, style = MaterialTheme.typography.titleMedium, color = EclipseColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        running -> "выполняется…"
                        vm.dirty -> if (settings.autosave) "изменён · автосохранение" else "есть несохранённые изменения"
                        else -> "сохранён"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (vm.dirty) EclipseColors.Warn else EclipseColors.TextSecondary
                )
            }
            GlassIconButton(Icons.Rounded.Search, "Поиск", { vm.searchOpen = !vm.searchOpen }, size = 38.dp, active = vm.searchOpen)
            Spacer(Modifier.width(6.dp))
            GlassIconButton(Icons.Rounded.Rule, "Проверить синтаксис", { vm.checkSyntax() }, size = 38.dp)
            Spacer(Modifier.width(6.dp))
            GlassIconButton(Icons.Rounded.Save, "Сохранить", {
                vm.save(); Toast.makeText(context, "Сохранено", Toast.LENGTH_SHORT).show()
            }, size = 38.dp)
            Spacer(Modifier.width(6.dp))
            if (running) GlassIconButton(Icons.Rounded.Stop, "Остановить", { vm.stop() }, size = 38.dp, active = true)
            else GlassIconButton(Icons.Rounded.PlayArrow, "Запустить", { vm.runScript() }, size = 38.dp, active = true)
        }

        if (vm.searchOpen) SearchPanel(vm)
        Banner(vm, run.last?.takeIf { !running && run.lastScriptName == script.name }?.let { it.status to it.elapsedMs }, onOpenConsole)

        CodeArea(vm, settings.editorFontSize, settings.lineNumbers, Modifier.weight(1f))
        KeyboardBar(vm, settings.tab)
    }

    if (renameOpen) {
        var name by remember { mutableStateOf(ScriptNames.baseName(script.name)) }
        EclipseDialog("Переименовать", { renameOpen = false }, confirmText = "Готово", onConfirm = {
            vm.rename(if (ScriptNames.extension(name).isEmpty()) name + ScriptNames.extension(script.name) else name)
            renameOpen = false
        }) {
            EclipseTextField(name, { name = it }, "Имя файла", Modifier.fillMaxWidth())
        }
    }
}

// ---------------------------------------------------------------- область кода

private fun spanFor(type: TokenType): SpanStyle? = when (type) {
    TokenType.KEYWORD -> SpanStyle(color = Color(0xFFFF4D5E), fontWeight = FontWeight.SemiBold)
    TokenType.BUILTIN -> SpanStyle(color = Color(0xFFE88A93))
    TokenType.STRING -> SpanStyle(color = Color(0xFFE6C07B))
    TokenType.NUMBER -> SpanStyle(color = Color(0xFFF78C6C))
    TokenType.COMMENT -> SpanStyle(color = Color(0xFF5E5E5E), fontStyle = FontStyle.Italic)
    TokenType.OPERATOR -> SpanStyle(color = Color(0xFF9A9A9A))
    TokenType.FUNCTION -> SpanStyle(color = Color(0xFFF5F5F5), fontWeight = FontWeight.SemiBold)
    TokenType.CONSTANT -> SpanStyle(color = Color(0xFFFF8A80))
    TokenType.TYPE -> SpanStyle(color = Color(0xFFB0B0B0), fontStyle = FontStyle.Italic)
    TokenType.IDENT -> null
}

/** Подсветка Luau + найденные совпадения + строка с ошибкой. Длина текста не меняется. */
private class LuauHighlight(private val matches: List<IntRange>, private val current: Int, private val errorLine: IntRange?) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val src = text.text
        val styled = buildAnnotatedString {
            append(src)
            if (errorLine != null && errorLine.last < src.length) {
                addStyle(SpanStyle(background = EclipseColors.PrimaryRed.copy(alpha = 0.22f)), errorLine.first, errorLine.last + 1)
            }
            for (t in LuauLexer.tokenize(src)) spanFor(t.type)?.let { addStyle(it, t.start, t.end) }
            matches.forEachIndexed { i, m ->
                if (m.last < src.length) {
                    addStyle(
                        SpanStyle(background = if (i == current) EclipseColors.NeonRed.copy(alpha = 0.55f) else Color(0x55FFFFFF)),
                        m.first, m.last + 1
                    )
                }
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }

    override fun equals(other: Any?): Boolean =
        other is LuauHighlight && other.matches == matches && other.current == current && other.errorLine == errorLine

    override fun hashCode(): Int = matches.hashCode() * 31 + current * 7 + (errorLine?.hashCode() ?: 0)
}

@Composable
private fun CodeArea(vm: EditorViewModel, fontSize: Int, lineNumbers: Boolean, modifier: Modifier) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val codeStyle = TextStyle(
        fontFamily = CodeFont, fontSize = fontSize.sp, lineHeight = (fontSize * 1.5f).sp, color = EclipseColors.TextPrimary
    )
    val matches = vm.matches()
    val errorLine = (vm.check as? CheckResult.Error)?.issue?.line?.let { line ->
        val text = vm.value.text
        val start = com.eclipse.domain.SyntaxErrors.lineOffset(text, line)
        val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        if (end > start) start until end else null
    }
    val transformation = remember(matches, vm.matchIndex, errorLine) { LuauHighlight(matches, vm.matchIndex, errorLine) }

    // Номера строк по визуальным строкам: перенесённая строка не получает номера.
    val numbers = remember(layout, vm.value.text) {
        val l = layout ?: return@remember "1"
        val text = vm.value.text
        val sb = StringBuilder()
        var logical = 1
        for (i in 0 until l.lineCount) {
            val start = l.getLineStart(i)
            if (i == 0 || (start > 0 && start <= text.length && text[start - 1] == '\n')) {
                if (i > 0) logical++
                sb.append(logical)
            }
            if (i < l.lineCount - 1) sb.append('\n')
        }
        sb.toString()
    }
    val digits = numbers.length.coerceAtLeast(1).let { kotlin.math.max(2, (vm.value.text.count { it == '\n' } + 1).toString().length) }

    // Прокрутка к курсору при переходе к строке / совпадению
    LaunchedEffect(vm.value.selection.start, vm.matchIndex, vm.check) {
        val l = layout ?: return@LaunchedEffect
        val off = vm.value.selection.start.coerceIn(0, vm.value.text.length)
        val line = l.getLineForOffset(off)
        val top = l.getLineTop(line).toInt()
        val viewport = scroll.viewportSize
        if (viewport > 0 && (top < scroll.value || top > scroll.value + viewport - with(density) { 48.dp.roundToPx() })) {
            scope.launch { scroll.animateScrollTo((top - viewport / 3).coerceAtLeast(0)) }
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(EclipseColors.BackgroundSecondary.copy(alpha = 0.94f))
            .border(1.dp, metalBorder(red = 0.18f), RoundedCornerShape(16.dp))
    ) {
        val minHeight = maxHeight
        Row(Modifier.fillMaxSize().verticalScroll(scroll)) {
            if (lineNumbers) {
                Text(
                    numbers,
                    style = codeStyle.copy(color = EclipseColors.TextMuted, textAlign = TextAlign.End),
                    modifier = Modifier
                        .width(with(density) { (fontSize.sp.toPx() * 0.62f * digits).toDp() } + 18.dp)
                        .background(Color(0xFF060606))
                        .padding(start = 4.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
                )
            }
            BasicTextField(
                value = vm.value,
                onValueChange = vm::onValueChange,
                textStyle = codeStyle,
                visualTransformation = transformation,
                cursorBrush = SolidColor(EclipseColors.NeonRed),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Text
                ),
                onTextLayout = { layout = it },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = minHeight)
                    .padding(start = 8.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
            )
        }
    }
}

// ---------------------------------------------------------------- поиск / замена

@Composable
private fun SearchPanel(vm: EditorViewModel) {
    val matches = vm.matches()
    val context = LocalContext.current
    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EclipseTextField(vm.query, { vm.query = it; vm.matchIndex = 0 }, "Найти", Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            Text(
                if (matches.isEmpty()) "0/0" else "${vm.matchIndex.coerceIn(0, matches.size - 1) + 1}/${matches.size}",
                style = MaterialTheme.typography.labelMedium, color = EclipseColors.TextSecondary
            )
            Spacer(Modifier.width(4.dp))
            GlassIconButton(Icons.Rounded.KeyboardArrowUp, "Предыдущее", { vm.nextMatch(-1) }, size = 34.dp)
            Spacer(Modifier.width(4.dp))
            GlassIconButton(Icons.Rounded.KeyboardArrowDown, "Следующее", { vm.nextMatch(1) }, size = 34.dp)
            Spacer(Modifier.width(4.dp))
            GlassIconButton(Icons.Rounded.Close, "Закрыть", { vm.searchOpen = false }, size = 34.dp)
        }
        Spacer(Modifier.size(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            EclipseTextField(vm.replacement, { vm.replacement = it }, "Заменить на", Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            ToggleKey("Aa", vm.caseSensitive) { vm.caseSensitive = !vm.caseSensitive; vm.matchIndex = 0 }
            Spacer(Modifier.width(4.dp))
            ToggleKey("W", vm.wholeWord) { vm.wholeWord = !vm.wholeWord; vm.matchIndex = 0 }
        }
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EclipseButton("Заменить", { vm.replaceCurrent() }, kind = ButtonKind.Secondary, compact = true, enabled = matches.isNotEmpty())
            EclipseButton("Заменить все", {
                val n = vm.replaceAll()
                Toast.makeText(context, "Заменено: $n", Toast.LENGTH_SHORT).show()
            }, compact = true, enabled = matches.isNotEmpty())
        }
    }
}

@Composable
private fun ToggleKey(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (on) EclipseColors.PrimaryRed.copy(alpha = 0.35f) else EclipseColors.Glass)
            .border(1.dp, if (on) SolidColor(EclipseColors.NeonRed) else metalBorder(red = 0.1f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, style = MaterialTheme.typography.labelMedium, color = if (on) EclipseColors.TextPrimary else EclipseColors.TextSecondary) }
}

// ---------------------------------------------------------------- баннер проверки / запуска

@Composable
private fun Banner(vm: EditorViewModel, last: Pair<RunStatus, Long>?, onOpenConsole: () -> Unit) {
    val check = vm.check
    val q: Quad<Color, androidx.compose.ui.graphics.vector.ImageVector, String, Pair<String, () -> Unit>?> = when {
        check is CheckResult.Error -> Quad(
            EclipseColors.NeonRed, Icons.Rounded.ErrorOutline,
            (check.issue.line?.let { "Строка $it: " } ?: "") + check.issue.message,
            check.issue.line?.let { line -> ("Перейти" to { vm.goToLine(line) }) }
        )
        check is CheckResult.Ok -> Quad(EclipseColors.Success, Icons.Rounded.CheckCircle, "Синтаксис в порядке", null)
        last != null -> Quad(
            if (last.first == RunStatus.OK) EclipseColors.Success else EclipseColors.NeonRed,
            if (last.first == RunStatus.OK) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            "${last.first.title} · ${last.second} мс",
            "Консоль" to onOpenConsole
        )
        else -> return
    }
    val (color, icon, text, action) = q
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (action != null) {
            Text(action.first, style = MaterialTheme.typography.labelMedium, color = color, modifier = Modifier.clickable { action.second() }.padding(start = 8.dp))
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

// ---------------------------------------------------------------- панель символов над клавиатурой

private data class Key(val label: String, val insert: String, val close: String = "")

private val KEYS = listOf(
    Key("⇥", "\t"), Key("( )", "(", ")"), Key("{ }", "{", "}"), Key("[ ]", "[", "]"), Key("\" \"", "\"", "\""),
    Key("' '", "'", "'"), Key("=", "="), Key(".", "."), Key(":", ":"), Key(",", ","), Key("#", "#"), Key("~", "~"),
    Key("-", "-"), Key("+", "+"), Key("*", "*"), Key("/", "/"), Key("<", "<"), Key(">", ">"), Key("..", ".."),
    Key("local", "local "), Key("function", "function "), Key("end", "end"), Key("then", "then"), Key("do", "do"),
    Key("if", "if "), Key("for", "for "), Key("return", "return "), Key("print", "print(", ")"), Key("--", "-- ")
)

@Composable
private fun KeyboardBar(vm: EditorViewModel, tab: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .background(EclipseColors.BackgroundSecondary)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        KeyChip("◀") { vm.moveCursor(-1) }
        KeyChip("▶") { vm.moveCursor(1) }
        Icon(
            Icons.AutoMirrored.Rounded.Undo, "Отменить", tint = if (vm.canUndo) EclipseColors.TextPrimary else EclipseColors.TextMuted,
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).clickable { vm.undo() }.padding(8.dp)
        )
        Icon(
            Icons.AutoMirrored.Rounded.Redo, "Повторить", tint = if (vm.canRedo) EclipseColors.TextPrimary else EclipseColors.TextMuted,
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).clickable { vm.redo() }.padding(8.dp)
        )
        KEYS.forEach { k ->
            KeyChip(k.label) { vm.insert(if (k.insert == "\t") tab else k.insert, k.close) }
        }
    }
}

@Composable
private fun KeyChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(EclipseColors.Elevated)
            .border(1.dp, metalBorder(red = 0.12f), RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge.copy(fontFamily = CodeFont), color = EclipseColors.TextPrimary)
    }
}
