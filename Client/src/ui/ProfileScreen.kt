package com.example.cs346_project.ui

import androidx.compose.foundation.background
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

data class UserProfile(
    val name: String,
    val initials: String,
    val location: String,
    val preferences: List<String>,
    val dietaryRestrictions: List<String>,
    val savedRestaurants: List<String>,
    val avatarUrl: String? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(user: UserProfile,
                  inboxCount: Int,
                  onEditProfileClick: () -> Unit,
                  onFriendsClick: () -> Unit,
                  onInboxClick: () -> Unit,
                  onSettingsClick: () -> Unit) {
    // Allows the entire screen to scroll vertically
    val scrollState = rememberScrollState()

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
            OutlinedButton(onClick = onEditProfileClick) {
                Text("Edit Profile")
            }
            OutlinedButton(onClick = onFriendsClick) {
                Text("Friends")
            }
            // Filled while something is waiting, so new requests and invites stand out
            if (inboxCount > 0) {
                Button(onClick = onInboxClick) {
                    Text("Inbox ($inboxCount)")
                }
            } else {
                OutlinedButton(onClick = onInboxClick) {
                    Text("Inbox")
                }
            }
            OutlinedButton(onClick = onSettingsClick) {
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
                    SuggestionChip(onClick = { }, label = { Text(pref) })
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

        // Would Eat Wishlist Section
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Saved 'Would Eat' List",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                user.savedRestaurants.forEach { saved ->
                    FilterChip(selected = true, onClick = { }, label = { Text(saved) })
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}