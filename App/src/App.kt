import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun App() {
    var sessionId by remember {
        mutableStateOf("")
    }

    var status by remember {
        mutableStateOf("Disconnected")
    }

    var connected by remember {
        mutableStateOf(false)
    }

    var username by remember {
        mutableStateOf("")
    }

    val scope = rememberCoroutineScope()

    val client = remember {
        NetworkClient("ws://localhost:8080")
    }

    MaterialTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "SwipeBites",
                style = MaterialTheme.typography.headlineLarge
            )

            Text(
                text = status,
                modifier = Modifier.padding(16.dp)
            )

            TextField(
                value = sessionId,
                onValueChange = {
                    sessionId = it
                },
                label = {
                    Text("Session ID")
                }
            )

            Button(
                onClick = {
                    scope.launch {
                        try {
                            if (sessionId.isBlank() || username.isBlank()) {
                                status = "Session ID and username are required"
                                return@launch
                            }

                            status = "Connecting..."

                            client.connect(sessionId.trim(), username.trim())

                            connected = true
                            status = "Connected!"
                        } catch (e: Exception) {
                            connected = false
                            status = "Connection failed: ${e.message}"
                        }
                    }
                },
                modifier = Modifier.padding(16.dp)
            ) {
                Text("Connect")
            }

            Button(
                onClick = {
                    scope.launch {
                        try {
                            client.disconnect()
                            connected = false
                            status = "Disconnected"
                        } catch (e: Exception) {
                            status = "Disconnect failed: ${e.message}"
                        }
                    }
                },
                modifier = Modifier.padding(16.dp),
                enabled = connected
            ) {
                Text("Disconnect")
            }

            TextField(
                value = username,
                onValueChange = {
                    username = it
                },
                label = {
                    Text("Username")
                }
            )

            Button(
                onClick = {
                    scope.launch {
                        try {
                            client.send("Yes")
                            status = "Sent: Yes"
                        } catch (e: Exception) {
                            connected = false
                            status = "Send failed: ${e.message}"
                        }
                    }
                },
                modifier = Modifier.padding(16.dp),
                enabled = connected
            ) {
                Text("Yes")
            }

            Button(
                onClick = {
                    scope.launch {
                        try {
                            client.send("No")
                            status = "Sent: No"
                        } catch (e: Exception) {
                            connected = false
                            status = "Send failed: ${e.message}"
                        }
                    }
                },
                modifier = Modifier.padding(16.dp),
                enabled = connected
            ) {
                Text("No")
            }
        }
    }
}