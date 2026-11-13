package com.example.cs346_project.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

@Composable
fun FriendsModal(
    friends: List<String>,
    search: String,
    isAdding: Boolean,
    status: String,
    onSearchChange: (String) -> Unit,
    onAdd: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 24.dp)
            .heightIn(max = 600.dp),
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Friends")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = search,
                    onValueChange = onSearchChange,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Username") }
                )
                Button(onClick = onAdd, enabled = search.isNotBlank() && !isAdding) {
                    if (isAdding) CircularProgressIndicator()
                    else Text("Add")
                }
            }

            if (status.isNotBlank()) Text(status)
            HorizontalDivider()
            LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                items(friends) { friend -> Text(friend, modifier = Modifier.padding(vertical = 8.dp)) }
            }
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                Text("Close")
            }
        }
    }
}

@Composable
fun SessionUsersModal(
    usernames: List<String>,
    onClose: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 24.dp)
            .heightIn(max = 600.dp),
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("In this session")
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                items(usernames) { username ->
                    Text(username, modifier = Modifier.padding(vertical = 8.dp))
                }
            }
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                Text("Close")
            }
        }
    }
}
