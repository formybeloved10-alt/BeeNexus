package com.eclipse.ui.hub

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eclipse.AppContainer
import com.eclipse.core.db.ScriptEntity
import com.eclipse.core.repo.DEFAULT_CATEGORIES
import com.eclipse.core.repo.Templates
import com.eclipse.core.runtime.RunStatus
import com.eclipse.design.ButtonKind
import com.eclipse.design.EclipseButton
import com.eclipse.design.EclipseChip
import com.eclipse.design.EclipseColors
import com.eclipse.design.EclipseTextField
import com.eclipse.design.EmptyState
import com.eclipse.design.GlassIconButton
import com.eclipse.design.GlassPanel
import com.eclipse.design.metalBorder
import com.eclipse.domain.FileInfo
import com.eclipse.domain.ScriptNames
import com.eclipse.ui.common.Badge
import com.eclipse.ui.common.EclipseDialog
import com.eclipse.ui.common.MetaRow
import com.eclipse.ui.common.ScreenHeader
import com.eclipse.ui.common.eclipseViewModel
import com.eclipse.ui.common.formatDate
import com.eclipse.ui.common.relativeTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SortMode(val title: String) { UPDATED("По изменению"), NAME("По имени"), CREATED("По созданию"), SIZE("По размеру") }

const val ALL = "Все"
const val FAVORITES = "Избранное"

data class HubFilter(val query: String = "", val category: String = ALL, val sort: SortMode = SortMode.UPDATED)

data class HubState(
    val items: List<ScriptEntity> = emptyList(),
    val total: Int = 0,
    val categories: List<String> = DEFAULT_CATEGORIES,
    val filter: HubFilter = HubFilter()
)

class HubViewModel(private val c: AppContainer) : ViewModel() {
    private val filter = MutableStateFlow(HubFilter())

    val state: StateFlow<HubState> = combine(c.scripts.all, filter) { all, f ->
        val q = f.query.trim()
        val items = all.filter { s ->
            (f.category == ALL || (f.category == FAVORITES && s.favorite) || s.category == f.category) &&
                (q.isEmpty() || s.name.contains(q, true) || s.content.contains(q, true) || s.category.contains(q, true))
        }.let { list ->
            when (f.sort) {
                SortMode.UPDATED -> list.sortedByDescending { it.updatedAt }
                SortMode.NAME -> list.sortedBy { it.name.lowercase() }
                SortMode.CREATED -> list.sortedByDescending { it.createdAt }
                SortMode.SIZE -> list.sortedByDescending { it.content.length }
            }
        }
        val cats = (DEFAULT_CATEGORIES + all.map { it.category }).distinct()
        HubState(items, all.size, cats, f)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HubState())

    fun setQuery(q: String) = filter.update { it.copy(query = q) }
    fun setCategory(cat: String) = filter.update { it.copy(category = cat) }
    fun setSort(s: SortMode) = filter.update { it.copy(sort = s) }

    fun create(name: String, category: String, template: String, onCreated: (Long) -> Unit) = viewModelScope.launch {
        onCreated(c.scripts.create(name, template, category))
    }

    fun import(resolver: android.content.ContentResolver, uris: List<android.net.Uri>, onResult: (Int, List<String>) -> Unit) = viewModelScope.launch {
        val (ids, skipped) = c.scripts.import(resolver, uris)
        onResult(ids.size, skipped)
    }

    fun toggleFavorite(s: ScriptEntity) = viewModelScope.launch { c.scripts.setFavorite(s.id, !s.favorite) }
    fun rename(s: ScriptEntity, name: String) = viewModelScope.launch { c.scripts.rename(s, name) }
    fun setScriptCategory(s: ScriptEntity, cat: String) = viewModelScope.launch { c.scripts.setCategory(s, cat) }
    fun duplicate(s: ScriptEntity) = viewModelScope.launch { c.scripts.duplicate(s) }
    fun delete(s: ScriptEntity) = viewModelScope.launch { c.scripts.delete(s) }
}

@Composable
fun ScriptHubScreen(container: AppContainer, onOpen: (Long) -> Unit) {
    val vm = eclipseViewModel { HubViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ScriptEntity?>(null) }
    var categorizing by remember { mutableStateOf<ScriptEntity?>(null) }
    var info by remember { mutableStateOf<ScriptEntity?>(null) }
    var deleting by remember { mutableStateOf<ScriptEntity?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    val animateList = com.eclipse.design.LocalMotion.current.animate

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.import(context.contentResolver, uris) { n, skipped ->
            val msg = buildString {
                append("Импортировано: $n")
                if (skipped.isNotEmpty()) append("\nПропущено: ${skipped.joinToString("; ")}")
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Script Hub", "${s.total} скриптов · локальное хранилище") {
            GlassIconButton(Icons.Rounded.FileOpen, "Импорт .lua/.luau", { importer.launch(arrayOf("*/*")) })
            GlassIconButton(Icons.Rounded.Add, "Новый скрипт", { creating = true }, active = true)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            EclipseTextField(s.filter.query, vm::setQuery, "Поиск по имени и коду", Modifier.weight(1f), leading = Icons.Rounded.Search)
            Spacer(Modifier.width(8.dp))
            Box {
                GlassIconButton(Icons.Rounded.Sort, "Сортировка", { sortMenu = true })
                EclipseMenu(sortMenu, { sortMenu = false }) {
                    SortMode.entries.forEach { m ->
                        MenuItem((if (m == s.filter.sort) "● " else "   ") + m.title) { vm.setSort(m); sortMenu = false }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EclipseChip(ALL, s.filter.category == ALL, { vm.setCategory(ALL) })
            EclipseChip(FAVORITES, s.filter.category == FAVORITES, { vm.setCategory(FAVORITES) }, icon = Icons.Rounded.Star)
            s.categories.forEach { cat -> EclipseChip(cat, s.filter.category == cat, { vm.setCategory(cat) }) }
        }

        if (s.items.isEmpty()) {
            EmptyState(
                if (s.total == 0) "Пока пусто" else "Ничего не найдено",
                if (s.total == 0) "Создай скрипт или импортируй файлы .lua и .luau с телефона." else "Попробуй другой запрос или категорию."
            ) {
                if (s.total == 0) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EclipseButton("Создать", { creating = true }, icon = Icons.Rounded.Add)
                    EclipseButton("Импорт", { importer.launch(arrayOf("*/*")) }, kind = ButtonKind.Secondary, icon = Icons.Rounded.FileOpen)
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(s.items, key = { _, it -> it.id }) { _, script ->
                    ScriptCard(
                        script, if (animateList) Modifier.animateItem() else Modifier,
                        onOpen = { onOpen(script.id) },
                        onFavorite = { vm.toggleFavorite(script) },
                        onRename = { renaming = script },
                        onCategory = { categorizing = script },
                        onInfo = { info = script },
                        onDuplicate = { vm.duplicate(script) },
                        onShare = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, script.name)
                                putExtra(Intent.EXTRA_TEXT, script.content)
                            }
                            context.startActivity(Intent.createChooser(send, script.name))
                        },
                        onDelete = { deleting = script }
                    )
                }
            }
        }
    }

    if (creating) CreateDialog(s.categories, onDismiss = { creating = false }) { name, cat, template ->
        creating = false
        vm.create(name, cat, template, onOpen)
    }
    renaming?.let { sc ->
        var name by remember(sc.id) { mutableStateOf(ScriptNames.baseName(sc.name)) }
        EclipseDialog("Переименовать", { renaming = null }, confirmText = "Готово", onConfirm = {
            vm.rename(sc, if (ScriptNames.extension(name).isEmpty()) name + ScriptNames.extension(sc.name) else name); renaming = null
        }) {
            EclipseTextField(name, { name = it }, "Имя файла", Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Text("Расширение ${ScriptNames.extension(sc.name)} сохранится. Недопустимые символы будут убраны.", style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextSecondary)
        }
    }
    categorizing?.let { sc ->
        CategoryDialog(sc.category, s.categories, { categorizing = null }) { vm.setScriptCategory(sc, it); categorizing = null }
    }
    info?.let { sc -> InfoDialog(sc) { info = null } }
    deleting?.let { sc ->
        EclipseDialog("Удалить скрипт?", { deleting = null }, confirmText = "Удалить", danger = true, onConfirm = { vm.delete(sc); deleting = null }) {
            Text("«${sc.name}» будет удалён без возможности восстановления.", style = MaterialTheme.typography.bodyMedium, color = EclipseColors.TextSecondary)
        }
    }
}

@Composable
private fun ScriptCard(
    script: ScriptEntity,
    modifier: Modifier,
    onOpen: () -> Unit,
    onFavorite: () -> Unit,
    onRename: () -> Unit,
    onCategory: () -> Unit,
    onInfo: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val stats = remember(script.content) { FileInfo.stats(script.content) }
    GlassPanel(modifier.fillMaxWidth(), onClick = onOpen, glow = if (script.favorite) 0.25f else 0f, contentPadding = PaddingValues(start = 14.dp, top = 12.dp, end = 6.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(EclipseColors.Elevated).border(1.dp, metalBorder(red = 0.35f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(ScriptNames.extension(script.name).removePrefix(".").uppercase(), style = MaterialTheme.typography.labelSmall, color = EclipseColors.NeonRed)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(script.name, style = MaterialTheme.typography.titleSmall, color = EclipseColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${stats.lines} строк · ${FileInfo.formatSize(stats.bytes.toLong())} · ${relativeTime(script.updatedAt)}",
                    style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextSecondary, maxLines = 1
                )
                Spacer(Modifier.height(5.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Badge(script.category, EclipseColors.MetalLight)
                    RunStatus.of(script.lastRunStatus)?.let { st ->
                        Badge(if (st == RunStatus.OK) "запуск ✓" else st.title.lowercase(), if (st == RunStatus.OK) EclipseColors.Success else EclipseColors.NeonRed)
                    }
                }
            }
            Icon(
                if (script.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Избранное",
                tint = if (script.favorite) EclipseColors.NeonRed else EclipseColors.TextMuted,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onFavorite).padding(9.dp)
            )
            Box {
                Icon(
                    Icons.Rounded.MoreVert, "Действия", tint = EclipseColors.TextSecondary,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { menu = true }.padding(9.dp)
                )
                EclipseMenu(menu, { menu = false }) {
                    MenuItem("Переименовать", Icons.Rounded.Edit) { menu = false; onRename() }
                    MenuItem("Категория", Icons.Rounded.Category) { menu = false; onCategory() }
                    MenuItem("Информация", Icons.Rounded.Info) { menu = false; onInfo() }
                    MenuItem("Дублировать", Icons.Rounded.ContentCopy) { menu = false; onDuplicate() }
                    MenuItem("Поделиться", Icons.Rounded.Share) { menu = false; onShare() }
                    MenuItem("Удалить", Icons.Rounded.Delete, danger = true) { menu = false; onDelete() }
                }
            }
        }
    }
}

@Composable
fun EclipseMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismiss,
        modifier = Modifier.background(EclipseColors.Elevated).border(1.dp, metalBorder(red = 0.3f), androidx.compose.ui.graphics.RectangleShape),
        content = content
    )
}

@Composable
fun MenuItem(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, danger: Boolean = false, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = MaterialTheme.typography.bodyMedium, color = if (danger) EclipseColors.NeonRed else EclipseColors.TextPrimary) },
        leadingIcon = icon?.let { { Icon(it, null, tint = if (danger) EclipseColors.NeonRed else EclipseColors.TextSecondary, modifier = Modifier.size(18.dp)) } },
        onClick = onClick
    )
}

@Composable
private fun CreateDialog(categories: List<String>, onDismiss: () -> Unit, onCreate: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Другое") }
    var template by remember { mutableStateOf(0) }
    val templates = listOf("Пустой" to Templates.EMPTY, "Пример" to Templates.HELLO, "Таймер" to Templates.TIMER)
    EclipseDialog("Новый скрипт", onDismiss, confirmText = "Создать", onConfirm = {
        onCreate(name.ifBlank { "script" }, category, templates[template].second)
    }) {
        EclipseTextField(name, { name = it }, "Имя (например, main.luau)", Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Text("Категория", style = MaterialTheme.typography.labelMedium, color = EclipseColors.TextSecondary)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            categories.forEach { c -> EclipseChip(c, c == category, { category = c }) }
        }
        Spacer(Modifier.height(12.dp))
        Text("Шаблон", style = MaterialTheme.typography.labelMedium, color = EclipseColors.TextSecondary)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            templates.forEachIndexed { i, t -> EclipseChip(t.first, i == template, { template = i }) }
        }
    }
}

@Composable
private fun CategoryDialog(current: String, categories: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var custom by remember { mutableStateOf("") }
    EclipseDialog("Категория", onDismiss, confirmText = "Своя", onConfirm = { if (custom.isNotBlank()) onPick(custom) }) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            categories.forEach { c -> EclipseChip(c, c == current, { onPick(c) }) }
        }
        Spacer(Modifier.height(12.dp))
        EclipseTextField(custom, { custom = it }, "Новая категория", Modifier.fillMaxWidth())
    }
}

@Composable
private fun InfoDialog(s: ScriptEntity, onDismiss: () -> Unit) {
    val st = remember(s.content) { FileInfo.stats(s.content) }
    EclipseDialog(s.name, onDismiss, dismissText = "Закрыть") {
        MetaRow("Формат", ScriptNames.extension(s.name).ifEmpty { "—" })
        MetaRow("Категория", s.category)
        MetaRow("Размер", FileInfo.formatSize(st.bytes.toLong()))
        MetaRow("Строк / непустых", "${st.lines} / ${st.nonEmptyLines}")
        MetaRow("Символов", "${st.chars}")
        MetaRow("Функций", "${st.functions}")
        MetaRow("Создан", formatDate(s.createdAt))
        MetaRow("Изменён", formatDate(s.updatedAt))
        MetaRow("Источник", s.source)
        MetaRow("Избранное", if (s.favorite) "да" else "нет")
        MetaRow("Последний запуск", s.lastRunAt?.let { "${formatDate(it)} · ${RunStatus.of(s.lastRunStatus)?.title ?: "—"}" } ?: "не запускался")
    }
}
