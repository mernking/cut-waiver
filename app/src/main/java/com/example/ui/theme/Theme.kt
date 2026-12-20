package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.example.model.AppAccentColor
import com.example.model.AppThemeMode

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

private val GradenShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun GradenTheme(
    themeMode: AppThemeMode = AppThemeMode.OBSIDIAN,
    accentColor: AppAccentColor = AppAccentColor.AMBER,
    customAccentHex: Long? = null,
    content: @Composable () -> Unit
) {
    val accent = remember(accentColor, customAccentHex) {
        if (customAccentHex != null) Color(customAccentHex or 0xFF000000L)
        else Color(accentColor.primaryHex)
    }
    val accentPressed = remember(accentColor, customAccentHex) {
        if (customAccentHex != null) {
            val c = Color(customAccentHex or 0xFF000000L)
            Color(red = (c.red * 0.78f), green = (c.green * 0.78f), blue = (c.blue * 0.78f), alpha = 1f)
        } else {
            Color(accentColor.pressedHex)
        }
    }
    val onAccent = if (accent.luminance() > 0.45f) Color(0xFF111115) else Color.White

    val studioColors = remember(themeMode, accentColor, customAccentHex) {
        when (themeMode) {
            AppThemeMode.OBSIDIAN -> GradenStudioColors(
                accent = accent,
                accentPressed = accentPressed,
                accentContainer = accent.copy(alpha = 0.22f)
            )
            AppThemeMode.MIDNIGHT -> GradenStudioColors(
                canvas = Color(0xFF0A0F1A),
                panel = Color(0xFF101726),
                card = Color(0xFF172136),
                cardHigh = Color(0xFF1F2B44),
                border = Color(0xFF2D3B59),
                borderSubtle = Color(0xFF1C263B),
                accent = accent,
                accentPressed = accentPressed,
                accentContainer = accent.copy(alpha = 0.22f),
                textPrimary = Color(0xFFEAF0FA),
                textSecondary = Color(0xFFA9B7D0),
                textMuted = Color(0xFF6B7B99)
            )
            AppThemeMode.CHARCOAL -> GradenStudioColors(
                canvas = Color(0xFF161618),
                panel = Color(0xFF1F1F23),
                card = Color(0xFF29292F),
                cardHigh = Color(0xFF33333B),
                border = Color(0xFF45454F),
                borderSubtle = Color(0xFF2C2C33),
                accent = accent,
                accentPressed = accentPressed,
                accentContainer = accent.copy(alpha = 0.24f),
                textPrimary = Color(0xFFF3F3F5),
                textSecondary = Color(0xFFB7B7C2),
                textMuted = Color(0xFF7D7D8A)
            )
            AppThemeMode.LIGHT -> GradenStudioColors(
                canvas = Color(0xFFF4F5F8),
                panel = Color(0xFFFFFFFF),
                card = Color(0xFFECEEF3),
                cardHigh = Color(0xFFE2E6EE),
                border = Color(0xFFC8CFD9),
                borderSubtle = Color(0xFFDEE3EC),
                accent = accent,
                accentPressed = accentPressed,
                accentContainer = accent.copy(alpha = 0.16f),
                clipBlue = Color(0xFF2563EB),
                clipBlueContainer = Color(0xFFDBEAFE),
                audioGreen = Color(0xFF059669),
                audioGreenContainer = Color(0xFFD1FAE5),
                textPurple = Color(0xFF7C3AED),
                textPrimary = Color(0xFF111827),
                textSecondary = Color(0xFF4B5563),
                textMuted = Color(0xFF6B7280),
                error = Color(0xFFDC2626)
            )
        }
    }

    val colorScheme = remember(themeMode, accentColor, studioColors) {
        if (themeMode == AppThemeMode.LIGHT) {
            lightColorScheme(
                primary = accent,
                onPrimary = onAccent,
                primaryContainer = studioColors.accentContainer,
                onPrimaryContainer = accentPressed,
                secondary = studioColors.clipBlue,
                onSecondary = Color.White,
                secondaryContainer = studioColors.clipBlueContainer,
                onSecondaryContainer = studioColors.clipBlue,
                tertiary = studioColors.audioGreen,
                onTertiary = Color.White,
                background = studioColors.canvas,
                onBackground = studioColors.textPrimary,
                surface = studioColors.panel,
                onSurface = studioColors.textPrimary,
                surfaceVariant = studioColors.card,
                onSurfaceVariant = studioColors.textSecondary,
                surfaceContainerLowest = studioColors.canvas,
                surfaceContainerLow = studioColors.panel,
                surfaceContainer = studioColors.card,
                surfaceContainerHigh = studioColors.cardHigh,
                outline = studioColors.border,
                outlineVariant = studioColors.borderSubtle,
                error = studioColors.error,
                onError = Color.White
            )
        } else {
            darkColorScheme(
                primary = accent,
                onPrimary = onAccent,
                primaryContainer = studioColors.accentContainer,
                onPrimaryContainer = accent,
                secondary = studioColors.clipBlue,
                onSecondary = Color.White,
                secondaryContainer = studioColors.clipBlueContainer,
                onSecondaryContainer = studioColors.clipBlue,
                tertiary = studioColors.audioGreen,
                onTertiary = Color(0xFF07190D),
                background = studioColors.canvas,
                onBackground = studioColors.textPrimary,
                surface = studioColors.panel,
                onSurface = studioColors.textPrimary,
                surfaceVariant = studioColors.card,
                onSurfaceVariant = studioColors.textSecondary,
                surfaceContainerLowest = studioColors.canvas,
                surfaceContainerLow = studioColors.panel,
                surfaceContainer = studioColors.card,
                surfaceContainerHigh = studioColors.cardHigh,
                outline = studioColors.border,
                outlineVariant = studioColors.borderSubtle,
                error = studioColors.error,
                onError = Color.White
            )
        }
    }

    CompositionLocalProvider(LocalGradenColors provides studioColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = GradenTypography,
            shapes = GradenShapes,
            content = content
        )
    }
}
