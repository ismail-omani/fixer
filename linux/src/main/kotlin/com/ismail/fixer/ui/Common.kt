package com.ismail.fixer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.ismail.fixer.core.ApiResult
import com.ismail.fixer.core.UserMessages
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.file.Path
import kotlinx.coroutines.launch

@Composable
fun LoadingPane(text: String = "Загрузка…", modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun EmptyPane(title: String, description: String = "", modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Default.Inbox, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (description.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ErrorPane(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onProxy: () -> Unit,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Default.CloudOff, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(12.dp))
        Text(message, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRetry) { Text("Повторить") }
            OutlinedButton(onClick = onProxy) { Text("Настройки прокси") }
        }
    }
}

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, actions: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        actions?.invoke()
    }
}

@Composable
fun InlineError(message: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Text(
            message,
            Modifier.padding(12.dp),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

fun resultMessage(result: ApiResult<*>): String = when (result) {
    is ApiResult.ApiError -> result.message
    is ApiResult.NetworkError -> UserMessages.DATA
    is ApiResult.Success -> ""
}

fun formatDate(value: String): String = value.replace('T', ' ').take(16)

object NativeFiles {
    fun open(title: String): File? = openMultiple(title, false)?.firstOrNull()

    fun openMultiple(title: String, multiple: Boolean = true): List<File>? {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
        dialog.isMultipleMode = multiple
        dialog.isVisible = true
        val files = dialog.files?.toList().orEmpty()
        if (files.isNotEmpty()) return files
        val directory = dialog.directory
        val name = dialog.file
        return if (directory != null && name != null) listOf(File(directory, name)) else null
    }

    fun save(title: String, suggestedName: String): Path? {
        val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
        dialog.file = File(suggestedName).name
        dialog.isVisible = true
        val directory = dialog.directory ?: return null
        val name = dialog.file ?: return null
        return File(directory, File(name).name).toPath()
    }
}

@Composable
fun FileDownloadButton(
    fileName: String,
    onDownload: suspend (Path) -> ApiResult<Path>,
    onProxy: () -> Unit,
    contentColor: Color = MaterialTheme.colorScheme.primary,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }

    fun start() {
        if (busy) return
        val destination = NativeFiles.save("Сохранить файл", fileName) ?: return
        scope.launch {
            busy = true
            error = null
            saved = false
            when (val result = onDownload(destination)) {
                is ApiResult.Success -> saved = true
                else -> error = resultMessage(result)
            }
            busy = false
        }
    }

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = ::start,
                enabled = !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(if (saved) "Скачать ещё раз" else "Скачать")
            }
            if (saved) Text("Файл сохранён", color = contentColor)
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = ::start, colors = ButtonDefaults.textButtonColors(contentColor = contentColor)) { Text("Повторить") }
                TextButton(onClick = onProxy, colors = ButtonDefaults.textButtonColors(contentColor = contentColor)) { Text("Настройки прокси") }
            }
        }
    }
}

/** Безопасное небольшое подмножество Markdown: без HTML и исполнения ссылок. */
@Composable
fun MarkdownBlock(text: String, modifier: Modifier = Modifier) {
    if (text.isBlank()) {
        Text("Описание не указано", modifier, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    SelectionContainer(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            var code = false
            text.lines().forEach { line ->
                if (line.trim().startsWith("```")) {
                    code = !code
                    return@forEach
                }
                when {
                    code -> Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            line.ifEmpty { " " },
                            Modifier.fillMaxWidth().padding(8.dp),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    line.startsWith("### ") -> MarkdownInline(line.removePrefix("### "), MaterialTheme.typography.titleMedium)
                    line.startsWith("## ") -> MarkdownInline(line.removePrefix("## "), MaterialTheme.typography.titleLarge)
                    line.startsWith("# ") -> MarkdownInline(line.removePrefix("# "), MaterialTheme.typography.headlineSmall)
                    line.trimStart().startsWith("- ") || line.trimStart().startsWith("* ") ->
                        MarkdownInline("• " + line.trimStart().drop(2), MaterialTheme.typography.bodyLarge)
                    else -> MarkdownInline(line, MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun MarkdownInline(text: String, style: androidx.compose.ui.text.TextStyle) {
    val content = remember(text) {
        val builder = AnnotatedString.Builder()
        var bold = false
        text.split("**").forEachIndexed { index, part ->
            if (index > 0) bold = !bold
            if (bold) builder.withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) }
            else builder.append(part)
        }
        builder.toAnnotatedString()
    }
    Text(content, style = style)
}

fun openExternal(url: String): Boolean {
    val desktop = runCatching {
        java.awt.Desktop.getDesktop().browse(java.net.URI(url))
        true
    }.getOrDefault(false)
    if (desktop) return true
    return runCatching { ProcessBuilder("xdg-open", url).start(); true }.getOrDefault(false)
}
