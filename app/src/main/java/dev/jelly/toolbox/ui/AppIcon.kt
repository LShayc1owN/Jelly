package dev.jelly.toolbox.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas

private val backgrounds = listOf(Color(0xFF8792A6), Color(0xFFFA294B), Color(0xFFFF749D), Color(0xFF1AC867))

@Composable
internal fun AppIcon(index: Int, modifier: Modifier) {
    Canvas(modifier) {
        val color = backgrounds[index]
        val white = Color.White
        drawRoundRect(color, cornerRadius = CornerRadius(size.width * .29f))
        scale(size.width / 40f, pivot = Offset.Zero) {
            when (index) {
                0 -> {
                    repeat(8) {
                        rotate(it * 45f, Offset(20f, 20f)) {
                            drawRoundRect(white, Offset(17f, 6f), Size(6f, 9f), CornerRadius(1.5f))
                        }
                    }
                    drawCircle(white, 11f, Offset(20f, 20f))
                    drawCircle(color, 5.5f, Offset(20f, 20f))
                }
                1 -> drawContext.canvas.nativeCanvas.drawText(
                    "小红书", 20f, 24.3f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 11.6f
                        this.color = android.graphics.Color.WHITE
                        textAlign = Paint.Align.CENTER
                        typeface = Typeface.DEFAULT_BOLD
                    },
                )
                2 -> {
                    drawRoundRect(white, Offset(7f, 12f), Size(26f, 19f), CornerRadius(4f), style = Stroke(2.8f))
                    for (sign in listOf(-1, 1)) {
                        val x = 20f + sign * 5.5f
                        drawLine(white, Offset(x, 7f), Offset(20f + sign, 11.5f), 2.8f, StrokeCap.Round)
                        drawLine(white, Offset(x, 20f), Offset(x, 23f), 3.1f, StrokeCap.Round)
                    }
                }
                3 -> {
                    bubble(16f, 17f, 11f, color, -1)
                    bubble(25.5f, 24f, 9.5f, color, 1)
                }
            }
        }
    }
}

private fun DrawScope.bubble(x: Float, y: Float, r: Float, color: Color, sign: Int) {
    val rect = Offset(x - r, y - r * .82f)
    val extent = Size(r * 2, r * 1.64f)
    drawOval(color, rect, extent, style = Stroke(2f))
    drawOval(Color.White, rect, extent)
    drawPath(Path().apply {
        moveTo(x, y)
        lineTo(x + r * sign * .64f, y + r * .96f)
        lineTo(x + r * sign * .43f, y)
        close()
    }, Color.White)
    for (offset in listOf(-.33f, .33f)) {
        drawCircle(color, r * .115f, Offset(x + offset * r, y - r * .15f))
    }
}
