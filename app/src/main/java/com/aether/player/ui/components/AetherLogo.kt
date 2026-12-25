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
import com.aether.player.ui.theme.AuroraCyan
import com.aether.player.ui.theme.LuminousEmerald
import com.aether.player.ui.theme.NebulaViolet

/**
 * Quantum Obsidian glowing 3D Play Prism inside an orbital neural ring,
 * matching the adaptive launcher icon branding (v2.9.0).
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
        val ringBrush = Brush.linearGradient(listOf(AuroraCyan, NebulaViolet))
        drawOval(
            brush = ringBrush,
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            style = Stroke(width = w * 0.075f, cap = StrokeCap.Round),
        )
        val prism = Path().apply {
            moveTo(w * 0.36f, h * 0.25f)
            lineTo(w * 0.74f, h * 0.50f)
            lineTo(w * 0.36f, h * 0.75f)
            close()
        }
        drawPath(prism, Brush.linearGradient(listOf(AuroraCyan, Color(0xFF3B82F6), NebulaViolet)))
        drawLine(
            color = Color.White.copy(alpha = 0.85f),
            start = Offset(w * 0.26f, h * 0.50f),
            end = Offset(w * 0.54f, h * 0.50f),
            strokeWidth = w * 0.06f,
            cap = StrokeCap.Round,
        )
        drawCircle(AuroraCyan, radius = w * 0.055f, center = Offset(w * 0.22f, h * 0.22f))
        drawCircle(NebulaViolet, radius = w * 0.050f, center = Offset(w * 0.78f, h * 0.22f))
        drawCircle(LuminousEmerald, radius = w * 0.045f, center = Offset(w * 0.14f, h * 0.50f))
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
