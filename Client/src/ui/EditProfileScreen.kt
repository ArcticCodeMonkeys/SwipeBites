package com.example.cs346_project.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun EditProfileScreen(
    initialUser: UserProfile,
    onPickAvatarClick: () -> Unit,
    onSaveClick: (UserProfile) -> Unit,
    onCancelClick: () -> Unit,
    status: String = ""
) {
    // 1. Text input states
    var name by remember { mutableStateOf(initialUser.name) }
    var location by remember { mutableStateOf(initialUser.location) }

    // 2. Mutable lists for toggleable tags
    val selectedDietary = remember { mutableStateListOf(*initialUser.dietaryRestrictions.toTypedArray()) }
    val selectedPreferences = remember { mutableStateListOf(*initialUser.preferences.toTypedArray()) }

    // Hardcoded master lists of available options
    val availableDietary = listOf("Halal", "Vegan", "Vegetarian", "Lactose Intolerant", "Gluten Free")
    val availablePreferences = listOf("Korean BBQ", "Sushi", "Tacos", "Cafes", "Fast Food", "Fine Dining")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text("Edit Profile", fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 24.dp))
        OutlinedButton(onClick = onPickAvatarClick) {
            Text("Choose profile photo")
        }
        if (status.isNotBlank()) {
            Text(
                text = status,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = location,
            onValueChange = { location = it },
            label = { Text("Location") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text("Dietary Restrictions", fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            availableDietary.forEach { diet ->
                val isSelected = selectedDietary.contains(diet)
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        if (isSelected) selectedDietary.remove(diet) else selectedDietary.add(diet)
                    },
                    label = { Text(diet) }
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text("Food Preferences", fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            availablePreferences.forEach { pref ->
                val isSelected = selectedPreferences.contains(pref)
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        if (isSelected) selectedPreferences.remove(pref) else selectedPreferences.add(pref)
                    },
                    label = { Text(pref) }
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.height(32.dp))

        // 3. Action Buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedButton(onClick = onCancelClick, modifier = Modifier.weight(1f).height(56.dp)) {
                Text("Cancel", fontSize = 18.sp)
            }
            Button(
                onClick = {
                    // Auto-generate new initials from the updated name
                    val initials = name.split(" ")
                        .mapNotNull { it.firstOrNull()?.uppercase() }
                        .joinToString("")
                        .take(2)

                    // Bundle the new data and send it back to the main UI
                    val updatedUser = initialUser.copy(
                        name = name,
                        initials = if (initials.isNotEmpty()) initials else "?",
                        location = location,
                        dietaryRestrictions = selectedDietary.toList(),
                        preferences = selectedPreferences.toList()
                    )
                    onSaveClick(updatedUser)
                },
                modifier = Modifier.weight(1f).height(56.dp)
            ) {
                Text("Save", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}