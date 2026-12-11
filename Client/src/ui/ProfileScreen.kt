// AI-generated sections: written with Claude Code (Anthropic) and reviewed by Savit and Carter:
// initialsOf, ProfileHeader, ChipSection, RestaurantChips and CollapsibleSection, moved out of
// ProfileScreen for the friend profile view. The rest was written by the team. See
// ~Documentation/genai/friend-profiles/.

package com.example.cs346_project.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

/** Up to two initials from a display name, for when there's no photo. */
fun initialsOf(name: String): String = name
    .split(" ")
    .mapNotNull { it.firstOrNull()?.uppercase() }
    .joinToString("")
    .take(2)
    .ifEmpty { "?" }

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
        ProfileHeader(user)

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

        ChipSection("Preferences", user.preferences)

        Spacer(modifier = Modifier.height(24.dp))

        ChipSection("Dietary Restrictions", user.dietaryRestrictions)

        Spacer(modifier = Modifier.height(32.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(24.dp))

        // Would Eat Wishlist Section: Edit opens the editor, a chip opens that card
        CollapsibleSection(
            title = "Saved 'Would Eat' List",
            trailing = {
                TextButton(onClick = onEditWouldEatClick) {
                    Text("Edit")
                }
            }
        ) {
            if (wouldEat.isEmpty()) {
                Text(
                    text = "Nothing saved yet. Tap Edit to add restaurants you'd like to try.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            RestaurantChips(wouldEat, onWouldEatRestaurantClick)
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}

/** Photo (or initials), name and location: the top of your profile and of a friend's. */
@Composable
internal fun ProfileHeader(user: UserProfile) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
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

        Text(text = user.name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(text = user.location, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A titled row of chips, collapsible. FlowRow wraps them to the next line when they run out of room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipSection(title: String, labels: List<String>, emptyText: String? = null) {
    CollapsibleSection(title) {
        if (labels.isEmpty() && emptyText != null) {
            Text(emptyText, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            labels.forEach { label ->
                FilterChip(selected = true, onClick = { }, label = { Text(label) })
            }
        }
    }
}

/** One chip per restaurant; tapping one opens its card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RestaurantChips(restaurants: List<RestaurantCard>, onClick: (RestaurantCard) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        restaurants.forEach { restaurant ->
            FilterChip(
                selected = true,
                onClick = { onClick(restaurant) },
                label = { Text(restaurant.name) }
            )
        }
    }
}

/**
 * A section whose title row opens and closes it, with an arrow showing which. Starts open.
 * [trailing] sits at the end of the title row, e.g. an Edit button.
 */
@Composable
internal fun CollapsibleSection(
    title: String,
    trailing: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by remember { mutableStateOf(true) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .clip(MaterialTheme.shapes.small)
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (expanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title"
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            trailing()
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content()
            }
        }
    }
}
