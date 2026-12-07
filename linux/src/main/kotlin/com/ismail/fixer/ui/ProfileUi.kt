package com.ismail.fixer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ismail.fixer.FixerAppState
import com.ismail.fixer.core.ApiResult
import com.ismail.fixer.core.Contact
import com.ismail.fixer.core.TaskSummary
import com.ismail.fixer.core.UserProfile
import kotlinx.coroutines.launch
import org.jetbrains.skia.Image as SkiaImage

@Composable
fun ProfileScreen(app: FixerAppState) {
    val username = app.profileUsername ?: app.currentUser?.username.orEmpty()
    val scope = rememberCoroutineScope()
    var profile by remember(username) { mutableStateOf<UserProfile?>(null) }
    var tab by remember(username) { mutableStateOf("inprogress") }
    var loading by remember(username) { mutableStateOf(true) }
    var error by remember(username) { mutableStateOf<String?>(null) }
    var avatar by remember(username) { mutableStateOf<ImageBitmap?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val contacts = remember(username) { mutableStateListOf<Contact>() }

    fun load() {
        if (username.isBlank()) {
            loading = false
            error = "Пользователь не выбран"
            return
        }
        loading = true
        error = null
        scope.launch {
            when (val result = app.api.profile(username, tab)) {
                is ApiResult.Success -> {
                    profile = result.value
                    contacts.clear()
                    contacts.addAll(result.value.contacts)
                }
                else -> error = resultMessage(result)
            }
            loading = false
        }
        scope.launch {
            when (val result = app.api.avatar(username)) {
                is ApiResult.Success -> avatar = runCatching {
                    SkiaImage.makeFromEncoded(result.value.bytes).toComposeImageBitmap()
                }.getOrNull()
                else -> avatar = null
            }
        }
    }

    LaunchedEffect(username, tab) { load() }

    when {
        loading -> LoadingPane("Загружаем профиль…")
        error != null -> ErrorPane(error!!, ::load) { app.showProxyDialog = true }
        profile == null -> EmptyPane("Профиль не найден")
        else -> {
            val data = profile!!
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ScreenTitle(
                    data.user.username,
                    if (data.isSelf) "Ваш профиль и контактные данные" else "Профиль пользователя Fixer",
                    actions = {
                        if (!data.isSelf) Button(onClick = { app.openChat(data.user.username) }) {
                            Icon(Icons.Default.Chat, null)
                            Text("Написать", Modifier.padding(start = 6.dp))
                        }
                    },
                )
                Card(Modifier.fillMaxWidth(), colors = fixerCardColors()) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(Modifier.size(96.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                            if (avatar != null) {
                                Image(avatar!!, "Аватар ${data.user.username}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(data.user.username.firstOrNull()?.uppercase() ?: "?", style = MaterialTheme.typography.headlineLarge)
                                }
                            }
                        }
                        Column(Modifier.padding(start = 18.dp)) {
                            Text(data.user.username, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            Text("Заданий в этом разделе: ${data.tasks.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                if (data.isSelf) {
                    Card(Modifier.fillMaxWidth(), colors = fixerCardColors()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Аватар", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(enabled = !busy, onClick = {
                                    val file = NativeFiles.open("Выберите изображение") ?: return@OutlinedButton
                                    if (file.length() > 2 * 1024 * 1024) {
                                        actionError = "Аватар должен быть не больше 2 МБ"
                                        return@OutlinedButton
                                    }
                                    busy = true
                                    actionError = null
                                    scope.launch {
                                        when (val result = app.api.uploadAvatar(file)) {
                                            is ApiResult.Success -> { notice = "Аватар обновлён"; load() }
                                            else -> actionError = resultMessage(result)
                                        }
                                        busy = false
                                    }
                                }) {
                                    Icon(Icons.Default.Upload, null)
                                    Text("Загрузить", Modifier.padding(start = 6.dp))
                                }
                                TextButton(enabled = !busy, onClick = {
                                    busy = true
                                    scope.launch {
                                        when (val result = app.api.deleteAvatar()) {
                                            is ApiResult.Success -> { avatar = null; notice = "Аватар удалён" }
                                            else -> actionError = resultMessage(result)
                                        }
                                        busy = false
                                    }
                                }) { Text("Удалить аватар") }
                            }
                        }
                    }

                    Card(Modifier.fillMaxWidth(), colors = fixerCardColors()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Контакты", style = MaterialTheme.typography.titleMedium)
                            contacts.forEachIndexed { index, contact ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        contact.service,
                                        { contacts[index] = contact.copy(service = it) },
                                        Modifier.weight(0.8f),
                                        label = { Text("Сервис") },
                                        singleLine = true,
                                    )
                                    OutlinedTextField(
                                        contact.contact,
                                        { contacts[index] = contact.copy(contact = it) },
                                        Modifier.weight(1.2f),
                                        label = { Text("Контакт") },
                                        singleLine = true,
                                    )
                                    IconButton(onClick = { contacts.removeAt(index) }) {
                                        Icon(Icons.Default.Delete, "Удалить контакт")
                                    }
                                }
                            }
                            TextButton(onClick = { contacts.add(Contact()) }) {
                                Icon(Icons.Default.Add, null)
                                Text("Добавить контакт", Modifier.padding(start = 4.dp))
                            }
                            Button(enabled = !busy, onClick = {
                                val clean = contacts.filter { it.service.isNotBlank() && it.contact.isNotBlank() }
                                if (clean.size != contacts.size) {
                                    actionError = "Заполните сервис и контакт или удалите пустую строку"
                                    return@Button
                                }
                                busy = true
                                actionError = null
                                scope.launch {
                                    when (val result = app.api.replaceContacts(clean)) {
                                        is ApiResult.Success -> notice = "Контакты сохранены"
                                        else -> actionError = resultMessage(result)
                                    }
                                    busy = false
                                }
                            }) { Text("Сохранить контакты") }
                        }
                    }
                } else {
                    Card(Modifier.fillMaxWidth(), colors = fixerCardColors()) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Контакты", style = MaterialTheme.typography.titleMedium)
                            if (data.contacts.isEmpty()) Text("Контакты не указаны", Modifier.padding(top = 8.dp))
                            data.contacts.forEach { Text("${it.service}: ${it.contact}", Modifier.padding(top = 6.dp)) }
                        }
                    }
                }

                actionError?.let {
                    InlineError(it)
                    Row { TextButton(onClick = { app.showProxyDialog = true }) { Text("Настройки прокси") } }
                }
                notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = tab == "inprogress", onClick = { tab = "inprogress" }, label = { Text("Выполняется") })
                    FilterChip(selected = tab == "completed", onClick = { tab = "completed" }, label = { Text("Завершённые") })
                    FilterChip(selected = tab == "posted", onClick = { tab = "posted" }, label = { Text("Размещённые") })
                }
                if (data.tasks.isEmpty()) {
                    EmptyPane("В этом разделе пока нет заданий")
                } else {
                    data.tasks.forEach { task -> ProfileTaskCard(task) }
                }
            }
        }
    }
}

@Composable
private fun ProfileTaskCard(task: TaskSummary) {
    OutlinedCard(Modifier.fillMaxWidth(), colors = fixerCardColors()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(task.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Статус: ${when (task.status) { "booked" -> "в работе"; "completed" -> "завершено"; else -> "открыто" }}")
            task.bookedBy?.let { Text("Исполнитель: $it", style = MaterialTheme.typography.bodySmall) }
            Text(formatDate(task.createdAt), style = MaterialTheme.typography.bodySmall)
        }
    }
}
