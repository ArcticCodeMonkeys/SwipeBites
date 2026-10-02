package com.example.cs346_project.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.cs346_project.model.RestaurantCard
import kotlinx.coroutines.launch

@Composable
fun RestaurantCardView(
    card: RestaurantCard,
    modifier: Modifier = Modifier,
    onSwipeLeft: () -> Unit = {},
    onSwipeRight: () -> Unit = {}
) {
    // Coroutine scope is required to launch animations in the background
    val coroutineScope = rememberCoroutineScope()

    // Upgraded to Animatable for smooth fix
    val swipeOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }

    // The X-axis pixel boundary that counts as a definitive swipe
    val swipeThreshold = 400f

    Card(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(0.75f)
            .padding(16.dp)
            .graphicsLayer {
                translationX = swipeOffset.value.x
                translationY = swipeOffset.value.y
                rotationZ = swipeOffset.value.x / 20f
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        coroutineScope.launch {
                            // The Math: Did they drag it far enough?
                            if (swipeOffset.value.x > swipeThreshold) {
                                // Right Swipe - Animate off-screen to the right
                                swipeOffset.animateTo(
                                    targetValue = Offset(1000f, swipeOffset.value.y),
                                    animationSpec = tween(durationMillis = 300)
                                )
                                onSwipeRight()
                            } else if (swipeOffset.value.x < -swipeThreshold) {
                                // Left Swipe - Animate off-screen to the left
                                swipeOffset.animateTo(
                                    targetValue = Offset(-1000f, swipeOffset.value.y),
                                    animationSpec = tween(durationMillis = 300)
                                )
                                onSwipeLeft()
                            } else {
                                // Snap Back - Animate back to the origin
                                swipeOffset.animateTo(
                                    targetValue = Offset.Zero,
                                    animationSpec = tween(durationMillis = 400)
                                )
                            }
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        coroutineScope.launch {
                            // Instantly track the finger during the active drag
                            swipeOffset.snapTo(swipeOffset.value + dragAmount)
                        }
                    }
                )
            },
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = card.imageUrls.firstOrNull(),
                contentDescription = "Photo of ${card.name}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)),
                            startY = 300f
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(24.dp)
            ) {
                Text(
                    text = card.name,
                    style = MaterialTheme.typography.headlineLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${card.priceTier} • ${card.distanceString}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.LightGray
                )
            }
        }
    }
}