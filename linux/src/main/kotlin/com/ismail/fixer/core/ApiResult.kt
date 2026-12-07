package com.ismail.fixer.core

import org.json.JSONObject

/** Единственный тип результата для всех сетевых операций приложения. */
sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class ApiError(
        val httpStatus: Int,
        val code: String,
        val message: String,
    ) : ApiResult<Nothing>
    data class NetworkError(val reason: Reason = Reason.UNKNOWN) : ApiResult<Nothing> {
        enum class Reason { TIMEOUT, DNS, PROXY, IO, UNKNOWN }
    }
}

object UserMessages {
    const val CONNECTION = "Не удалось подключиться. Проверьте интернет-соединение или настройки прокси."
    const val DATA = "Не удалось получить информацию. Проверьте подключение и повторите попытку."
}

internal fun parseApiError(status: Int, body: String): ApiResult.ApiError {
    val fallback = if (status in 400..599) "Ошибка сервера (HTTP $status)." else "Некорректный ответ сервера."
    if (body.isBlank()) return ApiResult.ApiError(status, "http_$status", fallback)
    return runCatching {
        val root = JSONObject(body)
        val error = root.optJSONObject("error")
        if (error == null) {
            ApiResult.ApiError(status, "http_$status", fallback)
        } else {
            val code = error.optString("code").ifBlank { "http_$status" }
            val message = error.optString("message").ifBlank { fallback }
            ApiResult.ApiError(status, code, message)
        }
    }.getOrElse { ApiResult.ApiError(status, "http_$status", fallback) }
}

internal fun invalidResponse(details: String? = null): ApiResult.ApiError =
    ApiResult.ApiError(0, details ?: "invalid_response", "Сервер вернул некорректный ответ. Повторите попытку.")
