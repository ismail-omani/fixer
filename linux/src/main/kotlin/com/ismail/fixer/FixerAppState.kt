package com.ismail.fixer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ismail.fixer.core.ApiResult
import com.ismail.fixer.core.AppStorage
import com.ismail.fixer.core.FixerApi
import com.ismail.fixer.core.ProxySettings
import com.ismail.fixer.core.User
import com.ismail.fixer.core.UserMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

enum class AppStage { PROXY, CHECKING, LOGIN, MAIN }
enum class AppSection { TASKS, TOP, CHATS, NOTIFICATIONS, USERS, PROFILE, SETTINGS }

class FixerAppState {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val storage = AppStorage()
    val api = FixerApi(storage.proxy) { storage.token }

    var stage by mutableStateOf(AppStage.PROXY)
        private set
    var section by mutableStateOf(AppSection.TASKS)
    var currentUser by mutableStateOf<User?>(null)
        private set
    var profileUsername by mutableStateOf<String?>(null)
    var chatUsername by mutableStateOf<String?>(null)
    var unreadNotifications by mutableStateOf(0)
    var unreadChats by mutableStateOf(0)
    var proxySettings by mutableStateOf(storage.proxy)
        private set
    var showProxyDialog by mutableStateOf(false)

    var authBusy by mutableStateOf(false)
        private set
    var authError by mutableStateOf<String?>(null)
    var startupError by mutableStateOf<String?>(null)
        private set
    var startupNetwork by mutableStateOf(false)
        private set

    init {
        api.onUnauthorized = {
            scope.launch {
                if (stage == AppStage.MAIN || stage == AppStage.CHECKING) {
                    storage.clearToken()
                    currentUser = null
                    startupError = null
                    stage = AppStage.LOGIN
                    authError = "Сессия истекла. Войдите снова."
                }
            }
        }
    }

    fun applyProxy(settings: ProxySettings) {
        val checked = settings.validated()
        storage.saveProxy(checked)
        api.updateProxy(checked)
        proxySettings = checked
    }

    fun continueWithProxy(settings: ProxySettings) {
        applyProxy(settings)
        authError = null
        startupError = null
        if (storage.token.isBlank()) {
            stage = AppStage.LOGIN
        } else {
            stage = AppStage.CHECKING
            restoreSession()
        }
    }

    fun retryStartup() {
        startupError = null
        stage = AppStage.CHECKING
        restoreSession()
    }

    private fun restoreSession() {
        scope.launch {
            when (val result = api.me()) {
                is ApiResult.Success -> {
                    currentUser = result.value
                    startupError = null
                    stage = AppStage.MAIN
                }
                is ApiResult.ApiError -> {
                    if (result.httpStatus == 401) {
                        storage.clearToken()
                        stage = AppStage.LOGIN
                        authError = "Сессия истекла. Войдите снова."
                    } else {
                        startupNetwork = false
                        startupError = result.message
                    }
                }
                is ApiResult.NetworkError -> {
                    startupNetwork = true
                    startupError = UserMessages.CONNECTION
                }
            }
        }
    }

    fun login(username: String, password: String) {
        if (authBusy) return
        authBusy = true
        authError = null
        scope.launch {
            when (val result = api.login(username.trim(), password)) {
                is ApiResult.Success -> acceptAuthentication(result.value)
                is ApiResult.ApiError -> authError = result.message
                is ApiResult.NetworkError -> authError = UserMessages.CONNECTION
            }
            authBusy = false
        }
    }

    fun register(username: String, password: String, password2: String, contacts: List<com.ismail.fixer.core.Contact>) {
        if (authBusy) return
        authBusy = true
        authError = null
        scope.launch {
            when (val result = api.register(username.trim(), password, password2, contacts)) {
                is ApiResult.Success -> acceptAuthentication(result.value)
                is ApiResult.ApiError -> authError = result.message
                is ApiResult.NetworkError -> authError = UserMessages.CONNECTION
            }
            authBusy = false
        }
    }

    private fun acceptAuthentication(authentication: Pair<String, User>) {
        val (token, user) = authentication
        if (token.isBlank()) {
            authError = "Сервер не выдал токен входа. Повторите попытку."
            return
        }
        storage.saveToken(token)
        currentUser = user
        section = AppSection.TASKS
        stage = AppStage.MAIN
        authError = null
    }

    fun openProfile(username: String) {
        profileUsername = username
        section = AppSection.PROFILE
    }

    fun openChat(username: String) {
        chatUsername = username
        section = AppSection.CHATS
    }

    fun logout() {
        scope.launch { api.logout() }
        storage.clearToken()
        currentUser = null
        section = AppSection.TASKS
        authError = null
        stage = AppStage.LOGIN
    }

    fun backToProxy() {
        if (stage == AppStage.CHECKING) startupError = null
        stage = AppStage.PROXY
    }

    fun close() {
        scope.cancel()
        api.close()
    }
}
