package com.ismail.fixer.core

import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

/**
 * Единый HTTP-слой: API, изображения, файлы и обновления используют один
 * сменяемый OkHttpClient и одинаково обрабатывают ошибки и прокси.
 */
class FixerApi(
    initialProxy: ProxySettings,
    private val tokenProvider: () -> String,
) {
    private data class ClientHolder(val settings: ProxySettings, val client: okhttp3.OkHttpClient)

    @Volatile private var holder = ClientHolder(initialProxy, HttpClients.create(initialProxy))
    var onUnauthorized: () -> Unit = {}

    @Synchronized
    fun updateProxy(settings: ProxySettings) {
        val checked = settings.validated()
        val previous = holder
        holder = ClientHolder(checked, HttpClients.create(checked))
        HttpClients.close(previous.client)
    }

    fun close() = HttpClients.close(holder.client)

    suspend fun health(): ApiResult<Unit> = json(
        Request.Builder().url(endpoint("health")).get(), authenticated = false,
    ) { }

    suspend fun login(username: String, password: String): ApiResult<Pair<String, User>> = json(
        Request.Builder().url(endpoint("auth/login")).post(
            JSONObject().put("username", username).put("password", password).asJsonBody(),
        ), authenticated = false,
    ) { root ->
        root.string("token") to root.getJSONObject("user").user()
    }

    suspend fun register(
        username: String,
        password: String,
        password2: String,
        contacts: List<Contact>,
    ): ApiResult<Pair<String, User>> = json(
        Request.Builder().url(endpoint("auth/register")).post(
            JSONObject()
                .put("username", username)
                .put("password", password)
                .put("password2", password2)
                .put("contacts", JSONArray().apply {
                    contacts.forEach { item ->
                        put(JSONObject().put("service", item.service).put("contact", item.contact))
                    }
                }).asJsonBody(),
        ), authenticated = false,
    ) { root ->
        root.string("token") to root.getJSONObject("user").user()
    }

    suspend fun logout(): ApiResult<Unit> = json(
        Request.Builder().url(endpoint("auth/logout")).post(emptyBody()),
    ) { }

    suspend fun me(): ApiResult<User> = json(
        Request.Builder().url(endpoint("auth/me")).get(),
    ) { it.getJSONObject("user").user() }

    suspend fun tasks(mode: String, query: String): ApiResult<List<TaskSummary>> = json(
        Request.Builder().url(endpoint("tasks", mapOf("mode" to mode, "q" to query))).get(),
    ) { root -> root.optJSONArray("tasks").objectList { it.taskSummary() } }

    suspend fun task(id: String): ApiResult<TaskDetail> = json(
        Request.Builder().url(endpoint("tasks/$id")).get(),
    ) { it.getJSONObject("task").taskDetail() }

    suspend fun createTask(title: String, text: String, files: List<File>): ApiResult<TaskDetail> =
        json(Request.Builder().url(endpoint("tasks")).post(taskMultipart(title, text, files)),) {
            it.getJSONObject("task").taskDetail()
        }

    suspend fun updateTask(
        id: String,
        title: String,
        text: String,
        files: List<File>,
        deleteFiles: List<String>,
    ): ApiResult<TaskDetail> = json(
        Request.Builder().url(endpoint("tasks/$id")).put(taskMultipart(title, text, files, deleteFiles)),
    ) { it.getJSONObject("task").taskDetail() }

    suspend fun deleteTask(id: String): ApiResult<Unit> = json(
        Request.Builder().url(endpoint("tasks/$id")).delete(),
    ) { }

    suspend fun respond(id: String): ApiResult<TaskDetail> = taskAction(id, "respond")

    suspend fun refuse(id: String, reason: String): ApiResult<TaskDetail> = taskAction(
        id, "refuse", JSONObject().put("reason", reason),
    )

    suspend fun refuseExecutor(id: String, username: String, reason: String): ApiResult<TaskDetail> = taskAction(
        id, "refuse-executor", JSONObject().put("username", username).put("reason", reason),
    )

    suspend fun completeRequest(id: String): ApiResult<TaskDetail> = taskAction(id, "complete-request")

    suspend fun completeRespond(id: String, action: String): ApiResult<TaskDetail> = taskAction(
        id, "complete-respond", JSONObject().put("action", action),
    )

    private suspend fun taskAction(
        id: String,
        action: String,
        body: JSONObject = JSONObject(),
    ): ApiResult<TaskDetail> = json(
        Request.Builder().url(endpoint("tasks/$id/$action")).post(body.asJsonBody()),
    ) { it.getJSONObject("task").taskDetail() }

    suspend fun downloadTaskFile(taskId: String, name: String, destination: Path): ApiResult<Path> = download(
        Request.Builder().url(endpoint("tasks/$taskId/files/$name")).get(), destination, authenticated = true,
    )

    suspend fun top(): ApiResult<List<TopRow>> = json(
        Request.Builder().url(endpoint("top")).get(),
    ) { root ->
        root.optJSONArray("rows").objectList {
            TopRow(it.string("username"), it.optInt("done"), it.optInt("active"))
        }
    }

    suspend fun searchUsers(query: String): ApiResult<List<UserSearchItem>> = json(
        Request.Builder().url(endpoint("users/search", mapOf("q" to query))).get(),
    ) { root ->
        root.optJSONArray("users").objectList {
            UserSearchItem(it.string("username"), it.optBoolean("has_chat"), it.optInt("unread"))
        }
    }

    suspend fun profile(username: String, tab: String = "inprogress"): ApiResult<UserProfile> = json(
        Request.Builder().url(endpoint("users/$username", mapOf("tab" to tab))).get(),
    ) { root ->
        UserProfile(
            user = root.getJSONObject("user").user(),
            isSelf = root.optBoolean("is_self"),
            contacts = root.optJSONArray("contacts").objectList { it.contact() },
            avatarUrl = root.string("avatar_url"),
            tasks = root.optJSONArray("tasks").objectList { it.taskSummary() },
            tab = root.string("tab", "inprogress"),
        )
    }

    suspend fun replaceContacts(contacts: List<Contact>): ApiResult<List<Contact>> = json(
        Request.Builder().url(endpoint("users/me/contacts")).put(
            JSONObject().put("contacts", JSONArray().apply {
                contacts.forEach { put(JSONObject().put("service", it.service).put("contact", it.contact)) }
            }).asJsonBody(),
        ),
    ) { root -> root.optJSONArray("contacts").objectList { it.contact() } }

    suspend fun uploadAvatar(file: File): ApiResult<Unit> {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("avatar", File(file.name).name, file.asRequestBody(null))
            .build()
        return json(Request.Builder().url(endpoint("users/me/avatar")).post(body)) { }
    }

    suspend fun deleteAvatar(): ApiResult<Unit> = json(
        Request.Builder().url(endpoint("users/me/avatar")).delete(),
    ) { }

    suspend fun avatar(username: String): ApiResult<BinaryData> = bytes(
        Request.Builder().url(endpoint("users/$username/avatar")).get(), authenticated = true,
    )

    suspend fun sessions(): ApiResult<List<SessionInfo>> = json(
        Request.Builder().url(endpoint("sessions")).get(),
    ) { root ->
        root.optJSONArray("sessions").objectList { item ->
            SessionInfo(
                id = item.string("id"),
                kind = item.string("kind"),
                device = item.string("device"),
                ip = item.string("ip"),
                city = item.string("city"),
                createdAt = item.string("created_at"),
                lastActiveAt = item.string("last_active_at"),
                durationSeconds = item.optLong("duration_seconds"),
                durationText = item.string("duration_text"),
                current = item.optBoolean("current"),
            )
        }
    }

    suspend fun notifications(): ApiResult<NotificationsPage> = json(
        Request.Builder().url(endpoint("notifications")).get(),
    ) { root ->
        NotificationsPage(
            notifications = root.optJSONArray("notifications").objectList { item ->
                val params = mutableMapOf<String, String>()
                item.optJSONObject("params")?.let { objectValue ->
                    objectValue.keys().forEach { key ->
                        if (!objectValue.isNull(key)) params[key] = objectValue.optString(key)
                    }
                }
                AppNotification(
                    id = item.optLong("id"),
                    key = item.string("key"),
                    params = params,
                    isRead = item.optBoolean("is_read"),
                    createdAt = item.string("created_at"),
                )
            },
            unread = root.optInt("unread"),
            chatUnread = root.optInt("chat_unread"),
        )
    }

    suspend fun notificationRead(id: Long): ApiResult<Unit> = json(
        Request.Builder().url(endpoint("notifications/$id/read")).post(emptyBody()),
    ) { }

    suspend fun notificationsReadAll(): ApiResult<Unit> = json(
        Request.Builder().url(endpoint("notifications/read-all")).post(emptyBody()),
    ) { }

    suspend fun notificationDelete(id: Long): ApiResult<Unit> = json(
        Request.Builder().url(endpoint("notifications/$id")).delete(),
    ) { }

    suspend fun chats(): ApiResult<List<Conversation>> = json(
        Request.Builder().url(endpoint("chats")).get(),
    ) { root ->
        root.optJSONArray("chats").objectList { item ->
            Conversation(
                id = item.optLong("id"),
                otherName = item.string("other_name"),
                unread = item.optInt("unread"),
                last = item.optJSONObject("last")?.message(),
            )
        }
    }

    suspend fun chatMessages(username: String, after: Long? = null): ApiResult<ChatHistory> = json(
        Request.Builder().url(
            endpoint("chats/$username/messages", after?.let { mapOf("after" to it.toString()) } ?: emptyMap()),
        ).get(),
    ) { root ->
        ChatHistory(
            conversationId = root.optLong("conversation_id"),
            otherUser = root.getJSONObject("other_user").user(),
            messages = root.optJSONArray("messages").objectList { it.message() },
        )
    }

    suspend fun sendMessage(username: String, bodyText: String, attachment: File?): ApiResult<ChatMessage> {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("body", bodyText)
            .apply {
                attachment?.let { addFormDataPart("attachment", File(it.name).name, it.asRequestBody(null)) }
            }.build()
        return json(Request.Builder().url(endpoint("chats/$username/messages")).post(body)) {
            it.getJSONObject("message").message()
        }
    }

    suspend fun markChatRead(username: String): ApiResult<Unit> = json(
        Request.Builder().url(endpoint("chats/$username/read")).post(emptyBody()),
    ) { }

    suspend fun downloadChatAttachment(
        username: String,
        name: String,
        destination: Path,
    ): ApiResult<Path> = download(
        Request.Builder().url(endpoint("chats/$username/attachments/$name")).get(), destination, authenticated = true,
    )

    suspend fun latestRelease(): ApiResult<ReleaseInfo> = json(
        Request.Builder()
            .url("https://api.github.com/repos/ismail-omani/fixer/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .get(),
        authenticated = false,
    ) { root ->
        ReleaseInfo(
            version = root.string("tag_name").removePrefix("v"),
            pageUrl = root.string("html_url", "https://github.com/ismail-omani/fixer/releases/latest"),
            assets = root.optJSONArray("assets").objectList {
                ReleaseAsset(it.string("name"), it.string("browser_download_url"), it.string("updated_at"))
            },
        )
    }

    suspend fun downloadRelease(url: String, destination: Path): ApiResult<Path> = download(
        Request.Builder().url(url).header("Accept", "application/octet-stream").get(),
        destination,
        authenticated = false,
    )

    private fun endpoint(path: String, query: Map<String, String?> = emptyMap()): HttpUrl {
        val builder = BASE_URL.newBuilder()
        path.trim('/').split('/').filter { it.isNotEmpty() }.forEach(builder::addPathSegment)
        query.forEach { (key, value) -> if (value != null) builder.addQueryParameter(key, value) }
        return builder.build()
    }

    private fun Request.Builder.prepare(authenticated: Boolean): Request.Builder {
        header("Accept", "application/json")
        header("Accept-Language", "ru")
        header("X-Device-Name", "Fixer Linux")
        header("User-Agent", "Fixer/${SelfUpdater.APP_VERSION} (Linux x86_64)")
        if (authenticated) {
            tokenProvider().takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") }
        }
        return this
    }

    private suspend fun <T> json(
        builder: Request.Builder,
        authenticated: Boolean = true,
        parser: (JSONObject) -> T,
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        val request = builder.prepare(authenticated).build()
        val current = holder
        try {
            ScopedProxyAuthenticator.around(current.settings) {
                current.client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        if (response.code == 401 && authenticated) onUnauthorized()
                        return@use parseApiError(response.code, body)
                    }
                    val root = if (body.isBlank()) JSONObject() else JSONObject(body)
                    ApiResult.Success(parser(root))
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            error.networkResult(current.settings)
        } catch (_: Exception) {
            invalidResponse()
        }
    }

    private suspend fun bytes(builder: Request.Builder, authenticated: Boolean): ApiResult<BinaryData> =
        withContext(Dispatchers.IO) {
            val current = holder
            try {
                val request = builder.prepare(authenticated).build()
                ScopedProxyAuthenticator.around(current.settings) {
                    current.client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            val body = response.body?.string().orEmpty()
                            if (response.code == 401 && authenticated) onUnauthorized()
                            return@use parseApiError(response.code, body)
                        }
                        val data = response.body?.bytes() ?: ByteArray(0)
                        ApiResult.Success(BinaryData(data, response.header("Content-Type").orEmpty()))
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: IOException) {
                error.networkResult(current.settings)
            } catch (_: Exception) {
                invalidResponse()
            }
        }

    private suspend fun download(
        builder: Request.Builder,
        destination: Path,
        authenticated: Boolean,
    ): ApiResult<Path> = withContext(Dispatchers.IO) {
        val current = holder
        val parent = destination.toAbsolutePath().parent
        var temporary: Path? = null
        try {
            if (parent != null) Files.createDirectories(parent)
            temporary = Files.createTempFile(parent, ".fixer-download-", ".part")
            val request = builder.prepare(authenticated).build()
            ScopedProxyAuthenticator.around(current.settings) {
                current.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val body = response.body?.string().orEmpty()
                        if (response.code == 401 && authenticated) onUnauthorized()
                        return@use parseApiError(response.code, body)
                    }
                    val body = response.body ?: return@use invalidResponse("empty_download")
                    body.byteStream().use { input ->
                        Files.newOutputStream(temporary).use { output -> input.copyTo(output) }
                    }
                    runCatching {
                        Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                    }.getOrElse {
                        Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING)
                    }
                    ApiResult.Success(destination)
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            error.networkResult(current.settings)
        } catch (_: Exception) {
            invalidResponse("download_failed")
        } finally {
            temporary?.let { runCatching { Files.deleteIfExists(it) } }
        }
    }

    private fun IOException.networkResult(settings: ProxySettings): ApiResult.NetworkError {
        val reason = when (this) {
            is SocketTimeoutException -> ApiResult.NetworkError.Reason.TIMEOUT
            is UnknownHostException -> ApiResult.NetworkError.Reason.DNS
            is ConnectException, is SocketException -> if (settings.enabled) {
                ApiResult.NetworkError.Reason.PROXY
            } else ApiResult.NetworkError.Reason.IO
            else -> ApiResult.NetworkError.Reason.IO
        }
        return ApiResult.NetworkError(reason)
    }

    private fun taskMultipart(
        title: String,
        text: String,
        files: List<File>,
        deleteFiles: List<String> = emptyList(),
    ): MultipartBody = MultipartBody.Builder().setType(MultipartBody.FORM)
        .addFormDataPart("title", title)
        .addFormDataPart("text", text)
        .apply {
            files.forEach { file -> addFormDataPart("files", File(file.name).name, file.asRequestBody(null)) }
            deleteFiles.forEach { addFormDataPart("delete_files", File(it).name) }
        }.build()

    private fun JSONObject.asJsonBody(): RequestBody = toString().toRequestBody(JSON_TYPE)
    private fun emptyBody(): RequestBody = ByteArray(0).toRequestBody(null)

    companion object {
        val SERVER: String = System.getenv("FIXER_SERVER")?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
            ?: "https://fixer.pythonanywhere.com"
        private val BASE_URL = "$SERVER/api/v1/".toHttpUrl()
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
