package com.aether.player.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aether.player.core.model.OledAccent

// Modern Obsidian Cinema Material 3 layered tonal surface palette
val OledBlack = Color(0xFF000000)
val OledSurface = Color(0xFF0D1017)
val OledSurfaceContainer = Color(0xFF151A26)
val OledSurfaceHigh = Color(0xFF1E2536)
val OledBorder = Color(0x0FFFFFFF) // Whisper-thin white @ 6% alpha hairline
val AetherCyan = Color(0xFF22D3EE)
val TextPrimary = Color(0xFFF3F6FA)
val TextSecondary = Color(0xFF94A3B8)

private val AetherTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, color = TextPrimary),
    titleLarge = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, color = TextPrimary),
    titleMedium = TextStyle(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, color = TextSecondary),
    labelMedium = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp, color = TextPrimary),
    labelSmall = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp, color = TextPrimary),
)

@Composable
fun AetherTheme(
    accent: OledAccent = OledAccent.CYAN,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = if (accent == OledAccent.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(context).copy(
            background = OledBlack,
            surface = OledBlack,
            surfaceContainerLowest = OledBlack,
            surfaceContainerLow = OledSurface,
            surfaceContainer = OledSurfaceContainer,
            surfaceContainerHigh = OledSurfaceHigh,
            outlineVariant = OledBorder,
        )
    } else {
        val primary = Color(accent.hex)
        darkColorScheme(
            primary = primary,
            onPrimary = Color(0xFF040A10),
            primaryContainer = primary.copy(alpha = 0.18f),
            onPrimaryContainer = Color.White,
            secondary = primary.copy(alpha = 0.78f),
            background = OledBlack,
            onBackground = TextPrimary,
            surface = OledBlack,
            onSurface = TextPrimary,
            surfaceVariant = OledSurfaceContainer,
            onSurfaceVariant = TextSecondary,
            surfaceContainerLowest = OledBlack,
            surfaceContainerLow = OledSurface,
            surfaceContainer = OledSurfaceContainer,
            surfaceContainerHigh = OledSurfaceHigh,
            surfaceContainerHighest = Color(0xFF252E42),
            outline = Color(0x26FFFFFF),
            outlineVariant = OledBorder,
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AetherTypography,
        content = content,
    )
}
