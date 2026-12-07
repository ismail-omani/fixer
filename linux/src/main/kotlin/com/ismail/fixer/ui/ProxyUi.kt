package com.ismail.fixer.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.ismail.fixer.core.ApiResult
import com.ismail.fixer.core.FixerApi
import com.ismail.fixer.core.ProxyMode
import com.ismail.fixer.core.ProxySettings
import com.ismail.fixer.core.UserMessages
import kotlinx.coroutines.launch

@Composable
fun ProxyStartupScreen(
    initial: ProxySettings,
    api: FixerApi,
    onApply: (ProxySettings) -> Unit,
    onContinue: (ProxySettings) -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Fixer", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            Text("Настройка соединения", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(
                "Проверьте параметры перед входом. Сохранённые настройки можно использовать снова.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            ProxyEditor(initial, api, onApply, continueLabel = "Продолжить", onContinue = onContinue)
        }
    }
}

@Composable
fun ProxySettingsDialog(
    initial: ProxySettings,
    api: FixerApi,
    onApply: (ProxySettings) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.width(620.dp), colors = fixerCardColors()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
                Text("Настройки прокси", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))
                ProxyEditor(
                    initial = initial,
                    api = api,
                    onApply = onApply,
                    continueLabel = "Сохранить",
                    onContinue = { onApply(it); onDismiss() },
                    onCancel = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun ProxyEditor(
    initial: ProxySettings,
    api: FixerApi,
    onApply: (ProxySettings) -> Unit,
    continueLabel: String,
    onContinue: (ProxySettings) -> Unit,
    onCancel: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(initial.mode) }
    var address by remember { mutableStateOf(initial.displayAddress()) }
    var host by remember { mutableStateOf(initial.host) }
    var port by remember { mutableStateOf(initial.port.toString()) }
    var username by remember { mutableStateOf(initial.username) }
    var password by remember { mutableStateOf(initial.password) }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }

    fun resolve(): ProxySettings {
        val settings = if (mode == ProxyMode.DIRECT) {
            ProxySettings(ProxyMode.DIRECT)
        } else if (address.isNotBlank()) {
            ProxySettings.parse(address, mode, username, password)
        } else {
            ProxySettings(mode, host, port.toIntOrNull() ?: -1, username, password).validated()
        }
        return settings.validated()
    }

    fun applyAndContinue() {
        try {
            val settings = resolve()
            failed = false
            status = null
            onApply(settings)
            onContinue(settings)
        } catch (error: IllegalArgumentException) {
            failed = true
            status = error.message ?: "Некорректные настройки прокси."
        }
    }

    Card(Modifier.width(560.dp), colors = fixerCardColors()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Способ подключения", style = MaterialTheme.typography.titleMedium)
            ProxyMode.entries.forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = mode == item,
                        onClick = {
                            mode = item
                            address = ""
                            status = null
                        },
                    )
                    Text(item.title)
                }
            }
            if (mode != ProxyMode.DIRECT) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { input ->
                        address = input
                        runCatching { ProxySettings.parse(input, mode, username, password) }.getOrNull()?.let {
                            mode = it.mode
                            host = it.host
                            port = it.port.toString()
                            if (it.username.isNotBlank()) username = it.username
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Полный адрес (необязательно)") },
                    placeholder = { Text("socks5://user:password@host:1080") },
                    singleLine = true,
                    supportingText = { Text("Можно вставить адрес целиком или заполнить поля ниже") },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it; address = "" },
                        modifier = Modifier.weight(1f),
                        label = { Text("Сервер") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5); address = "" },
                        modifier = Modifier.width(120.dp),
                        label = { Text("Порт") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Имя пользователя (необязательно)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Пароль прокси (необязательно)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    supportingText = { Text("Пароль не сохраняется на диск и не выводится в журнал") },
                )
            }
            status?.let {
                Text(it, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    enabled = !testing,
                    onClick = {
                        try {
                            val settings = resolve()
                            onApply(settings)
                            scope.launch {
                                testing = true
                                status = null
                                when (val result = api.health()) {
                                    is ApiResult.Success -> {
                                        failed = false
                                        status = "Соединение установлено. API доступен."
                                    }
                                    is ApiResult.ApiError -> {
                                        failed = true
                                        status = result.message
                                    }
                                    is ApiResult.NetworkError -> {
                                        failed = true
                                        status = UserMessages.CONNECTION
                                    }
                                }
                                testing = false
                            }
                        } catch (error: IllegalArgumentException) {
                            failed = true
                            status = error.message
                        }
                    },
                ) {
                    if (testing) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Проверить соединение")
                }
                Button(onClick = ::applyAndContinue, enabled = !testing) { Text(continueLabel) }
                onCancel?.let { TextButton(onClick = it) { Text("Отмена") } }
            }
        }
    }
}
