package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class GradenStudioColors(
    val canvas: Color = GradenObsidian,
    val panel: Color = GradenSurface,
    val card: Color = GradenSurfaceElevated,
    val cardHigh: Color = GradenSurfaceHighest,
    val border: Color = GradenOutline,
    val borderSubtle: Color = GradenOutlineSubtle,
    val accent: Color = GradenAmber,
    val accentPressed: Color = GradenAmberPressed,
    val accentContainer: Color = GradenAmberContainer,
    val clipBlue: Color = GradenClipBlue,
    val clipBlueContainer: Color = GradenClipBlueContainer,
    val audioGreen: Color = GradenAudioGreen,
    val audioGreenContainer: Color = GradenAudioGreenContainer,
    val textPurple: Color = GradenTextLayerPurple,
    val textPrimary: Color = GradenTextPrimary,
    val textSecondary: Color = GradenTextSecondary,
    val textMuted: Color = GradenTextMuted,
    val lumaBg: Color = ChannelLumaBg,
    val lumaText: Color = ChannelLumaText,
    val redBg: Color = ChannelRedBg,
    val redText: Color = ChannelRedText,
    val greenBg: Color = ChannelGreenBg,
    val greenText: Color = ChannelGreenText,
    val blueBg: Color = ChannelBlueBg,
    val blueText: Color = ChannelBlueText,
    val error: Color = GradenError
)

val LocalGradenColors = staticCompositionLocalOf { GradenStudioColors() }

private val GradenDarkColorScheme = darkColorScheme(
    primary = GradenAmber,
    onPrimary = Color(0xFF111115),
    primaryContainer = GradenAmberContainer,
    onPrimaryContainer = GradenAmber,
    secondary = GradenClipBlue,
    onSecondary = Color.White,
    secondaryContainer = GradenClipBlueContainer,
    onSecondaryContainer = GradenClipBlue,
    tertiary = GradenAudioGreen,
    onTertiary = Color(0xFF07190D),
    background = GradenObsidian,
    onBackground = GradenTextPrimary,
    surface = GradenSurface,
    onSurface = GradenTextPrimary,
    surfaceVariant = GradenSurfaceElevated,
    onSurfaceVariant = GradenTextSecondary,
    surfaceContainerLowest = GradenObsidian,
    surfaceContainerLow = GradenSurface,
    surfaceContainer = GradenSurfaceElevated,
    surfaceContainerHigh = GradenSurfaceHighest,
    outline = GradenOutline,
    outlineVariant = GradenOutlineSubtle,
    error = GradenError,
    onError = Color.White
)

private val GradenShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun GradenTheme(
    content: @Composable () -> Unit
) {
    val studioColors = GradenStudioColors()
    CompositionLocalProvider(LocalGradenColors provides studioColors) {
        MaterialTheme(
            colorScheme = GradenDarkColorScheme,
            typography = GradenTypography,
            shapes = GradenShapes,
            content = content
        )
    }
}
