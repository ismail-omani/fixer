package com.ismail.fixer

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.ismail.fixer.ui.FixerRoot
import com.ismail.fixer.ui.FixerTheme
import org.jetbrains.skia.Image

object Fixer {
    const val VERSION = "1.0.4"

    @JvmStatic
    fun main(args: Array<String>) {
        application {
            val appState = remember { FixerAppState() }
            DisposableEffect(appState) {
                onDispose(appState::close)
            }
            Window(
                onCloseRequest = ::exitApplication,
                title = "Fixer $VERSION",
                state = rememberWindowState(width = 1280.dp, height = 820.dp),
                icon = remember { appIcon() },
            ) {
                FixerTheme {
                    FixerRoot(appState)
                }
            }
        }
    }
}

private fun appIcon(): BitmapPainter {
    val stream = Fixer::class.java.getResourceAsStream("/icon.png")
    val image = stream?.use { input -> runCatching { Image.makeFromEncoded(input.readBytes()) }?.getOrNull() }
    return if (image != null) {
        BitmapPainter(image.toComposeImageBitmap())
    } else {
        BitmapPainter(androidx.compose.ui.graphics.ImageBitmap(64, 64))
    }
}
