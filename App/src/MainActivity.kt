package com.example.cs346_project

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.example.cs346_project.ui.theme.Cs346_projectTheme
import com.example.cs346_project.ui.SwipeDeckScreen
import com.example.cs346_project.viewmodel.SwipeViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cs346_project.model.RestaurantCard
import com.example.cs346_project.ui.MatchFoundScreen
import com.example.cs346_project.ui.RestaurantCardView
import androidx.compose.runtime.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var matchedCard by remember { mutableStateOf<RestaurantCard?>(null) }

            // Get the ViewModel
            val swipeViewModel: SwipeViewModel = viewModel()

            // Observe the data (replace 'uiState' or 'deck' with whatever variable holds your list in the ViewModel)
            val cardStack = swipeViewModel.uiState.collectAsState().value

            Cs346_projectTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.White
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (matchedCard != null) {
                            // Note: using cardStack.deck.last() grabs the top card that was just swiped
                            MatchFoundScreen(
                                restaurant = matchedCard!!, // The !! tells Kotlin we are sure it is not null here
                                onDirectionsClick = {
                                    matchedCard = null // Sets it back to null to return to swiping
                                },
                                onMenuClick = { }
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                cardStack.deck.reversed().forEach { cardData ->
                                    RestaurantCardView(
                                        card = cardData,
                                        onSwipeRight = {
                                            println("SWIPE RIGHT DETECTED IN MAIN ACTIVITY")
                                            matchedCard = cardData
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}