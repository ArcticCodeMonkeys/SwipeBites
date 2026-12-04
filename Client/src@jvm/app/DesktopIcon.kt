package com.example.cs346_project.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.painter.Painter
import client.generated.resources.Res
import com.example.cs346_project.ui.swipeBitesIconPainter
import java.awt.Taskbar
import javax.imageio.ImageIO

/**
 * The icon for a desktop `Window`. Also sets the macOS dock icon, which
 * ignores the window icon and would otherwise show the default Java one.
 */
@Composable
fun rememberSwipeBitesWindowIcon(): Painter {
    LaunchedEffect(Unit) {
        if (!Taskbar.isTaskbarSupported()) return@LaunchedEffect
        val taskbar = Taskbar.getTaskbar()
        if (!taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) return@LaunchedEffect
        val bytes = Res.readBytes("drawable/swipebites_icon.png")
        taskbar.iconImage = ImageIO.read(bytes.inputStream())
    }
    return swipeBitesIconPainter()
}
