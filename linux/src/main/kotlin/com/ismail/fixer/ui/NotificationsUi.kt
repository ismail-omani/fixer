package com.ismail.fixer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ismail.fixer.FixerAppState
import com.ismail.fixer.core.ApiResult
import com.ismail.fixer.core.AppNotification
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun NotificationsScreen(app: FixerAppState) {
    val scope = rememberCoroutineScope()
    var notifications by remember { mutableStateOf<List<AppNotification>>(emptyList()) }
    var unread by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }

    fun load(silent: Boolean = false) {
        if (!silent) {
            loading = true
            error = null
        }
        scope.launch {
            when (val result = app.api.notifications()) {
                is ApiResult.Success -> {
                    notifications = result.value.notifications
                    unread = result.value.unread
                }
                else -> if (!silent) error = resultMessage(result)
            }
            if (!silent) loading = false
        }
    }

    fun perform(action: suspend () -> ApiResult<Unit>) {
        scope.launch {
            when (val result = action()) {
                is ApiResult.Success -> { actionError = null; load() }
                else -> actionError = resultMessage(result)
            }
        }
    }

    LaunchedEffect(Unit) {
        load()
        while (isActive) {
            delay(10_000)
            load(silent = true)
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle("Уведомления", if (unread > 0) "Непрочитанных: $unread" else "Все уведомления прочитаны") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (unread > 0) OutlinedButton(onClick = { perform { app.api.notificationsReadAll() } }) {
                    Icon(Icons.Default.Done, null)
                    Text("Прочитать все", Modifier.padding(start = 6.dp))
                }
                OutlinedButton(onClick = { load() }, enabled = !loading) { Text("Обновить") }
            }
        }
        actionError?.let {
            InlineError(it)
            Row { TextButton(onClick = { app.showProxyDialog = true }) { Text("Настройки прокси") } }
        }
        Box(Modifier.weight(1f)) {
            when {
                loading -> LoadingPane("Загружаем уведомления…")
                error != null -> ErrorPane(error!!, { load() }) { app.showProxyDialog = true }
                notifications.isEmpty() -> EmptyPane("Уведомлений пока нет", "Отклики и новые сообщения появятся здесь")
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(notifications, key = { it.id }) { notification ->
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = if (!notification.isRead) CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                            ) else fixerCardColors(),
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Notifications, null, tint = MaterialTheme.colorScheme.primary)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(notification.russianText(), fontWeight = if (!notification.isRead) FontWeight.SemiBold else FontWeight.Normal)
                                        if (!notification.isRead) Badge(Modifier.padding(start = 8.dp)) { Text("Новое") }
                                    }
                                    Text(formatDate(notification.createdAt), style = MaterialTheme.typography.bodySmall)
                                }
                                if (!notification.isRead) {
                                    TextButton(onClick = { perform { app.api.notificationRead(notification.id) } }) { Text("Прочитано") }
                                }
                                IconButton(onClick = { perform { app.api.notificationDelete(notification.id) } }) {
                                    Icon(Icons.Default.Delete, "Удалить уведомление")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
