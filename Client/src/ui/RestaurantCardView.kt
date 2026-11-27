package ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import model.RestaurantCard
import kotlinx.coroutines.launch

@Composable
fun RestaurantCardView(
    card: RestaurantCard,
    isSwipeable: Boolean = true,
    modifier: Modifier = Modifier,
    onSwipeLeft: () -> Unit = {},
    onSwipeRight: () -> Unit = {},
    /** Called on a tap (not a drag), e.g. to show the menu. Null makes the card ignore taps. */
    onClick: (() -> Unit)? = null
) {
    val coroutineScope = rememberCoroutineScope()
    val swipeOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }

    val currentOnSwipeRight = rememberUpdatedState(onSwipeRight)
    val currentOnSwipeLeft = rememberUpdatedState(onSwipeLeft)
    val currentOnClick = rememberUpdatedState(onClick)

    val swipeThreshold = 150f

    val swipeModifier = if (isSwipeable) {
        Modifier.pointerInput(card.restaurantId) {
            detectDragGestures(
                onDragEnd = {
                    coroutineScope.launch {
                        if (swipeOffset.value.x > swipeThreshold) {
                            swipeOffset.animateTo(
                                targetValue = Offset(2000f, swipeOffset.value.y),
                                animationSpec = tween(durationMillis = 250)
                            )
                            currentOnSwipeRight.value()
                        } else if (swipeOffset.value.x < -swipeThreshold) {
                            swipeOffset.animateTo(
                                targetValue = Offset(-2000f, swipeOffset.value.y),
                                animationSpec = tween(durationMillis = 250)
                            )
                            currentOnSwipeLeft.value()
                        } else {
                            swipeOffset.animateTo(
                                targetValue = Offset.Zero,
                                animationSpec = tween(durationMillis = 300)
                            )
                        }
                    }
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    coroutineScope.launch {
                        swipeOffset.snapTo(swipeOffset.value + dragAmount)
                    }
                }
            )
        }
    } else {
        Modifier
    }

    // A drag consumes the pointer once it passes the touch slop, which cancels this tap, so a swipe
    // never opens the menu
    val tapModifier = if (onClick != null) {
        Modifier.pointerInput(card.restaurantId) {
            detectTapGestures(onTap = { currentOnClick.value?.invoke() })
        }
    } else {
        Modifier
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(0.75f)
            .padding(16.dp)
            .graphicsLayer {
                translationX = swipeOffset.value.x
                translationY = swipeOffset.value.y
                rotationZ = swipeOffset.value.x / 40f
                alpha = (1f - (kotlin.math.abs(swipeOffset.value.x) / 2000f)).coerceIn(0f, 1f)
            }
            .then(swipeModifier)
            .then(tapModifier),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Background: photo or fallback color
            if (card.photoUrl != null) {
                AsyncImage(
                    model = card.photoUrl,
                    contentDescription = card.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF5E4636))
                )
            }

            // Gradient scrim for text readability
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

            if (onClick != null && card.hasMenu) {
                Text(
                    text = if (card.menuItems.isEmpty()) "Tap for menu"
                    else "Tap for menu · ${card.menuItems.size} dishes",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp)
                        .background(
                            color = Color.Black.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(24.dp)
            ) {
                card.reason?.let { reason ->
                    Text(
                        text = reason,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .background(
                                color = Color.Black.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Text(
                    text = card.name,
                    style = MaterialTheme.typography.headlineLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${card.priceTier} • ${card.ratingLabel()} • ${card.distanceString}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.LightGray
                )
            }

            val dietaryFlags = (card.dietaryFlags + card.displayTags)
                .map { it.trim().lowercase() }
                .toSet()
            val dietaryLabels = buildList {
                listOf(
                    "vegetarian" to "Vegetarian",
                    "halal" to "Halal",
                    "vegan" to "Vegan",
                    "gluten-free" to "Gluten-free"
                ).forEach { (flag, label) ->
                    if (flag in dietaryFlags) add(label)
                }
            }
            if (dietaryLabels.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    dietaryLabels.forEach { label ->
                        Text(
                            text = label,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .background(
                                    color = Color.Black.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun RestaurantCard.ratingLabel(): String {
    val roundedRating = kotlin.math.round(rating * 10f) / 10f
    return "★ $roundedRating"
}
