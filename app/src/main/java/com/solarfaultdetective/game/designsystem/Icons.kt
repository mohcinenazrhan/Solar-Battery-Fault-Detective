package com.solarfaultdetective.game.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

enum class IconKind { Back, Pause, Notebook, List, Lock, Check, Info, Sun, Battery, Bolt, Close, Chevron, Arrow, Settings, Help }

/** Small crisp vector icons drawn natively (24-unit grid) so no icon dependency is needed. Decorative: callers describe the action. */
@Composable
fun SolarIcon(kind: IconKind, tint: Color, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { draw(kind, tint) }
}

private fun DrawScope.draw(kind: IconKind, tint: Color) {
    val u = size.width / 24f
    fun o(x: Float, y: Float) = Offset(x * u, y * u)
    val stroke = Stroke(width = 2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(tint, o(x1, y1), o(x2, y2), strokeWidth = 2f * u, cap = StrokeCap.Round)
    fun poly(vararg p: Float, fill: Boolean = false) {
        val path = Path().apply {
            moveTo(p[0] * u, p[1] * u)
            for (i in 2 until p.size step 2) lineTo(p[i] * u, p[i + 1] * u)
            if (fill) close()
        }
        drawPath(path, tint, style = if (fill) Fill else stroke)
    }
    when (kind) {
        IconKind.Back -> poly(15f, 5f, 8f, 12f, 15f, 19f)
        IconKind.Chevron -> poly(9f, 5f, 16f, 12f, 9f, 19f)
        IconKind.Arrow -> { line(4f, 12f, 19f, 12f); poly(13f, 6f, 19f, 12f, 13f, 18f) }
        IconKind.Pause -> {
            drawRoundRect(tint, o(6f, 5f), Size(4f * u, 14f * u), CornerRadius(1.2f * u))
            drawRoundRect(tint, o(14f, 5f), Size(4f * u, 14f * u), CornerRadius(1.2f * u))
        }
        IconKind.Notebook -> {
            drawRoundRect(tint, o(5f, 3f), Size(14f * u, 18f * u), CornerRadius(2.5f * u), style = stroke)
            line(9f, 3f, 9f, 21f); line(12.5f, 8f, 16f, 8f); line(12.5f, 12f, 16f, 12f)
        }
        IconKind.List -> {
            for (y in listOf(6f, 12f, 18f)) {
                drawCircle(tint, 1.4f * u, o(5f, y)); line(9f, y, 20f, y)
            }
        }
        IconKind.Lock -> {
            drawRoundRect(tint, o(5.5f, 11f), Size(13f * u, 9.5f * u), CornerRadius(2.4f * u), style = stroke)
            drawArc(tint, 180f, 180f, false, o(8.5f, 4.5f), Size(7f * u, 7f * u), style = stroke)
            line(8.5f, 8f, 8.5f, 11f); line(15.5f, 8f, 15.5f, 11f)
        }
        IconKind.Check -> poly(5f, 12.5f, 10f, 17.5f, 19f, 7f)
        IconKind.Close -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        IconKind.Info -> {
            drawCircle(tint, 9f * u, o(12f, 12f), style = stroke)
            line(12f, 11f, 12f, 16.5f); drawCircle(tint, 1.3f * u, o(12f, 7.8f))
        }
        IconKind.Sun -> {
            drawCircle(tint, 4.2f * u, o(12f, 12f))
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                val c = cos(a).toFloat(); val s = sin(a).toFloat()
                line(12f + c * 7.3f, 12f + s * 7.3f, 12f + c * 9.8f, 12f + s * 9.8f)
            }
        }
        IconKind.Battery -> {
            drawRoundRect(tint, o(3.5f, 7f), Size(15f * u, 10f * u), CornerRadius(2.2f * u), style = stroke)
            drawRoundRect(tint, o(19.5f, 10f), Size(2f * u, 4f * u), CornerRadius(0.8f * u))
            drawRoundRect(tint, o(6f, 9.5f), Size(4.5f * u, 5f * u), CornerRadius(0.8f * u))
        }
        IconKind.Settings -> {
            // Gear: hub ring plus eight teeth.
            drawCircle(tint, 3.2f * u, o(12f, 12f), style = stroke)
            drawCircle(tint, 6.6f * u, o(12f, 12f), style = stroke)
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                val c = cos(a).toFloat(); val s = sin(a).toFloat()
                line(12f + c * 7.4f, 12f + s * 7.4f, 12f + c * 10f, 12f + s * 10f)
            }
        }
        IconKind.Help -> {
            drawCircle(tint, 9.5f * u, o(12f, 12f), style = stroke)
            val hook = Path().apply {
                moveTo(9.3f * u, 9.4f * u)
                cubicTo(9.3f * u, 5.6f * u, 14.7f * u, 5.6f * u, 14.7f * u, 9.2f * u)
                cubicTo(14.7f * u, 11.4f * u, 12f * u, 11.6f * u, 12f * u, 13.9f * u)
            }
            drawPath(hook, tint, style = stroke)
            drawCircle(tint, 1.2f * u, o(12f, 17.2f))
        }
        IconKind.Bolt -> poly(13.5f, 2f, 5f, 13.5f, 11f, 13.5f, 10f, 22f, 19f, 10f, 13f, 10f, fill = true)
    }
}
