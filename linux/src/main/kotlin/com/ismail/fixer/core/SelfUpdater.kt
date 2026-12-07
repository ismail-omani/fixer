package com.ismail.fixer.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.system.exitProcess

data class UpdateCheck(val release: ReleaseInfo, val newer: Boolean)

/** Семантическое сравнение без ошибочного лексикографического 1.10.0 < 1.9.0. */
class SemanticVersion private constructor(
    private val core: List<Long>,
    private val prerelease: List<String>,
) : Comparable<SemanticVersion> {
    override fun compareTo(other: SemanticVersion): Int {
        val size = maxOf(core.size, other.core.size)
        for (index in 0 until size) {
            val left = core.getOrElse(index) { 0 }
            val right = other.core.getOrElse(index) { 0 }
            if (left != right) return left.compareTo(right)
        }
        if (prerelease.isEmpty() && other.prerelease.isEmpty()) return 0
        if (prerelease.isEmpty()) return 1
        if (other.prerelease.isEmpty()) return -1
        for (index in 0 until maxOf(prerelease.size, other.prerelease.size)) {
            val left = prerelease.getOrNull(index) ?: return -1
            val right = other.prerelease.getOrNull(index) ?: return 1
            val leftNumber = left.toLongOrNull()
            val rightNumber = right.toLongOrNull()
            val result = when {
                leftNumber != null && rightNumber != null -> leftNumber.compareTo(rightNumber)
                leftNumber != null -> -1
                rightNumber != null -> 1
                else -> left.compareTo(right)
            }
            if (result != 0) return result
        }
        return 0
    }

    companion object {
        fun parse(raw: String): SemanticVersion? {
            val value = raw.trim().removePrefix("v").removePrefix("V")
            if (value.isBlank()) return null
            val withoutBuild = value.substringBefore('+')
            val corePart = withoutBuild.substringBefore('-')
            val prePart = withoutBuild.substringAfter('-', "")
            val core = corePart.split('.')
            if (core.isEmpty() || core.any { it.isEmpty() || it.any(Char::isLetterOrDigit).not() }) return null
            val numbers = core.map { it.toLongOrNull() ?: return null }
            val pre = if (prePart.isEmpty()) emptyList() else prePart.split('.')
            if (pre.any { it.isBlank() }) return null
            return SemanticVersion(numbers, pre)
        }
    }
}

class SelfUpdater(private val api: FixerApi) {
    suspend fun check(): ApiResult<UpdateCheck> = when (val result = api.latestRelease()) {
        is ApiResult.Success -> {
            val latest = SemanticVersion.parse(result.value.version)
            val current = SemanticVersion.parse(APP_VERSION)
            if (latest == null || current == null) {
                ApiResult.ApiError(0, "invalid_version", "Сервер обновлений вернул некорректный номер версии.")
            } else {
                ApiResult.Success(UpdateCheck(result.value, latest > current))
            }
        }
        is ApiResult.ApiError -> result
        is ApiResult.NetworkError -> result
    }

    /** Скачивание возможно только для проверенного более нового релиза. */
    suspend fun install(check: UpdateCheck): ApiResult<Path> {
        val current = SemanticVersion.parse(APP_VERSION)
        val latest = SemanticVersion.parse(check.release.version)
        if (current == null || latest == null || latest <= current) {
            return ApiResult.ApiError(0, "not_newer", "Установлена последняя версия Fixer.")
        }
        val asset = check.release.appImageAsset()
            ?: return ApiResult.ApiError(0, "asset_missing", "В релизе нет AppImage для Linux x86_64.")
        if (!asset.url.startsWith("https://")) {
            return ApiResult.ApiError(0, "asset_invalid", "Некорректная ссылка на файл обновления.")
        }
        val installDir = Path.of(System.getProperty("user.home"), ".local", "opt", "fixer")
        val destination = installDir.resolve("fixer.AppImage")
        return when (val downloaded = api.downloadRelease(asset.url, destination)) {
            is ApiResult.Success -> installDownloaded(destination, installDir)
            is ApiResult.ApiError -> downloaded
            is ApiResult.NetworkError -> downloaded
        }
    }

    private suspend fun installDownloaded(destination: Path, installDir: Path): ApiResult<Path> =
        withContext(Dispatchers.IO) {
            try {
                if (Files.size(destination) == 0L) throw IOException("empty")
                runCatching {
                    Files.setPosixFilePermissions(
                        destination,
                        setOf(
                            PosixFilePermission.OWNER_READ,
                            PosixFilePermission.OWNER_WRITE,
                            PosixFilePermission.OWNER_EXECUTE,
                            PosixFilePermission.GROUP_READ,
                            PosixFilePermission.GROUP_EXECUTE,
                            PosixFilePermission.OTHERS_READ,
                            PosixFilePermission.OTHERS_EXECUTE,
                        ),
                    )
                }.getOrElse { destination.toFile().setExecutable(true) }
                javaClass.getResourceAsStream("/icon.png")?.use { input ->
                    Files.newOutputStream(installDir.resolve("icon.png")).use { input.copyTo(it) }
                }
                writeDesktopEntries(destination, installDir)
                ApiResult.Success(destination)
            } catch (_: Exception) {
                ApiResult.ApiError(
                    0,
                    "install_failed",
                    "Не удалось установить обновление. Проверьте права доступа и повторите попытку.",
                )
            }
        }

    private fun writeDesktopEntries(executable: Path, installDir: Path) {
        val dataHome = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
            ?: File(System.getProperty("user.home"), ".local/share").path
        val applications = Path.of(dataHome, "applications")
        Files.createDirectories(applications)
        val entry = """
            [Desktop Entry]
            Type=Application
            Name=Fixer
            Comment=Задания, исполнители и сообщения
            Exec="${executable.toAbsolutePath()}"
            Icon=${installDir.resolve("icon.png").toAbsolutePath()}
            Categories=Network;Utility;
            Terminal=false
            StartupNotify=true
        """.trimIndent() + "\n"
        Files.writeString(applications.resolve("fixer.desktop"), entry)
        val desktop = Path.of(System.getProperty("user.home"), "Desktop")
        if (Files.isDirectory(desktop)) {
            val shortcut = desktop.resolve("fixer.desktop")
            Files.writeString(shortcut, entry)
            shortcut.toFile().setExecutable(true)
        }
    }

    fun relaunch(executable: Path): ApiResult<Unit> = try {
        ProcessBuilder(executable.toAbsolutePath().toString()).start()
        exitProcess(0)
    } catch (_: Exception) {
        ApiResult.ApiError(0, "relaunch_failed", "Обновление установлено, но запустить его не удалось. Откройте fixer.AppImage вручную.")
    }

    companion object {
        const val APP_VERSION = "1.0.2"
        const val RELEASE_PAGE = "https://github.com/ismail-omani/fixer/releases/latest"
    }
}
