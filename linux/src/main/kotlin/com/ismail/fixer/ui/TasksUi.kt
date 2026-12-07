package com.ismail.fixer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.ismail.fixer.FixerAppState
import com.ismail.fixer.core.ApiResult
import com.ismail.fixer.core.TaskDetail
import com.ismail.fixer.core.TaskSummary
import com.ismail.fixer.core.TopRow
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun TasksScreen(app: FixerAppState) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf("active") }
    var query by remember { mutableStateOf("") }
    var tasks by remember { mutableStateOf<List<TaskSummary>>(emptyList()) }
    var listLoading by remember { mutableStateOf(true) }
    var listError by remember { mutableStateOf<String?>(null) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<TaskDetail?>(null) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf<String?>(null) }
    var editor by remember { mutableStateOf<TaskDetail?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleteConfirmation by remember { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<String?>(null) } // self / executor
    var actionBusy by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var retryAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    fun replaceSummary(summary: TaskSummary) {
        tasks = tasks.map { if (it.id == summary.id) summary else it }
    }

    fun loadDetail(id: String) {
        selectedId = id
        detailLoading = true
        detailError = null
        actionError = null
        scope.launch {
            when (val result = app.api.task(id)) {
                is ApiResult.Success -> if (selectedId == id) {
                    detail = result.value
                    replaceSummary(result.value.summary)
                }
                else -> if (selectedId == id) detailError = resultMessage(result)
            }
            if (selectedId == id) detailLoading = false
        }
    }

    fun loadTasks() {
        listLoading = true
        listError = null
        scope.launch {
            when (val result = app.api.tasks(mode, query.trim())) {
                is ApiResult.Success -> tasks = result.value
                else -> listError = resultMessage(result)
            }
            listLoading = false
        }
    }

    fun perform(action: suspend () -> ApiResult<TaskDetail>) {
        if (actionBusy) return
        actionBusy = true
        actionError = null
        notice = null
        scope.launch {
            when (val result = action()) {
                is ApiResult.Success -> {
                    detail = result.value
                    replaceSummary(result.value.summary)
                    retryAction = null
                    notice = "Изменения сохранены"
                    loadTasks()
                }
                else -> {
                    actionError = resultMessage(result)
                    retryAction = { perform(action) }
                }
            }
            actionBusy = false
        }
    }

    LaunchedEffect(mode) { loadTasks() }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle(
            "Задания",
            "Найдите работу или предложите свою задачу",
            actions = {
                Button(onClick = { creating = true }) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Создать задание")
                }
            },
        )
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.width(370.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = mode == "active", onClick = { mode = "active" }, label = { Text("Активные") })
                    FilterChip(selected = mode == "completed", onClick = { mode = "completed" }, label = { Text("Завершённые") })
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Поиск заданий") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        TextButton(onClick = ::loadTasks, enabled = !listLoading) { Text("Найти") }
                    },
                )
                Box(Modifier.weight(1f)) {
                    when {
                        listLoading -> LoadingPane("Загружаем задания…")
                        listError != null -> ErrorPane(listError!!, ::loadTasks) { app.showProxyDialog = true }
                        tasks.isEmpty() -> EmptyPane("Задания не найдены", "Измените запрос или создайте новое задание")
                        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(tasks, key = { it.id }) { task ->
                                OutlinedCard(
                                    Modifier.fillMaxWidth().clickable { loadDetail(task.id) },
                                    colors = if (selectedId == task.id) CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    ) else CardDefaults.cardColors(),
                                ) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(task.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Text("Автор: ${task.author}", style = MaterialTheme.typography.bodySmall)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TaskStatus(task.status)
                                            Spacer(Modifier.weight(1f))
                                            if (task.files.isNotEmpty()) Text("📎 ${task.files.size}")
                                        }
                                        Text(formatDate(task.createdAt), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Card(Modifier.weight(1f).fillMaxHeight(), colors = fixerCardColors()) {
                when {
                    selectedId == null -> EmptyPane("Выберите задание", "Здесь появятся описание, файлы и доступные действия")
                    detailLoading -> LoadingPane("Загружаем задание…")
                    detailError != null -> ErrorPane(detailError!!, { loadDetail(selectedId!!) }) { app.showProxyDialog = true }
                    detail == null -> EmptyPane("Задание не выбрано")
                    else -> TaskDetailView(
                        detail = detail!!,
                        currentUsername = app.currentUser?.username.orEmpty(),
                        busy = actionBusy,
                        notice = notice,
                        error = actionError,
                        onRetryAction = { retryAction?.invoke() },
                        onProxy = { app.showProxyDialog = true },
                        onEdit = { editor = detail },
                        onDelete = { deleteConfirmation = true },
                        onRespond = { perform { app.api.respond(detail!!.summary.id) } },
                        onRefuse = { refusal = "self" },
                        onRefuseExecutor = { refusal = "executor" },
                        onCompleteRequest = { perform { app.api.completeRequest(detail!!.summary.id) } },
                        onComplete = { accepted ->
                            perform { app.api.completeRespond(detail!!.summary.id, if (accepted) "accept" else "reject") }
                        },
                        onDownload = { name, path -> app.api.downloadTaskFile(detail!!.summary.id, name, path) },
                    )
                }
            }
        }
    }

    if (creating) {
        TaskEditorDialog(existing = null, app = app, onDismiss = { creating = false }, onSaved = {
            creating = false
            mode = "active"
            loadTasks()
            loadDetail(it.summary.id)
        })
    }
    editor?.let { existing ->
        TaskEditorDialog(existing = existing, app = app, onDismiss = { editor = null }, onSaved = {
            editor = null
            detail = it
            replaceSummary(it.summary)
            loadTasks()
        })
    }
    if (deleteConfirmation && detail != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmation = false },
            title = { Text("Удалить задание?") },
            text = { Text("Действие нельзя отменить. Файлы задания также будут удалены.") },
            confirmButton = {
                Button(enabled = !actionBusy, onClick = {
                    actionBusy = true
                    val id = detail!!.summary.id
                    scope.launch {
                        when (val result = app.api.deleteTask(id)) {
                            is ApiResult.Success -> {
                                deleteConfirmation = false
                                detail = null
                                selectedId = null
                                loadTasks()
                            }
                            else -> actionError = resultMessage(result)
                        }
                        actionBusy = false
                    }
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { deleteConfirmation = false }) { Text("Отмена") } },
        )
    }
    refusal?.let { type ->
        ReasonDialog(
            title = if (type == "self") "Отказаться от задания" else "Отказать исполнителю",
            busy = actionBusy,
            onDismiss = { refusal = null },
            onConfirm = { reason ->
                val id = detail!!.summary.id
                val bookedBy = detail!!.summary.bookedBy.orEmpty()
                refusal = null
                if (type == "self") perform { app.api.refuse(id, reason) }
                else perform { app.api.refuseExecutor(id, bookedBy, reason) }
            },
        )
    }
}

@Composable
private fun TaskStatus(status: String) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val (label, background, foreground) = when (status) {
        "booked" -> Triple(
            "В работе",
            if (dark) androidx.compose.ui.graphics.Color(0xFF392D17) else androidx.compose.ui.graphics.Color(0xFFFFF2D6),
            if (dark) androidx.compose.ui.graphics.Color(0xFFF7C769) else androidx.compose.ui.graphics.Color(0xFF9A5B06),
        )
        "completed" -> Triple(
            "Завершено",
            if (dark) androidx.compose.ui.graphics.Color(0xFF192F50) else androidx.compose.ui.graphics.Color(0xFFE3EDFF),
            if (dark) androidx.compose.ui.graphics.Color(0xFF94B8FF) else androidx.compose.ui.graphics.Color(0xFF1D56C7),
        )
        else -> Triple(
            "Открыто",
            if (dark) androidx.compose.ui.graphics.Color(0xFF153629) else androidx.compose.ui.graphics.Color(0xFFE3F6E9),
            if (dark) androidx.compose.ui.graphics.Color(0xFF72D99A) else androidx.compose.ui.graphics.Color(0xFF15733A),
        )
    }
    Surface(color = background, shape = MaterialTheme.shapes.small) {
        Text(
            label,
            Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            color = foreground,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun TaskDetailView(
    detail: TaskDetail,
    currentUsername: String,
    busy: Boolean,
    notice: String?,
    error: String?,
    onRetryAction: () -> Unit,
    onProxy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRespond: () -> Unit,
    onRefuse: () -> Unit,
    onRefuseExecutor: () -> Unit,
    onCompleteRequest: () -> Unit,
    onComplete: (Boolean) -> Unit,
    onDownload: suspend (String, java.nio.file.Path) -> ApiResult<java.nio.file.Path>,
) {
    val task = detail.summary
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(task.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text("Автор: ${task.author} · ${formatDate(task.createdAt)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TaskStatus(task.status)
        }
        if (task.bookedBy != null) Text("Исполнитель: ${task.bookedBy}")
        detail.completedAt?.let { Text("Завершено: ${formatDate(it)}") }
        HorizontalDivider()
        Text("Описание", style = MaterialTheme.typography.titleMedium)
        MarkdownBlock(detail.body)
        if (task.files.isNotEmpty()) {
            Text("Файлы", style = MaterialTheme.typography.titleMedium)
            task.files.forEach { name ->
                Card {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AttachFile, null)
                            Spacer(Modifier.width(8.dp))
                            Text(name, Modifier.weight(1f))
                        }
                        FileDownloadButton(name, { path -> onDownload(name, path) }, onProxy)
                    }
                }
            }
        }
        if (detail.refusals.isNotEmpty()) {
            Text("Отказы", style = MaterialTheme.typography.titleMedium)
            detail.refusals.forEach {
                Text("${it.username}: ${it.reason.ifBlank { "без указания причины" }}", style = MaterialTheme.typography.bodySmall)
            }
        }
        notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        error?.let {
            InlineError(it)
            Row {
                TextButton(onClick = onRetryAction) { Text("Повторить") }
                TextButton(onClick = onProxy) { Text("Настройки прокси") }
            }
        }
        detail.completionRequestedBy?.let { requester ->
            Text(
                if (requester == currentUsername) "Запрос на завершение отправлен. Ожидаем подтверждения."
                else "$requester просит подтвердить завершение задания.",
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (detail.canRespond) Button(onClick = onRespond, enabled = !busy) { Text("Откликнуться") }
            if (detail.isExecutor) OutlinedButton(onClick = onRefuse, enabled = !busy) { Text("Отказаться") }
            if (detail.isAuthor && task.status == "booked") {
                OutlinedButton(onClick = onRefuseExecutor, enabled = !busy) { Text("Отказать исполнителю") }
            }
            if ((detail.isAuthor || detail.isExecutor) && task.status == "booked" && detail.completionRequestedBy == null) {
                Button(onClick = onCompleteRequest, enabled = !busy) { Text("Запросить завершение") }
            }
            if ((detail.isAuthor || detail.isExecutor) && detail.completionRequestedBy != null && detail.completionRequestedBy != currentUsername) {
                Button(onClick = { onComplete(true) }, enabled = !busy) { Text("Подтвердить завершение") }
                OutlinedButton(onClick = { onComplete(false) }, enabled = !busy) { Text("Отклонить завершение") }
            }
            if (detail.isAuthor && task.status == "active") {
                OutlinedButton(onClick = onEdit, enabled = !busy) {
                    Icon(Icons.Default.Edit, null); Spacer(Modifier.width(4.dp)); Text("Изменить")
                }
                OutlinedButton(onClick = onDelete, enabled = !busy) {
                    Icon(Icons.Default.Delete, null); Spacer(Modifier.width(4.dp)); Text("Удалить")
                }
            }
        }
        if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun TaskEditorDialog(
    existing: TaskDetail?,
    app: FixerAppState,
    onDismiss: () -> Unit,
    onSaved: (TaskDetail) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(existing?.summary?.title.orEmpty()) }
    var body by remember { mutableStateOf(existing?.body.orEmpty()) }
    val files = remember { mutableStateListOf<File>() }
    val deleted = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun save() {
        if (title.isBlank()) {
            error = "Укажите название задания"
            return
        }
        if (files.any { it.length() > 25 * 1024 * 1024 }) {
            error = "Каждый файл должен быть не больше 25 МБ"
            return
        }
        scope.launch {
            busy = true
            error = null
            val result = if (existing == null) app.api.createTask(title.trim(), body, files)
            else app.api.updateTask(existing.summary.id, title.trim(), body, files, deleted)
            when (result) {
                is ApiResult.Success -> onSaved(result.value)
                else -> error = resultMessage(result)
            }
            busy = false
        }
    }

    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Card(Modifier.width(650.dp).heightIn(max = 720.dp), colors = fixerCardColors()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (existing == null) "Новое задание" else "Изменить задание", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Название") }, singleLine = true)
                OutlinedTextField(
                    body, { body = it }, Modifier.fillMaxWidth().height(220.dp),
                    label = { Text("Описание (поддерживается базовый Markdown)") },
                )
                existing?.summary?.files?.forEach { name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = deleted.contains(name), onCheckedChange = {
                            if (it) deleted.add(name) else deleted.remove(name)
                        })
                        Text("$name — удалить при сохранении")
                    }
                }
                files.forEachIndexed { index, file ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AttachFile, null)
                        Text(file.name, Modifier.weight(1f))
                        IconButton(onClick = { files.removeAt(index) }) { Icon(Icons.Default.Delete, "Убрать файл") }
                    }
                }
                OutlinedButton(onClick = { NativeFiles.openMultiple("Выберите файлы")?.let { selected -> files.addAll(selected.filter { it !in files }) } }) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Добавить файлы")
                }
                error?.let {
                    InlineError(it)
                    Row {
                        TextButton(onClick = ::save) { Text("Повторить") }
                        TextButton(onClick = { app.showProxyDialog = true }) { Text("Настройки прокси") }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = ::save, enabled = !busy) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text("Сохранить")
                    }
                    TextButton(onClick = onDismiss, enabled = !busy) { Text("Отмена") }
                }
            }
        }
    }
}

@Composable
private fun ReasonDialog(title: String, busy: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            OutlinedTextField(reason, { reason = it }, Modifier.fillMaxWidth(), label = { Text("Причина (необязательно)") })
        },
        confirmButton = { Button(onClick = { onConfirm(reason) }, enabled = !busy) { Text("Подтвердить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
fun TopScreen(app: FixerAppState) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<TopRow>>(emptyList()) }

    fun load() {
        loading = true
        error = null
        scope.launch {
            when (val result = app.api.top()) {
                is ApiResult.Success -> rows = result.value
                else -> error = resultMessage(result)
            }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenTitle("Лучшие исполнители", "Рейтинг по количеству завершённых заданий") {
            OutlinedButton(onClick = ::load, enabled = !loading) { Text("Обновить") }
        }
        Box(Modifier.weight(1f)) {
            when {
                loading -> LoadingPane("Загружаем рейтинг…")
                error != null -> ErrorPane(error!!, ::load) { app.showProxyDialog = true }
                rows.isEmpty() -> EmptyPane("Рейтинг пока пуст", "Завершённые задания появятся здесь")
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(rows.size) { index ->
                        val row = rows[index]
                        Card(Modifier.fillMaxWidth(), colors = fixerCardColors()) {
                            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${index + 1}", Modifier.width(42.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                                Text(row.username, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
                                    Text("Завершено: ${row.done}", Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text("В работе: ${row.active}")
                            }
                        }
                    }
                }
            }
        }
    }
}
