package com.studypur.quizx.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.studypur.quizx.auth.session.UserRole

private val StudentLightColors = lightColorScheme(
    primary = md_theme_light_primary,
    onPrimary = md_theme_light_onPrimary,
    primaryContainer = md_theme_light_primaryContainer,
    onPrimaryContainer = md_theme_light_onPrimaryContainer,
    secondary = md_theme_light_secondary,
    onSecondary = md_theme_light_onSecondary,
    secondaryContainer = md_theme_light_secondaryContainer,
    onSecondaryContainer = md_theme_light_onSecondaryContainer,
    tertiary = md_theme_light_tertiary,
    onTertiary = md_theme_light_onTertiary,
    tertiaryContainer = md_theme_light_tertiaryContainer,
    onTertiaryContainer = md_theme_light_onTertiaryContainer,
    error = md_theme_light_error,
    onError = md_theme_light_onError,
    background = md_theme_light_background,
    onBackground = md_theme_light_onBackground,
    surface = md_theme_light_surface,
    onSurface = md_theme_light_onSurface,
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF3E4A5B),
    outline = androidx.compose.ui.graphics.Color(0xFF68768A),
)

private val StudentDarkColors = darkColorScheme(
    primary = md_theme_dark_primary,
    onPrimary = md_theme_dark_onPrimary,
    primaryContainer = md_theme_dark_primaryContainer,
    onPrimaryContainer = md_theme_dark_onPrimaryContainer,
    secondary = md_theme_dark_secondary,
    onSecondary = md_theme_dark_onSecondary,
    secondaryContainer = md_theme_dark_secondaryContainer,
    onSecondaryContainer = md_theme_dark_onSecondaryContainer,
    tertiary = md_theme_dark_tertiary,
    onTertiary = md_theme_dark_onTertiary,
    tertiaryContainer = md_theme_dark_tertiaryContainer,
    onTertiaryContainer = md_theme_dark_onTertiaryContainer,
    error = md_theme_dark_error,
    onError = md_theme_dark_onError,
    background = md_theme_dark_background,
    onBackground = md_theme_dark_onBackground,
    surface = md_theme_dark_surface,
    onSurface = md_theme_dark_onSurface,
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF313C4B),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFCCD5E2),
    outline = androidx.compose.ui.graphics.Color(0xFF9AA9BB),
)

private val CreatorLightColors = lightColorScheme(
    primary = creator_light_primary,
    onPrimary = creator_light_onPrimary,
    primaryContainer = creator_light_primaryContainer,
    onPrimaryContainer = creator_light_onPrimaryContainer,
    secondary = creator_light_secondary,
    onSecondary = creator_light_onSecondary,
    secondaryContainer = creator_light_secondaryContainer,
    onSecondaryContainer = creator_light_onSecondaryContainer,
    background = md_theme_light_background,
    onBackground = md_theme_light_onBackground,
    surface = md_theme_light_surface,
    onSurface = md_theme_light_onSurface,
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF3E4A5B),
    outline = androidx.compose.ui.graphics.Color(0xFF68768A),
)

private val CreatorDarkColors = darkColorScheme(
    primary = creator_dark_primary,
    onPrimary = creator_dark_onPrimary,
    primaryContainer = creator_dark_primaryContainer,
    onPrimaryContainer = creator_dark_onPrimaryContainer,
    secondary = creator_dark_secondary,
    onSecondary = creator_dark_onSecondary,
    secondaryContainer = creator_dark_secondaryContainer,
    onSecondaryContainer = creator_dark_onSecondaryContainer,
    background = md_theme_dark_background,
    onBackground = md_theme_dark_onBackground,
    surface = md_theme_dark_surface,
    onSurface = md_theme_dark_onSurface,
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF313C4B),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFCCD5E2),
    outline = androidx.compose.ui.graphics.Color(0xFF9AA9BB),
)

private val OwnerLightColors = lightColorScheme(
    primary = owner_light_primary,
    onPrimary = owner_light_onPrimary,
    primaryContainer = owner_light_primaryContainer,
    onPrimaryContainer = owner_light_onPrimaryContainer,
    secondary = owner_light_secondary,
    onSecondary = owner_light_onSecondary,
    secondaryContainer = owner_light_secondaryContainer,
    onSecondaryContainer = owner_light_onSecondaryContainer,
    background = md_theme_light_background,
    onBackground = md_theme_light_onBackground,
    surface = md_theme_light_surface,
    onSurface = md_theme_light_onSurface,
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF3E4A5B),
    outline = androidx.compose.ui.graphics.Color(0xFF68768A),
)

private val OwnerDarkColors = darkColorScheme(
    primary = owner_dark_primary,
    onPrimary = owner_dark_onPrimary,
    primaryContainer = owner_dark_primaryContainer,
    onPrimaryContainer = owner_dark_onPrimaryContainer,
    secondary = owner_dark_secondary,
    onSecondary = owner_dark_onSecondary,
    secondaryContainer = owner_dark_secondaryContainer,
    onSecondaryContainer = owner_dark_onSecondaryContainer,
    background = md_theme_dark_background,
    onBackground = md_theme_dark_onBackground,
    surface = md_theme_dark_surface,
    onSurface = md_theme_dark_onSurface,
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF313C4B),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFCCD5E2),
    outline = androidx.compose.ui.graphics.Color(0xFF9AA9BB),
)

/**
 * Material3 theme. Status-bar / navigation-bar appearance is controlled by
 * `MainActivity` via `enableEdgeToEdge` + insets-aware Scaffolding, not by
 * `window.statusBarColor` (which is no longer respected on Android 15+).
 */
@Composable
fun QuizXTheme(
    userRole: UserRole = UserRole.STUDENT,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = when (userRole) {
        UserRole.OWNER -> if (darkTheme) OwnerDarkColors else OwnerLightColors
        UserRole.CREATOR -> if (darkTheme) CreatorDarkColors else CreatorLightColors
        UserRole.STUDENT -> if (darkTheme) StudentDarkColors else StudentLightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = QuizXTypography,
        shapes = QuizXShapes,
        content = content
    )
}
