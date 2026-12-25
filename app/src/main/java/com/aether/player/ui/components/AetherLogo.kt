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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Symmetrical Cinema Play Triangle nested inside a broken orbital soundwave ring,
 * matching the flagship adaptive launcher icon.
 */
@Composable
fun AetherLogoMark(
    size: Dp = 26.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val pad = w * 0.08f
        val ringBrush = Brush.linearGradient(
            listOf(Color(0xFF06B6D4), Color(0xFF38BDF8), Color(0xFF7C3AED)),
        )
        val stroke = Stroke(width = w * 0.105f, cap = StrokeCap.Round)

        drawArc(
            brush = ringBrush,
            startAngle = -140f,
            sweepAngle = 210f,
            useCenter = false,
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            style = stroke,
        )
        drawArc(
            brush = ringBrush,
            startAngle = 92f,
            sweepAngle = 96f,
            useCenter = false,
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            style = stroke,
        )
        val play = Path().apply {
            moveTo(w * 0.40f, h * 0.30f)
            lineTo(w * 0.72f, h * 0.50f)
            lineTo(w * 0.40f, h * 0.70f)
            close()
        }
        drawPath(play, Brush.linearGradient(listOf(Color(0xFFE0F2FE), Color(0xFF38BDF8), Color(0xFF7C3AED))))
    }
}

@Composable
fun AetherWordmark(
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AetherLogoMark(size = 24.dp)
        Text(
            text = "Aether",
            style = MaterialTheme.typography.headlineSmall.copy(
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 19.sp,
                letterSpacing = (-0.3).sp,
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}
