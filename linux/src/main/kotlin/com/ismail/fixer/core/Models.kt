package com.ismail.fixer.core

import org.json.JSONArray
import org.json.JSONObject

/** Модели точно соответствуют JSON API v1 сервера Fixer. */
data class User(val id: Int, val username: String)
data class Contact(val service: String = "", val contact: String = "")
data class TaskFile(val name: String) // имя безопасно нормализуется сервером

data class TaskSummary(
    val id: String,
    val title: String,
    val author: String,
    val createdAt: String,
    val status: String,
    val bookedBy: String?,
    val files: List<String>,
)

data class Refusal(val username: String, val reason: String)

data class TaskDetail(
    val summary: TaskSummary,
    val body: String,
    val refusals: List<Refusal>,
    val completionRequestedBy: String?,
    val completedAt: String?,
    val isAuthor: Boolean,
    val isExecutor: Boolean,
    val isRefused: Boolean,
    val canRespond: Boolean,
)

data class TopRow(val username: String, val done: Int, val active: Int)
data class UserSearchItem(val username: String, val hasChat: Boolean, val unread: Int)

data class UserProfile(
    val user: User,
    val isSelf: Boolean,
    val contacts: List<Contact>,
    val avatarUrl: String,
    val tasks: List<TaskSummary>,
    val tab: String,
)

data class AppNotification(
    val id: Long,
    val key: String,
    val params: Map<String, String>,
    val isRead: Boolean,
    val createdAt: String,
) {
    fun russianText(): String {
        val user = params["user"].orEmpty()
        val title = params["title"].orEmpty()
        val body = params["body"].orEmpty()
        return when (key) {
            "notify.respond" -> "$user откликнулся на ваше задание «$title»"
            "notify.refuse_author" -> "Автор отказался от ваших услуг в задании «$title»"
            "notify.refuse_executor" -> "Исполнитель $user отказался от задания «$title»"
            "notify.complete_request" -> "$user запросил завершение задания «$title»"
            "notify.complete_accepted" -> "Завершение задания «$title» подтверждено"
            "notify.complete_rejected" -> "Запрос на завершение задания «$title» отклонён"
            "notify.message" -> "$user: $body"
            "notify.session_new" -> "Новая сессия аккаунта: ${params["device"].orEmpty()}, ${params["ip"].orEmpty()}, ${params["city"].orEmpty()}"
            else -> params.values.joinToString(" ").ifBlank { "Новое уведомление" }
        }
    }
}

data class ChatMessage(
    val id: Long,
    val sender: String,
    val mine: Boolean,
    val body: String,
    val attachment: String?,
    val createdAt: String,
    val time: String,
)

data class Conversation(
    val id: Long,
    val otherName: String,
    val unread: Int,
    val last: ChatMessage?,
)

data class ChatHistory(
    val conversationId: Long,
    val otherUser: User,
    val messages: List<ChatMessage>,
)

data class NotificationsPage(
    val notifications: List<AppNotification>,
    val unread: Int,
    val chatUnread: Int,
)

data class BinaryData(val bytes: ByteArray, val contentType: String)

data class SessionInfo(
    val id: String,
    val kind: String,
    val device: String,
    val ip: String,
    val city: String,
    val createdAt: String,
    val lastActiveAt: String,
    val durationSeconds: Long,
    val durationText: String,
    val current: Boolean,
)

data class ReleaseAsset(val name: String, val url: String, val updatedAt: String)
data class ReleaseInfo(
    val version: String,
    val pageUrl: String,
    val assets: List<ReleaseAsset>,
) {
    fun appImageAsset(): ReleaseAsset? {
        val images = assets.filter {
            it.name.endsWith(".AppImage", ignoreCase = true) &&
                (it.name.contains("x86_64", ignoreCase = true) || it.name.contains("amd64", ignoreCase = true))
        }
        return images.firstOrNull { it.name.contains(version, ignoreCase = true) }
            ?: images.maxByOrNull { it.updatedAt }
    }
}

internal fun JSONObject.string(key: String, fallback: String = ""): String =
    if (!has(key) || isNull(key)) fallback else optString(key, fallback)

internal fun JSONObject.nullableString(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key, "").takeIf { it.isNotBlank() }

internal fun JSONObject.user(): User = User(optInt("id"), string("username"))

internal fun JSONObject.contact(): Contact = Contact(string("service"), string("contact"))

internal fun JSONObject.taskSummary(): TaskSummary = TaskSummary(
    id = string("id"),
    title = string("title"),
    author = string("author"),
    createdAt = string("created_at"),
    status = string("status"),
    bookedBy = nullableString("booked_by"),
    files = optJSONArray("files").stringList(),
)

internal fun JSONObject.taskDetail(): TaskDetail = TaskDetail(
    summary = taskSummary(),
    body = string("body"),
    refusals = optJSONArray("refusals").objectList { item ->
        Refusal(item.string("username"), item.string("reason"))
    },
    completionRequestedBy = nullableString("completion_requested_by"),
    completedAt = nullableString("completed_at"),
    isAuthor = optBoolean("is_author"),
    isExecutor = optBoolean("is_executor"),
    isRefused = optBoolean("is_refused"),
    canRespond = optBoolean("can_respond"),
)

internal fun JSONObject.message(): ChatMessage = ChatMessage(
    id = optLong("id"),
    sender = string("sender"),
    mine = optBoolean("mine"),
    body = string("body"),
    attachment = nullableString("attachment"),
    createdAt = string("created_at"),
    time = string("time"),
)

internal fun JSONArray?.stringList(): List<String> {
    if (this == null) return emptyList()
    return buildList {
        for (index in 0 until length()) {
            val value = opt(index)
            if (value != null && value != JSONObject.NULL) add(value.toString())
        }
    }
}

internal fun <T> JSONArray?.objectList(parser: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    return buildList {
        for (index in 0 until length()) {
            optJSONObject(index)?.let { add(parser(it)) }
        }
    }
}
