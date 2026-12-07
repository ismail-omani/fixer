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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ismail.fixer.FixerAppState
import com.ismail.fixer.core.Contact

@Composable
fun AuthScreen(app: FixerAppState) {
    var register = remember { androidx.compose.runtime.mutableStateOf(false) }
    val username = remember { androidx.compose.runtime.mutableStateOf("") }
    val password = remember { androidx.compose.runtime.mutableStateOf("") }
    val password2 = remember { androidx.compose.runtime.mutableStateOf("") }
    val contacts = remember { mutableStateListOf(Contact("Telegram", "")) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Fixer", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            Text("Задания, исполнители и сообщения", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            Card(Modifier.width(480.dp), colors = fixerCardColors()) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !register.value, onClick = { register.value = false }, label = { Text("Вход") })
                        FilterChip(selected = register.value, onClick = { register.value = true }, label = { Text("Регистрация") })
                    }
                    OutlinedTextField(
                        username.value, { username.value = it }, Modifier.fillMaxWidth(),
                        label = { Text("Логин") }, singleLine = true, enabled = !app.authBusy,
                    )
                    OutlinedTextField(
                        password.value, { password.value = it }, Modifier.fillMaxWidth(),
                        label = { Text("Пароль") }, singleLine = true, enabled = !app.authBusy,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    if (register.value) {
                        OutlinedTextField(
                            password2.value, { password2.value = it }, Modifier.fillMaxWidth(),
                            label = { Text("Повторите пароль") }, singleLine = true, enabled = !app.authBusy,
                            visualTransformation = PasswordVisualTransformation(),
                        )
                        Text("Контакты для связи", style = MaterialTheme.typography.titleMedium)
                        contacts.forEachIndexed { index, contact ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    contact.service,
                                    { contacts[index] = contact.copy(service = it) },
                                    Modifier.weight(0.8f), label = { Text("Сервис") }, singleLine = true,
                                )
                                OutlinedTextField(
                                    contact.contact,
                                    { contacts[index] = contact.copy(contact = it) },
                                    Modifier.weight(1.2f), label = { Text("Контакт") }, singleLine = true,
                                )
                                IconButton(onClick = { if (contacts.size > 1) contacts.removeAt(index) }) {
                                    Icon(Icons.Default.Delete, "Удалить контакт")
                                }
                            }
                        }
                        TextButton(onClick = { contacts.add(Contact()) }) {
                            Icon(Icons.Default.Add, null); Spacer(Modifier.size(4.dp)); Text("Добавить контакт")
                        }
                    }
                    app.authError?.let { InlineError(it) }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !app.authBusy,
                        onClick = {
                            if (register.value) {
                                when {
                                    password.value != password2.value -> app.authError = "Пароли не совпадают"
                                    contacts.none { it.service.isNotBlank() && it.contact.isNotBlank() } ->
                                        app.authError = "Добавьте хотя бы один контакт"
                                    else -> app.register(
                                        username.value,
                                        password.value,
                                        password2.value,
                                        contacts.filter { it.service.isNotBlank() && it.contact.isNotBlank() },
                                    )
                                }
                            } else {
                                app.login(username.value, password.value)
                            }
                        },
                    ) {
                        if (app.authBusy) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (register.value) "Создать аккаунт" else "Войти")
                    }
                    OutlinedButton(
                        onClick = app::backToProxy,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !app.authBusy,
                    ) { Text("Настройки прокси") }
                }
            }
        }
    }
}
