package com.studypur.quizx.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.unit.dp

/** Shared layout rhythm. Keep text on Android's system fonts for script fallback. */
object QuizXSpacing {
    val xs = 4.dp
    val small = 8.dp
    val medium = 16.dp
    val large = 24.dp
    val extraLarge = 32.dp
    val contentMaxWidth = 600.dp
    val minimumTouchTarget = 48.dp
}

val QuizXShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

// Material's system-font typography keeps Hindi/Devanagari fallback and font scaling.
val QuizXTypography = Typography()
