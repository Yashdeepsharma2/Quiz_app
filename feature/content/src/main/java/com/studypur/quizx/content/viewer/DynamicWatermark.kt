package com.studypur.quizx.content.viewer

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp

@Composable
fun DynamicWatermark(watermarkText: String, isVideo: Boolean = false) {
    if (watermarkText.isBlank()) return

    val infiniteTransition = rememberInfiniteTransition(label = "watermarkTransition")

    // Animate X position from 0 to 1000 (we'll scale this)
    val animatedX by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 15000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "watermarkX"
    )

    // Animate Y position with a different duration for a diagonal "bouncing" effect
    val animatedY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 23000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "watermarkY"
    )

    val density = LocalDensity.current
    val isDark = isVideo || isSystemInDarkTheme()

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {
        // Convert DP constraints to raw Pixels for IntOffset calculation
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }

        // Calculate actual pixel positions based on container bounds
        // Keeping it slightly away from the exact edges (150px/50px approx buffer) to prevent clipping
        val xOffset = (animatedX * (maxWidthPx - 350f)).toInt()
        val yOffset = (animatedY * (maxHeightPx - 150f)).toInt()

        Text(
            text = watermarkText,
            color = if (isDark) Color.White.copy(alpha = 0.3f) else Color.Black.copy(alpha = 0.2f),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .offset { IntOffset(xOffset, yOffset) }
                .rotate(-15f) // Diagonal text
        )
    }
}
