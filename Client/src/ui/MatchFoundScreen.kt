// AI-generated sections: co-authored with GitHub Copilot (ChatGPT Luna 6) and Claude Code
// (Anthropic, Claude Opus 5.5) and reviewed by Carter: UI refinements. See the GenAI section of
// the README.

package ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cs346_project.ui.theme.SwipeBitesColors
import model.RestaurantCard

@Composable
fun MatchFoundScreen(
    restaurant: RestaurantCard,
    isAdmin: Boolean,
    /** The engine picked it after the deck ran out, rather than everyone liking it. */
    pickedByEngine: Boolean = false,
    onAccept: () -> Unit,
    onDeny: () -> Unit,
    onDirectionsClick: () -> Unit,
    onLeaveSession: () -> Unit = {}
) {
    var isShowingMenu by remember { mutableStateOf(false) }
    val colors = SwipeBitesColors.extra

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.match)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (pickedByEngine) "OUR BEST PICK" else "MATCH FOUND!",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onMatch,
            modifier = Modifier.padding(bottom = if (pickedByEngine) 4.dp else 16.dp)
        )
        if (pickedByEngine) {
            Text(
                text = "Nothing got everyone's yes, so this is the one the group came closest on.",
                color = colors.onMatch,
                modifier = Modifier.padding(bottom = 16.dp)
            )
        }

        // Reusing your existing card so the user recognizes their choice; it takes all the space the buttons leave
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

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = onDirectionsClick,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.onMatch,
                contentColor = colors.match
            )
        ) {
            Text("Get Directions", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }

        if (restaurant.hasMenu) {
            Spacer(modifier = Modifier.height(16.dp))

            OutlinedButton(
                onClick = { isShowingMenu = true },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onMatch),
                border = BorderStroke(2.dp, colors.onMatch)
            ) {
                Text("View Menu", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        TextButton(onClick = onLeaveSession) {
            Text("Leave session", color = colors.onMatch)
        }

        if (isAdmin) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onAccept) { Text("Accept") }
                OutlinedButton(onClick = onDeny) { Text("Keep swiping") }
            }
        } else {
            Text("Waiting for the session admin...", color = colors.onMatch)
        }
    }

    if (isShowingMenu) {
        MenuDialog(restaurant, onDismiss = { isShowingMenu = false })
    }
}
