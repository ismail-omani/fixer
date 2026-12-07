package com.ismail.fixer.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ismail.fixer.FixerAppState
import com.ismail.fixer.core.ApiResult
import com.ismail.fixer.core.UserSearchItem
import kotlinx.coroutines.launch

@Composable
fun UsersScreen(app: FixerAppState) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var users by remember { mutableStateOf<List<UserSearchItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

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

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle("Люди", "Найдите пользователя, откройте профиль или начните переписку")
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Поиск по логину") },
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                OutlinedButton(onClick = ::search, enabled = !loading) { Text("Найти") }
            },
        )
        Box(Modifier.weight(1f)) {
            when {
                loading -> LoadingPane("Загружаем пользователей…")
                error != null -> ErrorPane(error!!, ::search) { app.showProxyDialog = true }
                users.isEmpty() -> EmptyPane("Пользователи не найдены", "Попробуйте изменить запрос")
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(users, key = { it.username }) { user ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.AccountCircle, null, tint = MaterialTheme.colorScheme.primary)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp).clickable { app.openProfile(user.username) }) {
                                    Text(user.username, fontWeight = FontWeight.SemiBold)
                                    if (user.hasChat) Text("У вас уже есть переписка", style = MaterialTheme.typography.bodySmall)
                                }
                                if (user.unread > 0) Badge { Text(user.unread.toString()) }
                                OutlinedButton(onClick = { app.openChat(user.username) }) {
                                    Icon(Icons.Default.Chat, null)
                                    Text("Написать", Modifier.padding(start = 6.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
