package com.aether.player.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Crisp geometric luminous folded play-prism "A" emblem matching the adaptive launcher icon.
 */
@Composable
fun AetherLogoMark(
    size: Dp = 26.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        val leftWing = Path().apply {
            moveTo(w * 0.50f, h * 0.08f)
            lineTo(w * 0.10f, h * 0.90f)
            lineTo(w * 0.31f, h * 0.90f)
            lineTo(w * 0.50f, h * 0.45f)
            close()
        }
        val rightWing = Path().apply {
            moveTo(w * 0.50f, h * 0.08f)
            lineTo(w * 0.90f, h * 0.90f)
            lineTo(w * 0.69f, h * 0.90f)
            lineTo(w * 0.50f, h * 0.45f)
            close()
        }
        val playPrism = Path().apply {
            moveTo(w * 0.41f, h * 0.58f)
            lineTo(w * 0.66f, h * 0.72f)
            lineTo(w * 0.41f, h * 0.86f)
            close()
        }

        drawPath(leftWing, Brush.linearGradient(listOf(Color(0xFF22D3EE), Color(0xFF6366F1))))
        drawPath(rightWing, Brush.linearGradient(listOf(Color(0xFF22D3EE), Color(0xFF6366F1), Color(0xFFA855F7))))
        drawPath(playPrism, Brush.linearGradient(listOf(Color.White, Color(0xFFA5F3FC))))
    }
}

@Composable
fun AetherWordmark(
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        AetherLogoMark(size = 24.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Aether",
                style = MaterialTheme.typography.headlineSmall.copy(
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp,
                ),
            )
            Text(
                text = "Player",
                style = MaterialTheme.typography.headlineSmall.copy(
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                ),
            )
        }
    }
}
