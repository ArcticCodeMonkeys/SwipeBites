package com.example.cs346_project.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.cs346_project.ui.theme.SwipeBitesColors
import model.RestaurantCard

data class UserProfile(
    val name: String,
    val initials: String,
    val location: String,
    val preferences: List<String>,
    val dietaryRestrictions: List<String>,
    val avatarUrl: String? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(user: UserProfile,
                  /** The Would Eat list, most recently added first. */
                  wouldEat: List<RestaurantCard>,
                  inboxCount: Int,
                  onEditWouldEatClick: () -> Unit,
                  onWouldEatRestaurantClick: (RestaurantCard) -> Unit,
                  onEditProfileClick: () -> Unit,
                  onFriendsClick: () -> Unit,
                  onInboxClick: () -> Unit,
                  onSettingsClick: () -> Unit) {
    // Allows the entire screen to scroll vertically
    val scrollState = rememberScrollState()
    val extra = SwipeBitesColors.extra
    val optionColors = ButtonDefaults.buttonColors(
        containerColor = extra.accentDeep,
        contentColor = extra.onAccentDeep
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Profile Photo Placeholder
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (user.avatarUrl != null) {
                AsyncImage(
                    model = user.avatarUrl,
                    contentDescription = "Profile photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(user.initials, fontSize = 40.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // User Info Header
        Text(text = user.name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(text = user.location, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Spacer(modifier = Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onEditProfileClick, colors = optionColors) {
                Text("Edit Profile")
            }
            Button(onClick = onFriendsClick, colors = optionColors) {
                Text("Friends")
            }
            // Bright orange while something is waiting, so new requests and invites stand out
            if (inboxCount > 0) {
                Button(onClick = onInboxClick) {
                    Text("Inbox ($inboxCount)")
                }
            } else {
                Button(onClick = onInboxClick, colors = optionColors) {
                    Text("Inbox")
                }
            }
            Button(onClick = onSettingsClick, colors = optionColors) {
                Text("Settings")
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        // Food Preferences Section
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Preferences",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            // FlowRow automatically wraps chips to the next line if they run out of horizontal space
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                user.preferences.forEach { pref ->
                    FilterChip(selected = true, onClick = { }, label = { Text(pref) })
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Dietary Restrictions Section
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Dietary Restrictions",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                user.dietaryRestrictions.forEach { diet ->
                    FilterChip(selected = true, onClick = { }, label = { Text(diet) })
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(24.dp))

        // Would Eat Wishlist Section: the title and Edit button both open the editor, a chip opens that card
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Saved 'Would Eat' List",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).clickable(onClick = onEditWouldEatClick)
                )
                TextButton(onClick = onEditWouldEatClick) {
                    Text("Edit")
                }
            }

            if (wouldEat.isEmpty()) {
                Text(
                    text = "Nothing saved yet. Tap Edit to add restaurants you'd like to try.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                wouldEat.forEach { restaurant ->
                    FilterChip(
                        selected = true,
                        onClick = { onWouldEatRestaurantClick(restaurant) },
                        label = { Text(restaurant.name) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}