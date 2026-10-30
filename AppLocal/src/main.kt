import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() {
    System.setProperty("swipebites.serverUrl", "ws://localhost:8080")
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "SwipeBites (Local)"
        ) {
            App()
        }
    }
}
