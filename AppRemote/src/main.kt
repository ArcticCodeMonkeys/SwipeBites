import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() {
    System.setProperty("swipebites.serverUrl", "wss://swipebites-server-latest.onrender.com")
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "SwipeBites (Remote)"
        ) {
            App()
        }
    }
}
