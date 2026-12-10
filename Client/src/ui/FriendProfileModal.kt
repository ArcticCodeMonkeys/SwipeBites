package com.example.cs346_project.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import model.RestaurantCard
import viewModel.FriendProfileView

/** A friend's profile, read-only: the same details as your own, and their Would Eat list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FriendProfileModal(
    view: FriendProfileView,
    onRestaurantClick: (RestaurantCard) -> Unit,
    onClose: () -> Unit
) {
    val details = view.details
    val user = UserProfile(
        name = view.friend.username,
        initials = initialsOf(view.friend.username),
        location = details?.location ?: if (view.isLoading) "" else "Location not set",
        preferences = details?.preferences.orEmpty(),
        dietaryRestrictions = details?.dietaryRestrictions.orEmpty(),
        avatarUrl = view.friend.avatarUrl
    )

    ModalSurface {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ProfileHeader(user)

            when {
                view.isLoading -> CircularProgressIndicator()
                view.error != null -> HintText(view.error)
                else -> {
                    ChipSection("Preferences", user.preferences, emptyText = "No preferences set")
                    ChipSection("Dietary Restrictions", user.dietaryRestrictions, emptyText = "None")
                    HorizontalDivider()

                    // A chip opens that restaurant's card, like on your own profile
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "${view.friend.username}'s 'Would Eat' List",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        if (view.wouldEat.isEmpty()) HintText("Nothing saved yet")
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            view.wouldEat.forEach { restaurant ->
                                FilterChip(
                                    selected = true,
                                    onClick = { onRestaurantClick(restaurant) },
                                    label = { Text(restaurant.name) }
                                )
                            }
                        }
                    }
                }
            }
        }

        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Close") }
    }
}
