package com.ismail.fixer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ismail.fixer.Fixer
import com.ismail.fixer.FixerAppState
import com.ismail.fixer.core.ApiResult
import com.ismail.fixer.core.SelfUpdater
import com.ismail.fixer.core.SessionInfo
import com.ismail.fixer.core.UpdateCheck
import com.ismail.fixer.core.UserMessages
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(app: FixerAppState) {
    val scope = rememberCoroutineScope()
    val updater = remember { SelfUpdater(app.api) }
    var checking by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<UpdateCheck?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var sessions by remember { mutableStateOf<List<SessionInfo>>(emptyList()) }
    var sessionsLoading by remember { mutableStateOf(true) }
    var sessionsError by remember { mutableStateOf<String?>(null) }

    fun loadSessions() {
        sessionsLoading = true
        sessionsError = null
        scope.launch {
            when (val result = app.api.sessions()) {
                is ApiResult.Success -> sessions = result.value
                else -> sessionsError = resultMessage(result)
            }
            sessionsLoading = false
        }
    }

    LaunchedEffect(Unit) { loadSessions() }

    fun checkUpdates() {
        if (checking) return
        checking = true
        status = null
        scope.launch {
            when (val result = updater.check()) {
                is ApiResult.Success -> {
                    update = result.value
                    status = if (result.value.newer) {
                        "Доступна версия ${result.value.release.version}"
                    } else {
                        "Установлена последняя версия Fixer."
                    }
                }
                is ApiResult.ApiError -> status = result.message
                is ApiResult.NetworkError -> status = UserMessages.CONNECTION
            }
            checking = false
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenTitle("Настройки", "Fixer ${Fixer.VERSION} · ${app.currentUser?.username.orEmpty()}")

        Card(Modifier.fillMaxWidth(), colors = fixerCardColors()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Подключение", style = MaterialTheme.typography.titleMedium)
                val proxy = app.proxySettings
                Text(if (proxy.enabled) "${proxy.mode.title}: ${proxy.displayAddress()}" else "Прямое подключение без прокси")
                Text(
                    "Прокси применяется к API, чатам, изображениям, файлам и обновлениям.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { app.showProxyDialog = true }) {
                    Icon(Icons.Default.Settings, null)
                    Text("Изменить прокси", Modifier.padding(start = 6.dp))
                }
            }
        }

        Card(Modifier.fillMaxWidth(), colors = fixerCardColors()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Сессии аккаунта", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Активные входы на сайте и в приложении",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(onClick = ::loadSessions, enabled = !sessionsLoading) { Text("Обновить") }
                }
                when {
                    sessionsLoading -> CircularProgressIndicator()
                    sessionsError != null -> {
                        InlineError(sessionsError!!)
                        Row {
                            TextButton(onClick = ::loadSessions) { Text("Повторить") }
                            TextButton(onClick = { app.showProxyDialog = true }) { Text("Настройки прокси") }
                        }
                    }
                    sessions.isEmpty() -> Text("Активных сессий не найдено")
                    else -> sessions.forEach { session -> SessionCard(session) }
                }
            }
        }

        Card(Modifier.fillMaxWidth(), colors = fixerCardColors()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Обновления", style = MaterialTheme.typography.titleMedium)
                Text("Текущая версия: ${Fixer.VERSION}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = ::checkUpdates, enabled = !checking && !installing) {
                        if (checking) CircularProgressIndicator(Modifier.padding(end = 6.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Default.Refresh, null)
                        Text("Проверить", Modifier.padding(start = 6.dp))
                    }
                    OutlinedButton(onClick = { openExternal(SelfUpdater.RELEASE_PAGE) }) {
                        Icon(Icons.Default.OpenInNew, null)
                        Text("Страница релиза", Modifier.padding(start = 6.dp))
                    }
                }
                update?.takeIf { it.newer }?.let { available ->
                    Button(enabled = !installing, onClick = {
                        installing = true
                        status = "Скачиваем и устанавливаем обновление…"
                        scope.launch {
                            when (val result = updater.install(available)) {
                                is ApiResult.Success -> {
                                    status = "Обновление установлено. Перезапускаем Fixer…"
                                    updater.relaunch(result.value)
                                    installing = false
                                }
                                is ApiResult.ApiError -> { status = result.message; installing = false }
                                is ApiResult.NetworkError -> { status = UserMessages.CONNECTION; installing = false }
                            }
                        }
                    }) {
                        Icon(Icons.Default.SystemUpdate, null)
                        Text("Установить ${available.release.version}", Modifier.padding(start = 6.dp))
                    }
                }
                status?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary)
                    if (it == UserMessages.CONNECTION) {
                        Row {
                            TextButton(onClick = ::checkUpdates) { Text("Повторить") }
                            TextButton(onClick = { app.showProxyDialog = true }) { Text("Настройки прокси") }
                        }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth(), colors = fixerCardColors()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Аккаунт", style = MaterialTheme.typography.titleMedium)
                Text("Вы вошли как ${app.currentUser?.username.orEmpty()}")
                OutlinedButton(onClick = app::logout) {
                    Icon(Icons.Default.Logout, null)
                    Text("Выйти из аккаунта", Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun SessionCard(session: SessionInfo) {
    Surface(
        color = if (session.current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    session.device,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (session.current) Badge { Text("Текущая сессия") }
            }
            Text("Тип: ${if (session.kind == "desktop") "Desktop" else "Сайт"}")
            Text("IP: ${session.ip} · Город: ${session.city}")
            Text("Длительность: ${session.durationText}")
            Text(
                "Последняя активность: ${formatDate(session.lastActiveAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
