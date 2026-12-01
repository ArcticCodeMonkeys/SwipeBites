package ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import model.RestaurantCard

/** A muted sage green, softer than Material's bright success green. */
private val MatchGreen = Color(0xFF5E8B6E)

@Composable
fun MatchFoundScreen(
    restaurant: RestaurantCard,
    isAdmin: Boolean,
    onAccept: () -> Unit,
    onDeny: () -> Unit,
    onDirectionsClick: () -> Unit,
    onLeaveSession: () -> Unit = {}
) {
    var isShowingMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MatchGreen)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "MATCH FOUND!",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        // Reusing your existing card so the user recognizes their choice
        Box(modifier = Modifier.weight(1f)) {
            RestaurantCardView(
                card = restaurant,
                isSwipeable = false,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                onClick = if (restaurant.hasMenu) {
                    { isShowingMenu = true }
                } else null

            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = onDirectionsClick,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = MatchGreen
            )
        ) {
            Text("Get Directions", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }

        if (restaurant.hasMenu) {
            Spacer(modifier = Modifier.height(16.dp))

            OutlinedButton(
                onClick = { isShowingMenu = true },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                border = BorderStroke(2.dp, Color.White)
            ) {
                Text("View Menu", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        TextButton(onClick = onLeaveSession) {
            Text("Leave session", color = Color.White)
        }

        if (isAdmin) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onAccept) { Text("Accept") }
                OutlinedButton(onClick = onDeny) { Text("Keep swiping") }
            }
        } else {
            Text("Waiting for the session admin...", color = Color.White)
        }
    }

    if (isShowingMenu) {
        MenuDialog(restaurant, onDismiss = { isShowingMenu = false })
    }
}
