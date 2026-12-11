// AI-generated: co-authored with Claude Code (Anthropic, Claude Opus 5.5) and reviewed by Carter,
// including the fix for the card still being swipeable. See the GenAI section of the README.

package ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import model.RestaurantCard

/**
 * A restaurant's swipe card, shown over the screen but not swipeable. Tapping the card opens its
 * menu; tapping outside it (or back) closes it. With [onRemove], a button under the card takes it
 * off the Would Eat list.
 */
@Composable
fun RestaurantCardOverlay(card: RestaurantCard, onDismiss: () -> Unit, onRemove: (() -> Unit)? = null) {
    var isShowingMenu by remember(card.restaurantId) { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)
    ) {
        Column(
            modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RestaurantCardView(
                card = card,
                isSwipeable = false,
                // No padding, so a click anywhere off the card closes it. Proportioned like a deck card.
                modifier = Modifier.fillMaxWidth().aspectRatio(0.7f),
                // Always tappable: the menu dialog explains when there's no menu to show
                onClick = { isShowingMenu = true }
            )
            if (onRemove != null) {
                Button(
                    onClick = onRemove,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Remove from Would Eat")
                }
            }
        }
    }

    if (isShowingMenu) MenuDialog(card, onDismiss = { isShowingMenu = false })
}
