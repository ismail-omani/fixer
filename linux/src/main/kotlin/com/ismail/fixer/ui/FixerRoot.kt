package com.ismail.fixer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ismail.fixer.AppSection
import com.ismail.fixer.AppStage
import com.ismail.fixer.FixerAppState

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
    Row(Modifier.fillMaxSize()) {
        NavigationRail {
            Text("Fixer", Modifier.padding(vertical = 20.dp), style = MaterialTheme.typography.titleLarge)
            val items = listOf(
                Triple(AppSection.TASKS, Icons.Default.Assignment, "Задания"),
                Triple(AppSection.TOP, Icons.Default.EmojiEvents, "Рейтинг"),
                Triple(AppSection.CHATS, Icons.Default.Chat, "Чаты"),
                Triple(AppSection.NOTIFICATIONS, Icons.Default.Notifications, "Уведомления"),
                Triple(AppSection.USERS, Icons.Default.People, "Люди"),
                Triple(AppSection.PROFILE, Icons.Default.AccountCircle, "Профиль"),
                Triple(AppSection.SETTINGS, Icons.Default.Settings, "Настройки"),
            )
            items.forEach { (section, icon, title) ->
                NavigationRailItem(
                    selected = app.section == section,
                    onClick = { app.section = section },
                    icon = { androidx.compose.material3.Icon(icon, title) },
                    label = { Text(title) },
                )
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
