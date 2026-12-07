package com.ismail.fixer.core

import java.net.Authenticator
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

enum class ProxyMode(val wireName: String, val title: String) {
    DIRECT("direct", "Напрямую"),
    HTTP("http", "HTTP-прокси"),
    SOCKS5("socks5", "SOCKS5"),
}

data class ProxySettings(
    val mode: ProxyMode = ProxyMode.DIRECT,
    val host: String = "",
    val port: Int = 8080,
    val username: String = "",
    /** Пароль существует только в памяти и никогда не сохраняется. */
    val password: String = "",
) {
    val enabled: Boolean get() = mode != ProxyMode.DIRECT

    fun withoutSecret(): ProxySettings = copy(password = "")

    fun displayAddress(): String {
        if (!enabled) return ""
        val scheme = if (mode == ProxyMode.SOCKS5) "socks5" else "http"
        val printableHost = if (host.contains(':')) "[$host]" else host
        return "$scheme://$printableHost:$port"
    }

    fun validated(): ProxySettings {
        if (mode == ProxyMode.DIRECT) return this
        val cleanHost = host.trim().removePrefix("[").removeSuffix("]")
        require(cleanHost.isNotBlank()) { "Укажите адрес прокси." }
        require(!cleanHost.any { it.isWhitespace() } && !cleanHost.contains('/')) {
            "Некорректный адрес сервера прокси."
        }
        require(port in 1..65535) { "Порт должен быть от 1 до 65535." }
        return copy(host = cleanHost, port = port)
    }

    fun javaProxy(): Proxy {
        val checked = validated()
        if (checked.mode == ProxyMode.DIRECT) return Proxy.NO_PROXY
        val type = if (checked.mode == ProxyMode.SOCKS5) Proxy.Type.SOCKS else Proxy.Type.HTTP
        // Неразрешённый адрес позволяет SOCKS5 выполнять DNS на стороне прокси.
        return Proxy(type, InetSocketAddress.createUnresolved(checked.host, checked.port))
    }

    companion object {
        /**
         * Разбирает host:port, http(s)://host:port или socks5://host:port.
         * Поддерживаются user:password@host и IPv6 в квадратных скобках.
         */
        fun parse(
            raw: String,
            modeHint: ProxyMode = ProxyMode.HTTP,
            username: String = "",
            password: String = "",
        ): ProxySettings {
            val input = raw.trim()
            require(input.isNotBlank()) { "Укажите адрес прокси в формате host:port." }
            require(!input.any { it.isWhitespace() }) { "Адрес прокси не должен содержать пробелы." }
            val hasScheme = input.contains("://")
            val candidate = if (hasScheme) input else "${if (modeHint == ProxyMode.SOCKS5) "socks5" else "http"}://$input"
            val uri = runCatching { URI(candidate) }.getOrElse {
                throw IllegalArgumentException("Некорректный адрес прокси. Используйте host:port.")
            }
            val scheme = uri.scheme?.lowercase().orEmpty()
            val mode = when (scheme) {
                "http", "https" -> ProxyMode.HTTP
                "socks", "socks5" -> ProxyMode.SOCKS5
                else -> throw IllegalArgumentException("Поддерживаются только HTTP и SOCKS5.")
            }
            val host = uri.host?.removePrefix("[")?.removeSuffix("]").orEmpty()
            require(host.isNotBlank() && uri.port in 1..65535) {
                "Укажите полный адрес в формате host:port."
            }
            require(uri.path.isNullOrEmpty() || uri.path == "/") { "В адресе прокси не должно быть пути." }
            require(uri.query == null && uri.fragment == null) { "Некорректный адрес прокси." }

            var user = username
            var secret = password
            uri.rawUserInfo?.let { info ->
                val parts = info.split(':', limit = 2)
                user = decode(parts[0])
                if (parts.size == 2) secret = decode(parts[1])
            }
            return ProxySettings(mode, host, uri.port, user, secret).validated()
        }

        private fun decode(value: String): String = URLDecoder.decode(value, StandardCharsets.UTF_8)
    }
}

/** Глобальный Authenticator не хранит пароли: он видит только контекст текущего вызова. */
internal object ScopedProxyAuthenticator {
    private val context = ThreadLocal<ProxySettings?>()
    @Volatile private var installed = false

    @Synchronized
    fun install() {
        if (installed) return
        Authenticator.setDefault(object : Authenticator() {
            override fun getPasswordAuthentication(): PasswordAuthentication? {
                val settings = context.get() ?: return null
                if (settings.mode != ProxyMode.SOCKS5 || settings.username.isBlank()) return null
                if (requestorType != RequestorType.PROXY) return null
                val requestingHost = requestingHost ?: return null
                if (!requestingHost.equals(settings.host, ignoreCase = true) || requestingPort != settings.port) {
                    return null
                }
                return PasswordAuthentication(settings.username, settings.password.toCharArray())
            }
        })
        installed = true
    }

    fun <T> around(settings: ProxySettings, block: () -> T): T {
        if (settings.mode != ProxyMode.SOCKS5) return block()
        install()
        context.set(settings)
        return try {
            block()
        } finally {
            context.remove()
        }
    }
}

internal object HttpClients {
    fun create(settings: ProxySettings): OkHttpClient {
        val checked = settings.validated()
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(35, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS) // большие AppImage не обрываются по общему таймеру
            .followRedirects(true)
            .followSslRedirects(true)
            .proxy(checked.javaProxy())
            .proxyAuthenticator { _, response ->
                if (checked.mode != ProxyMode.HTTP || checked.username.isBlank()) return@proxyAuthenticator null
                if ((response.header("Proxy-Authenticate") == null) || response.request.header("Proxy-Authorization") != null) {
                    return@proxyAuthenticator null
                }
                val credential = okhttp3.Credentials.basic(checked.username, checked.password)
                response.request.newBuilder().header("Proxy-Authorization", credential).build()
            }
            .build()
    }

    fun close(client: OkHttpClient) {
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
        client.cache?.close()
    }
}
