import com.example.cs346_project.app.rememberSwipeBitesWindowIcon
import com.example.cs346_project.app.setDesktopAppName
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() {
    setDesktopAppName()
    System.setProperty("swipebites.serverUrl", "ws://localhost:8080")
    application {
        Window(
            onCloseRequest = ::exitApplication,
            icon = rememberSwipeBitesWindowIcon(),
            title = "SwipeBites (Local)"
        ) {
            App()
        }
    }
}
