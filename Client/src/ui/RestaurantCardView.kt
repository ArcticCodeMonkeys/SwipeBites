// AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

package ui

import androidx.compose.animation.core.Animatable
import com.example.cs346_project.ui.theme.SwipeBitesColors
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import model.RestaurantCard
import kotlinx.coroutines.launch

/**
 * A restaurant card that fills whatever size [modifier] gives it, showing less detail as it gets smaller.
 */
@OptIn(ExperimentalLayoutApi::class)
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
    // Which of the card's photos is showing; moves on when one fails to load
    var photoIndex by remember(card.restaurantId) { mutableIntStateOf(0) }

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
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // Show less on smaller cards instead of squeezing everything in
            val compact = maxHeight < 300.dp || maxWidth < 260.dp
            val roomy = maxHeight >= 420.dp && maxWidth >= 320.dp

            // Background: fallback color, covered by the first photo that loads
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SwipeBitesColors.extra.photoPlaceholder)
            )
            card.photoCandidates.getOrNull(photoIndex)?.let { url ->
                AsyncImage(
                    model = url,
                    contentDescription = card.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onError = { photoIndex++ }
                )
            }

            // Gradient scrim for text readability, proportional to the card's height
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.4f to Color.Transparent,
                            1f to SwipeBitesColors.extra.photoScrim.copy(alpha = 0.85f)
                        )
                    )
            )

            if (onClick != null && card.hasMenu) {
                Text(
                    text = if (card.menuItems.isEmpty()) "Tap for menu"
                    else "Tap for menu · ${card.menuItems.size} dishes",
                    color = SwipeBitesColors.extra.onPhoto,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp)
                        .background(
                            color = SwipeBitesColors.extra.photoScrim.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(if (compact) 16.dp else 24.dp)
            ) {
                card.hoursNote?.takeIf { it.isNotBlank() }?.let { note ->
                    // Amber for closed or closing soon, so it stands out from the reason
                    val warning = note.startsWith("Closed") || note.startsWith("Closes soon")
                    CardChip(
                        text = note,
                        background = if (warning) SwipeBitesColors.extra.photoWarning.copy(alpha = 0.85f)
                        else SwipeBitesColors.extra.photoScrim.copy(alpha = 0.6f)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                val reason = card.reason?.takeIf { it.isNotBlank() }
                if (roomy && reason != null) {
                    CardChip(text = reason, maxLines = 2)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                val dietaryLabels = card.dietaryLabels()
                if (!compact && dietaryLabels.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        dietaryLabels.take(if (roomy) 4 else 2).forEach { CardChip(text = it) }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Text(
                    text = card.name,
                    style = if (compact) MaterialTheme.typography.titleLarge
                    else MaterialTheme.typography.headlineMedium,
                    color = SwipeBitesColors.extra.onPhoto,
                    fontWeight = FontWeight.Bold,
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )

                val details = card.detailsLine(includeDistance = !compact)
                if (details.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(if (compact) 4.dp else 8.dp))
                    Text(
                        text = details,
                        style = if (compact) MaterialTheme.typography.bodyMedium
                        else MaterialTheme.typography.bodyLarge,
                        color = SwipeBitesColors.extra.onPhotoMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CardChip(
    text: String,
    maxLines: Int = 1,
    background: Color = SwipeBitesColors.extra.photoScrim.copy(alpha = 0.6f)
) {
    Text(
        text = text,
        color = SwipeBitesColors.extra.onPhoto,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .background(
                color = background,
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

private fun RestaurantCard.dietaryLabels(): List<String> {
    val flags = (dietaryFlags + displayTags).map { it.trim().lowercase() }.toSet()
    return listOf(
        "vegetarian" to "Vegetarian",
        "halal" to "Halal",
        "vegan" to "Vegan",
        "gluten-free" to "Gluten-free"
    ).filter { (flag, _) -> flag in flags }.map { (_, label) -> label }
}

/** "$$ • ★ 4.5 • 2.1 km away", skipping any part we don't have. */
private fun RestaurantCard.detailsLine(includeDistance: Boolean): String = listOfNotNull(
    priceTier.takeIf { it.isNotBlank() },
    ratingLabel().takeIf { rating > 0f },
    distanceString.takeIf { includeDistance && it.isNotBlank() }
).joinToString(" • ")

private fun RestaurantCard.ratingLabel(): String {
    val roundedRating = kotlin.math.round(rating * 10f) / 10f
    return "★ $roundedRating"
}
