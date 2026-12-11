// AI-generated sections: co-authored with GitHub Copilot (ChatGPT Luna 6) and reviewed by Carter:
// the fix for the image uploading bug. See the GenAI section of the README.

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
    var nameError by remember { mutableStateOf<String?>(null) }
    var location by remember { mutableStateOf(initialUser.location) }

    // 2. Mutable lists for toggleable tags
    val selectedDietary = remember { mutableStateListOf(*initialUser.dietaryRestrictions.toTypedArray()) }
    val selectedPreferences = remember { mutableStateListOf(*initialUser.preferences.toTypedArray()) }

    // Hardcoded master lists of available options
    val availableDietary = listOf("Halal", "Vegan", "Vegetarian", "Gluten Free")
    val availablePreferences = listOf(
        "Acai Shop", "African", "American", "Art Gallery", "Asian", "Asian Fusion",
        "Athletic Field", "Atm", "Auditorium", "Bagel Shop", "Bakery", "Banquet Hall",
        "Bar", "Bar And Grill", "BBQ", "Beauty Salon", "Beer Garden", "Bistro",
        "Brazilian", "Breakfast", "Brewery", "Brewpub", "British", "Brunch",
        "Bubble Tea", "Budget", "Buffet", "Burgers", "Burrito", "Cafe", "Cajun",
        "Cake Shop", "Canadian", "Caribbean", "Casual Dining", "Chicken",
        "Chicken Wings", "Chinese", "Chinese Noodle", "Chocolate Shop", "Cocktail Bar",
        "Coffee", "Coffee Roastery", "Coffee Stand", "Concert Hall", "Confectionery",
        "Contemporary", "Corporate Office", "Deli", "Dessert", "Donuts", "European",
        "Expensive", "Falafel", "Family", "Fast Food", "Finance", "Fine Dining",
        "Florist", "French", "Fusion", "Gas Station", "Gastropub", "German",
        "Gift Shop", "Golf Course", "Greek", "Groceries", "Healthy", "Hookah Bar",
        "Ice Cream", "Indian", "Indoor Golf Course", "Irish Pub", "Italian",
        "Japanese", "Juice Shop", "Karaoke", "Kebab Shop", "Korean", "Korean BBQ",
        "Late Night", "Lebanese", "Local", "Lounge Bar", "Mediterranean", "Mexican",
        "Middle Eastern", "Miniature Golf Course", "Nail Salon", "Noodles",
        "North Indian", "Pakistani", "Pastries", "Pizza", "Pub", "Quick Bite",
        "Ramen", "Salad", "Sandwich Shop"
    )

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
            onValueChange = {
                name = it
                if (nameError != null) nameError = null
            },
            label = { Text("Username") },
            singleLine = true,
            isError = nameError != null,
            supportingText = nameError?.let { error -> { Text(error) } },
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
                    val trimmedName = name.trim()
                    if (trimmedName.isEmpty()) {
                        nameError = "Username cannot be empty"
                        return@Button
                    }

                    // Auto-generate new initials from the updated username
                    val initials = trimmedName.split(" ")
                        .mapNotNull { it.firstOrNull()?.uppercase() }
                        .joinToString("")
                        .take(2)

                    // Bundle the new data and send it back to the main UI
                    val updatedUser = initialUser.copy(
                        name = trimmedName,
                        initials = if (initials.isNotEmpty()) initials else "?",
                        location = location.trim(),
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
