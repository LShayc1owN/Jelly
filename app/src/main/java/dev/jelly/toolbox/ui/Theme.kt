package dev.jelly.toolbox.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import dev.jelly.toolbox.Appearance

private val light = lightColorScheme(
    primary = Color(0xFF6943C8), onPrimary = Color.White,
    primaryContainer = Color(0xFFE8DFFF), onPrimaryContainer = Color(0xFF392068),
    secondary = Color(0xFF66597F), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5DCFF), onSecondaryContainer = Color(0xFF45268C),
    tertiary = Color(0xFF146B66), tertiaryContainer = Color(0xFFD3F3EB),
    background = Color(0xFFF7F6FC), onBackground = Color(0xFF201D2C),
    surface = Color.White, onSurface = Color(0xFF201D2C),
    surfaceDim = Color(0xFFF3F1FA), surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F1FC), surfaceContainer = Color(0xFFF0EDF9),
    surfaceContainerHigh = Color(0xFFF5F2FF), surfaceContainerHighest = Color(0xFFE8E6F0),
    onSurfaceVariant = Color(0xFF656171), outline = Color(0xFF797586),
    outlineVariant = Color(0xFFE8E5EF),
)

private val dark = darkColorScheme(
    primary = Color(0xFFCAB5FF), onPrimary = Color(0xFF371B73),
    primaryContainer = Color(0xFF4D3784), onPrimaryContainer = Color(0xFFEBE2FF),
    secondary = Color(0xFFCDC1E3), onSecondary = Color(0xFF342758),
    secondaryContainer = Color(0xFF534080), onSecondaryContainer = Color(0xFFF0E9FF),
    tertiary = Color(0xFF93DDCA), tertiaryContainer = Color(0xFF1E4945),
    background = Color(0xFF15141C), onBackground = Color(0xFFF4EFFD),
    surface = Color(0xFF22212C), onSurface = Color(0xFFF4EFFD),
    surfaceDim = Color(0xFF1E1C28), surfaceContainerLowest = Color(0xFF101016),
    surfaceContainerLow = Color(0xFF26232F), surfaceContainer = Color(0xFF302B41),
    surfaceContainerHigh = Color(0xFF322E40), surfaceContainerHighest = Color(0xFF43404F),
    onSurfaceVariant = Color(0xFFC3BECE), outline = Color(0xFF9B96A9),
    outlineVariant = Color(0xFF393641),
)

@Composable
internal fun JellyTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val night = when (appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as Activity).window
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
    }
    MaterialTheme(colorScheme = if (night) dark else light, content = content)
}
