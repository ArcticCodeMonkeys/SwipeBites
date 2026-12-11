// AI-generated: co-authored with Claude Code (Anthropic, Claude Opus 5.5) and reviewed by Carter.
// See the GenAI section of the README.

package com.example.cs346_project.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import client.generated.resources.Res
import client.generated.resources.swipebites_icon
import client.generated.resources.swipebites_logo
import client.generated.resources.swipebites_logo_dark
import com.example.cs346_project.ui.theme.SwipeBitesColors
import org.jetbrains.compose.resources.painterResource

/** The square SwipeBites mark, used as the window and dock icon. */
@Composable
fun swipeBitesIconPainter(): Painter = painterResource(Res.drawable.swipebites_icon)

/**
 * The full SwipeBites logo (mark and wordmark). In the light theme it's the ink-on-cream
 * version, with rounded corners so its cream reads as a badge; in the dark theme it's the
 * version whose background matches the dark theme's, so it blends in.
 */
@Composable
fun SwipeBitesLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(
            if (SwipeBitesColors.isDark) Res.drawable.swipebites_logo_dark else Res.drawable.swipebites_logo
        ),
        contentDescription = "SwipeBites",
        contentScale = ContentScale.Fit,
        modifier = modifier.clip(RoundedCornerShape(20.dp))
    )
}
