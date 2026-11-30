package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Minimalist geometric line illustration for empty states (Swiss utility aesthetic).
 */
@Composable
fun MinimalVideoLineIllustration(
    modifier: Modifier = Modifier,
    size: Dp = 88.dp
) {
    val strokeColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val accentColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)

    Canvas(modifier = modifier.size(size)) {
        val strokeWidth = 2.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        val pad = w * 0.14f
        val frameW = w - pad * 2f
        val frameH = h * 0.60f
        val frameTop = (h - frameH) * 0.45f

        // Outer rounded media frame
        drawRoundRect(
            color = strokeColor,
            topLeft = Offset(pad, frameTop),
            size = Size(frameW, frameH),
            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
            style = Stroke(width = strokeWidth)
        )

        // Subtle top film strip ticks
        val tickY = frameTop + frameH * 0.2f
        drawLine(
            color = strokeColor,
            start = Offset(pad, tickY),
            end = Offset(pad + frameW, tickY),
            strokeWidth = 1.2.dp.toPx()
        )

        // Centered minimal downward arrow in accent yellow
        val cx = w / 2f
        val cy = frameTop + frameH * 0.6f
        val arrowHalfH = frameH * 0.22f
        val arrowWing = frameW * 0.13f

        drawLine(
            color = accentColor,
            start = Offset(cx, cy - arrowHalfH),
            end = Offset(cx, cy + arrowHalfH),
            strokeWidth = 2.2.dp.toPx(),
            cap = StrokeCap.Round
        )

        val chevron = Path().apply {
            moveTo(cx - arrowWing, cy + arrowHalfH - arrowWing)
            lineTo(cx, cy + arrowHalfH)
            lineTo(cx + arrowWing, cy + arrowHalfH - arrowWing)
        }
        drawPath(
            path = chevron,
            color = accentColor,
            style = Stroke(
                width = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
