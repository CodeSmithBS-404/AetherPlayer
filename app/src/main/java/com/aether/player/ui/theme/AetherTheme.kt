package com.aether.player.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aether.player.R
import com.aether.player.core.model.AppThemeMode
import com.aether.player.core.model.OledAccent

// Default palette aliases kept for backward compatibility (player overlays always stay OLED dark)
val OledBlack = Color(0xFF000000)
val OledSurface = Color(0xFF0D1017)
val OledSurfaceContainer = Color(0xFF151A26)
val OledSurfaceHigh = Color(0xFF1E2536)
val OledBorder = Color(0x0FFFFFFF)
val AetherCyan = Color(0xFF22D3EE)
val TextPrimary = Color(0xFFF3F6FA)
val TextSecondary = Color(0xFF94A3B8)

// Offline bundled Google Sans Code Font Family (zero network dependency)
val GoogleSansCodeFontFamily = FontFamily(
    Font(R.font.google_sans_code_regular, FontWeight.Normal),
    Font(R.font.google_sans_code_medium, FontWeight.Medium),
    Font(R.font.google_sans_code_semibold, FontWeight.SemiBold),
    Font(R.font.google_sans_code_semibold, FontWeight.Bold),
)

private fun buildTypography(onBg: Color, onMuted: Color): Typography = Typography(
    headlineSmall = TextStyle(
        fontFamily = GoogleSansCodeFontFamily,
        fontSize = 21.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
        color = onBg,
    ),
    titleLarge = TextStyle(
        fontFamily = GoogleSansCodeFontFamily,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
        color = onBg,
    ),
    titleMedium = TextStyle(
        fontFamily = GoogleSansCodeFontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        color = onBg,
    ),
    bodyMedium = TextStyle(
        fontFamily = GoogleSansCodeFontFamily,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        color = onMuted,
    ),
    labelMedium = TextStyle(
        fontFamily = GoogleSansCodeFontFamily,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        letterSpacing = 0.1.sp,
        color = onBg,
    ),
    labelSmall = TextStyle(
        fontFamily = GoogleSansCodeFontFamily,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        letterSpacing = 0.2.sp,
        color = onBg,
    ),
)

@Composable
fun isEffectiveLightTheme(themeMode: AppThemeMode): Boolean = when (themeMode) {
    AppThemeMode.CLEAN_LIGHT -> true
    AppThemeMode.FOLLOW_SYSTEM -> !isSystemInDarkTheme()
    else -> false
}

@Composable
fun AetherTheme(
    accent: OledAccent = OledAccent.CYAN,
    themeMode: AppThemeMode = AppThemeMode.OLED_BLACK,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val isLight = isEffectiveLightTheme(themeMode)
    val primary = Color(accent.hex)

    val colorScheme = if (isLight) {
        val bg = Color(0xFFF6F8FC)
        val surf = Color(0xFFFFFFFF)
        val surfContainer = Color(0xFFECF0F6)
        val surfHigh = Color(0xFFE0E6F0)
        val border = Color(0x1A0F172A)
        val onBg = Color(0xFF0B1220)
        val onMuted = Color(0xFF475569)

        if (accent == OledAccent.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dynamicLightColorScheme(context).copy(
                background = bg,
                surface = surf,
                surfaceContainerLowest = bg,
                surfaceContainerLow = surf,
                surfaceContainer = surfContainer,
                surfaceContainerHigh = surfHigh,
                outlineVariant = border,
            )
        } else {
            lightColorScheme(
                primary = primary,
                onPrimary = Color(0xFF040A10),
                primaryContainer = primary.copy(alpha = 0.18f),
                onPrimaryContainer = onBg,
                secondary = primary.copy(alpha = 0.85f),
                background = bg,
                onBackground = onBg,
                surface = bg,
                onSurface = onBg,
                surfaceVariant = surfContainer,
                onSurfaceVariant = onMuted,
                surfaceContainerLowest = bg,
                surfaceContainerLow = surf,
                surfaceContainer = surfContainer,
                surfaceContainerHigh = surfHigh,
                surfaceContainerHighest = Color(0xFFD5DCE8),
                outline = Color(0x330F172A),
                outlineVariant = border,
            )
        }
    } else {
        val (bg, surf, surfContainer, surfHigh, border) = when (themeMode) {
            AppThemeMode.OBSIDIAN_DARK -> listOf(
                Color(0xFF0B0F1A),
                Color(0xFF101624),
                Color(0xFF172033),
                Color(0xFF202B42),
                Color(0x14FFFFFF),
            )
            AppThemeMode.GRAPHITE_DARK -> listOf(
                Color(0xFF14171F),
                Color(0xFF1A1E28),
                Color(0xFF222734),
                Color(0xFF2B3142),
                Color(0x16FFFFFF),
            )
            else -> listOf(OledBlack, OledSurface, OledSurfaceContainer, OledSurfaceHigh, OledBorder)
        }

        if (accent == OledAccent.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dynamicDarkColorScheme(context).copy(
                background = bg,
                surface = bg,
                surfaceContainerLowest = bg,
                surfaceContainerLow = surf,
                surfaceContainer = surfContainer,
                surfaceContainerHigh = surfHigh,
                outlineVariant = border,
            )
        } else {
            darkColorScheme(
                primary = primary,
                onPrimary = Color(0xFF040A10),
                primaryContainer = primary.copy(alpha = 0.18f),
                onPrimaryContainer = Color.White,
                secondary = primary.copy(alpha = 0.78f),
                background = bg,
                onBackground = TextPrimary,
                surface = bg,
                onSurface = TextPrimary,
                surfaceVariant = surfContainer,
                onSurfaceVariant = TextSecondary,
                surfaceContainerLowest = bg,
                surfaceContainerLow = surf,
                surfaceContainer = surfContainer,
                surfaceContainerHigh = surfHigh,
                surfaceContainerHighest = Color(0xFF252E42),
                outline = Color(0x26FFFFFF),
                outlineVariant = border,
            )
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = buildTypography(colorScheme.onBackground, colorScheme.onSurfaceVariant),
        content = content,
    )
}
