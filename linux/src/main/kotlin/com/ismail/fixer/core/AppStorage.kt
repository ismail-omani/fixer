package com.ismail.fixer.core

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission
import java.util.Properties

/** Настройки и bearer-токен хранятся вне AppImage, с правами только для пользователя. */
class AppStorage {
    val home: Path = run {
        System.getenv("FIXER_HOME")?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
            ?: Path.of(
                System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                    ?: File(System.getProperty("user.home"), ".local/share").path,
                "fixer",
            )
    }
    private val file: Path = home.resolve("settings.properties")

    @Volatile var proxy: ProxySettings = ProxySettings()
        private set
    @Volatile var token: String = ""
        private set

    init {
        load()
    }

    @Synchronized
    private fun load() {
        Files.createDirectories(home)
        if (!Files.isRegularFile(file)) return
        val properties = Properties()
        runCatching { Files.newInputStream(file).use(properties::load) }
        val mode = runCatching {
            ProxyMode.valueOf(properties.getProperty("proxy.mode", "DIRECT"))
        }.getOrDefault(ProxyMode.DIRECT)
        proxy = ProxySettings(
            mode = mode,
            host = properties.getProperty("proxy.host", ""),
            port = properties.getProperty("proxy.port", "8080").toIntOrNull() ?: 8080,
            username = properties.getProperty("proxy.username", ""),
            password = "",
        )
        token = properties.getProperty("auth.token", "")
    }

    @Synchronized
    fun saveProxy(settings: ProxySettings) {
        proxy = settings.validated()
        persist()
    }

    @Synchronized
    fun saveToken(value: String) {
        token = value.trim()
        persist()
    }

    @Synchronized
    fun clearToken() = saveToken("")

    private fun persist() {
        Files.createDirectories(home)
        val properties = Properties()
        // Никогда не сериализуем proxy.password.
        properties.setProperty("proxy.mode", proxy.mode.name)
        properties.setProperty("proxy.host", proxy.host)
        properties.setProperty("proxy.port", proxy.port.toString())
        properties.setProperty("proxy.username", proxy.username)
        properties.setProperty("auth.token", token)
        val temporary = Files.createTempFile(home, "settings-", ".tmp")
        try {
            restrict(temporary)
            Files.newOutputStream(temporary).use { properties.store(it, "Fixer desktop settings") }
            runCatching {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.getOrElse {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
            }
            restrict(file)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun restrict(path: Path) {
        runCatching {
            Files.setPosixFilePermissions(
                path,
                setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
            )
        }
    }
}
