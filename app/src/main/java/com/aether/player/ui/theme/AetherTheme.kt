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

val OledBlack = Color(0xFF000000)
val OledSurface = Color(0xFF0A0D12)
val OledSurfaceContainer = Color(0xFF11161E)
val OledSurfaceHigh = Color(0xFF19202B)
val OledBorder = Color(0x1FFFFFFF)
val AetherCyan = Color(0xFF00E5FF)
val AetherCyanDim = Color(0xFF00838F)
val TextPrimary = Color(0xFFF3F6FA)
val TextSecondary = Color(0xFF8C97A8)

private val AetherDarkColorScheme = darkColorScheme(
    primary = AetherCyan,
    onPrimary = Color(0xFF002026),
    primaryContainer = Color(0xFF003B46),
    onPrimaryContainer = Color(0xFFB3F7FF),
    secondary = Color(0xFF82D6E3),
    onSecondary = Color(0xFF002F36),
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
    surfaceContainerHighest = Color(0xFF212A38),
    outline = Color(0x33FFFFFF),
    outlineVariant = OledBorder,
)

private val AetherTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        color = TextPrimary,
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        color = TextPrimary,
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        fontWeight = FontWeight.Normal,
        color = TextSecondary,
    ),
    labelMedium = TextStyle(
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
        color = TextPrimary,
    ),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp,
        color = TextPrimary,
    ),
)

@Composable
fun AetherTheme(
    useDynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val baseScheme = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(context).copy(
            // Preserve true #000000 OLED black even when Dynamic Color is enabled
            background = OledBlack,
            surface = OledBlack,
            surfaceContainerLowest = OledBlack,
            surfaceContainerLow = OledSurface,
            surfaceContainer = OledSurfaceContainer,
            surfaceContainerHigh = OledSurfaceHigh,
        )
    } else {
        AetherDarkColorScheme
    }

    MaterialTheme(
        colorScheme = baseScheme,
        typography = AetherTypography,
        content = content,
    )
}
