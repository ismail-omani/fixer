package com.ismail.fixer.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ismail.fixer.AppSection
import com.ismail.fixer.AppStage
import com.ismail.fixer.FixerAppState
import com.ismail.fixer.core.ApiResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun FixerRoot(app: FixerAppState) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (app.stage) {
            AppStage.PROXY -> ProxyStartupScreen(app.proxySettings, app.api, app::applyProxy, app::continueWithProxy)
            AppStage.CHECKING -> app.startupError?.let { message ->
                ErrorPane(
                    message = message,
                    onRetry = app::retryStartup,
                    onProxy = app::backToProxy,
                )
            } ?: LoadingPane("Проверяем сохранённую сессию…")
            AppStage.LOGIN -> AuthScreen(app)
            AppStage.MAIN -> MainShell(app)
        }
        if (app.showProxyDialog) {
            ProxySettingsDialog(
                initial = app.proxySettings,
                api = app.api,
                onApply = app::applyProxy,
                onDismiss = { app.showProxyDialog = false },
            )
        }
    }
}

@Composable
private fun MainShell(app: FixerAppState) {
    var menuOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(Unit) {
        while (isActive) {
            when (val result = app.api.notifications()) {
                is ApiResult.Success -> {
                    app.unreadNotifications = result.value.unread
                    app.unreadChats = result.value.chatUnread
                }
                else -> Unit
            }
            delay(10_000)
        }
    }

    Column(Modifier.fillMaxSize().background(colors.background)) {
        Surface(color = colors.surface, shadowElevation = 2.dp) {
            Column {
                Row(
                    Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)),
                        color = colors.primary,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                "F",
                                color = colors.onPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Fixer",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.onSurface,
                    )
                    Spacer(Modifier.weight(1f))
                    Box {
                        OutlinedButton(
                            onClick = { menuOpen = true },
                            modifier = Modifier.size(48.dp, 44.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                        ) {
                            Icon(Icons.Default.Menu, "Открыть меню")
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            modifier = Modifier.width(250.dp).background(colors.surface),
                        ) {
                            val items = listOf(
                                Triple(AppSection.TASKS, Icons.Default.Assignment, "Задания"),
                                Triple(AppSection.CHATS, Icons.Default.Chat, "Чаты"),
                                Triple(AppSection.TOP, Icons.Default.EmojiEvents, "Рейтинг"),
                                Triple(AppSection.NOTIFICATIONS, Icons.Default.Notifications, "Уведомления"),
                                Triple(AppSection.USERS, Icons.Default.People, "Люди"),
                                Triple(AppSection.PROFILE, Icons.Default.AccountCircle, "Профиль"),
                                Triple(AppSection.SETTINGS, Icons.Default.Settings, "Настройки"),
                            )
                            items.forEach { (section, icon, title) ->
                                DropdownMenuItem(
                                    text = { Text(title) },
                                    leadingIcon = { Icon(icon, null) },
                                    trailingIcon = {
                                        val count = when (section) {
                                            AppSection.CHATS -> app.unreadChats
                                            AppSection.NOTIFICATIONS -> app.unreadNotifications
                                            else -> 0
                                        }
                                        if (count > 0) {
                                            Badge { Text(if (count > 99) "99+" else count.toString()) }
                                        } else if (app.section == section) {
                                            Icon(Icons.Default.Check, null, tint = colors.primary)
                                        }
                                    },
                                    onClick = {
                                        app.section = section
                                        menuOpen = false
                                    },
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Выйти", color = colors.error) },
                                leadingIcon = { Icon(Icons.Default.Logout, null, tint = colors.error) },
                                onClick = {
                                    menuOpen = false
                                    app.logout()
                                },
                            )
                        }
                    }
                }
                HorizontalDivider(color = colors.outline)
            }
        }
        Box(Modifier.weight(1f).fillMaxSize().padding(20.dp)) {
            when (app.section) {
                AppSection.TASKS -> TasksScreen(app)
                AppSection.TOP -> TopScreen(app)
                AppSection.CHATS -> ChatsScreen(app)
                AppSection.NOTIFICATIONS -> NotificationsScreen(app)
                AppSection.USERS -> UsersScreen(app)
                AppSection.PROFILE -> ProfileScreen(app)
                AppSection.SETTINGS -> SettingsScreen(app)
            }
        }
    }
}
