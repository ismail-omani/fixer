package com.ismail.fixer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import com.ismail.fixer.core.ChatMessage
import com.ismail.fixer.core.Conversation
import com.ismail.fixer.core.UserMessages
import com.ismail.fixer.core.UserSearchItem
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun ChatsScreen(app: FixerAppState) {
    val scope = rememberCoroutineScope()
    var conversations by remember { mutableStateOf<List<Conversation>>(emptyList()) }
    var listLoading by remember { mutableStateOf(true) }
    var listError by remember { mutableStateOf<String?>(null) }
    var active by remember { mutableStateOf(app.chatUsername) }
    var showSearch by remember { mutableStateOf(false) }
    var retryKey by remember { mutableStateOf(0) }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    var historyLoading by remember { mutableStateOf(false) }
    var historyError by remember { mutableStateOf<String?>(null) }
    var pollError by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var attachment by remember { mutableStateOf<File?>(null) }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var retrySend by remember { mutableStateOf<(() -> Unit)?>(null) }
    val messageListState = rememberLazyListState()

    fun loadChats() {
        listLoading = true
        listError = null
        scope.launch {
            when (val result = app.api.chats()) {
                is ApiResult.Success -> conversations = result.value
                else -> listError = resultMessage(result)
            }
            listLoading = false
        }
    }

    fun send() {
        val username = active ?: return
        if (sending || (input.isBlank() && attachment == null)) return
        if (attachment?.length()?.let { it > 25 * 1024 * 1024 } == true) {
            sendError = "Вложение должно быть не больше 25 МБ"
            return
        }
        scope.launch {
            sending = true
            sendError = null
            when (val result = app.api.sendMessage(username, input, attachment)) {
                is ApiResult.Success -> {
                    if (messages.none { it.id == result.value.id }) messages.add(result.value)
                    messages.sortBy { it.id }
                    input = ""
                    attachment = null
                    retrySend = null
                    loadChats()
                }
                else -> {
                    sendError = resultMessage(result)
                    retrySend = { send() }
                }
            }
            sending = false
        }
    }

    LaunchedEffect(Unit) { loadChats() }

    LaunchedEffect(active, retryKey) {
        val username = active ?: return@LaunchedEffect
        messages.clear()
        historyLoading = true
        historyError = null
        pollError = null
        when (val initial = app.api.chatMessages(username)) {
            is ApiResult.Success -> {
                messages.addAll(initial.value.messages)
                historyLoading = false
                app.api.markChatRead(username)
                conversations = conversations.map { if (it.otherName == username) it.copy(unread = 0) else it }
            }
            else -> {
                historyLoading = false
                historyError = resultMessage(initial)
                return@LaunchedEffect
            }
        }
        // Этот цикл существует только в LaunchedEffect активного разговора.
        // Уход из чата или раздела отменяет coroutine вместе с polling.
        while (isActive && active == username) {
            delay(3500)
            val after = messages.maxOfOrNull { it.id } ?: 0L
            when (val update = app.api.chatMessages(username, after)) {
                is ApiResult.Success -> {
                    pollError = null
                    val fresh = update.value.messages.filter { incoming -> messages.none { it.id == incoming.id } }
                    if (fresh.isNotEmpty()) {
                        messages.addAll(fresh)
                        messages.sortBy { it.id }
                        app.api.markChatRead(username)
                    }
                }
                is ApiResult.NetworkError -> pollError = UserMessages.DATA
                is ApiResult.ApiError -> pollError = update.message
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) messageListState.animateScrollToItem(messages.lastIndex)
    }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.width(320.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenTitle("Чаты", actions = {
                IconButton(onClick = { showSearch = true }) { Icon(Icons.Default.PersonAdd, "Новый чат") }
            })
            OutlinedButton(onClick = { showSearch = true }, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Search, null); Spacer(Modifier.width(6.dp)); Text("Найти пользователя")
            }
            Box(Modifier.weight(1f)) {
                when {
                    listLoading -> LoadingPane("Загружаем чаты…")
                    listError != null -> ErrorPane(listError!!, ::loadChats) { app.showProxyDialog = true }
                    conversations.isEmpty() -> EmptyPane("Пока нет чатов", "Найдите пользователя и начните переписку")
                    else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(conversations, key = { it.id }) { conversation ->
                            OutlinedCard(
                                Modifier.fillMaxWidth().clickable {
                                    active = conversation.otherName
                                    sendError = null
                                },
                                colors = if (active == conversation.otherName) CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                ) else CardDefaults.cardColors(),
                            ) {
                                Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(conversation.otherName, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            conversation.last?.body?.ifBlank { "📎 Вложение" } ?: "Нет сообщений",
                                            maxLines = 1,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    if (conversation.unread > 0) Badge { Text(conversation.unread.toString()) }
                                }
                            }
                        }
                    }
                }
            }
        }

        Card(Modifier.weight(1f).fillMaxHeight(), colors = fixerCardColors()) {
            if (active == null) {
                EmptyPane("Выберите разговор", "Или найдите пользователя для нового чата")
            } else {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { active = null; pollError = null }) { Icon(Icons.Default.ArrowBack, "К списку чатов") }
                        Icon(Icons.Default.Chat, null)
                        Spacer(Modifier.width(8.dp))
                        Text(active!!, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    }
                    HorizontalDivider()
                    pollError?.let {
                        Surface(color = MaterialTheme.colorScheme.errorContainer) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)) {
                                Text(it, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                                Row {
                                    TextButton(onClick = { retryKey++ }) { Text("Повторить") }
                                    TextButton(onClick = { app.showProxyDialog = true }) { Text("Настройки прокси") }
                                }
                            }
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        when {
                            historyLoading -> LoadingPane("Загружаем сообщения…")
                            historyError != null -> ErrorPane(historyError!!, { retryKey++ }) { app.showProxyDialog = true }
                            messages.isEmpty() -> EmptyPane("Сообщений пока нет", "Напишите первое сообщение")
                            else -> LazyColumn(
                                state = messageListState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(messages, key = { it.id }) { message -> MessageBubble(message, active!!, app) }
                            }
                        }
                    }
                    HorizontalDivider()
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        attachment?.let { file ->
                            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
                                Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.AttachFile, null, Modifier.size(18.dp))
                                    Text(file.name, Modifier.padding(6.dp))
                                    IconButton(onClick = { attachment = null }) { Icon(Icons.Default.Close, "Убрать вложение") }
                                }
                            }
                        }
                        sendError?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            Row {
                                TextButton(onClick = { retrySend?.invoke() }) { Text("Повторить") }
                                TextButton(onClick = { app.showProxyDialog = true }) { Text("Настройки прокси") }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                enabled = !sending,
                                onClick = { NativeFiles.open("Прикрепить файл")?.let { attachment = it } },
                            ) { Icon(Icons.Default.AttachFile, "Прикрепить файл") }
                            OutlinedTextField(
                                input, { input = it.take(4000) }, Modifier.weight(1f),
                                placeholder = { Text("Сообщение") }, maxLines = 4, enabled = !sending,
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = ::send, enabled = !sending && (input.isNotBlank() || attachment != null)) {
                                if (sending) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Default.Send, "Отправить")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSearch) {
        UserSearchDialog(
            app = app,
            onDismiss = { showSearch = false },
            onSelected = { username ->
                showSearch = false
                active = username
                historyError = null
                retryKey++
                if (conversations.none { it.otherName == username }) loadChats()
            },
        )
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, otherUsername: String, app: FixerAppState) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.mine) Arrangement.End else Arrangement.Start) {
        Surface(
            modifier = Modifier.widthIn(max = 520.dp),
            color = if (message.mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (message.mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!message.mine) Text(message.sender, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                if (message.body.isNotBlank()) Text(message.body)
                message.attachment?.let { name ->
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AttachFile, null, Modifier.size(17.dp))
                        Text(name, Modifier.padding(start = 4.dp))
                    }
                    FileDownloadButton(
                        fileName = name,
                        onDownload = { path -> app.api.downloadChatAttachment(otherUsername, name, path) },
                        onProxy = { app.showProxyDialog = true },
                        contentColor = if (message.mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    )
                }
                Text(message.time.ifBlank { formatDate(message.createdAt) }, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
fun UserSearchDialog(app: FixerAppState, onDismiss: () -> Unit, onSelected: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var users by remember { mutableStateOf<List<UserSearchItem>>(emptyList()) }

    fun search() {
        loading = true
        error = null
        scope.launch {
            when (val result = app.api.searchUsers(query.trim())) {
                is ApiResult.Success -> users = result.value
                else -> error = resultMessage(result)
            }
            loading = false
        }
    }
    LaunchedEffect(Unit) { search() }

    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.width(560.dp).height(650.dp), colors = fixerCardColors()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Пользователи", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Закрыть") }
                }
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Поиск по логину") },
                    leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true,
                    trailingIcon = { TextButton(onClick = ::search) { Text("Найти") } },
                )
                Box(Modifier.weight(1f)) {
                    when {
                        loading -> LoadingPane("Ищем пользователей…")
                        error != null -> ErrorPane(error!!, ::search) { app.showProxyDialog = true }
                        users.isEmpty() -> EmptyPane("Никого не найдено")
                        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(users, key = { it.username }) { user ->
                                OutlinedCard(Modifier.fillMaxWidth().clickable { onSelected(user.username) }) {
                                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(user.username, Modifier.weight(1f))
                                        if (user.hasChat) Text("Открыть чат", color = MaterialTheme.colorScheme.primary)
                                        if (user.unread > 0) Badge { Text(user.unread.toString()) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
