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
import com.example.cs346_project.ui.RestaurantCardView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Cs346_projectTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.White
                ) {

                }
            }
            val viewModel: SwipeViewModel = viewModel()
            SwipeDeckScreen(viewModel = viewModel)
        }
    }

}