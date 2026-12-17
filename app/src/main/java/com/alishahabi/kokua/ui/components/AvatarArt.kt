package com.alishahabi.kokua.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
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

/**
 * Original Kōkua companion avatars, drawn with Compose Canvas so they stay crisp at any size
 * (profile preview, chat header, tiny bubble avatar). All original, drawn with Compose Canvas.
 */
@Composable
fun KokuaAvatarArt(style: String, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val s = size.minDimension
        val ox = (size.width - s) / 2f
        val oy = (size.height - s) / 2f
        when (style) {
            "manu" -> drawManu(s, ox, oy)
            "pua" -> drawPua(s, ox, oy)
            "nalu" -> drawNalu(s, ox, oy)
            "sun" -> drawSun(s, ox, oy)
        }
    }
}

private fun DrawScope.drawManu(s: Float, ox: Float, oy: Float) {
    fun o(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
    fun z(w: Float, h: Float) = Size(w * s, h * s)
    // tail feathers peeking out on the left
    rotate(-26f, pivot = o(0.34f, 0.68f)) {
        drawOval(Color(0xFF1F8F5F), topLeft = o(0.10f, 0.60f), size = z(0.32f, 0.12f))
    }
    // feet
    drawLine(Color(0xFFF59E0B), o(0.42f, 0.80f), o(0.42f, 0.89f), strokeWidth = 0.036f * s, cap = StrokeCap.Round)
    drawLine(Color(0xFFF59E0B), o(0.58f, 0.80f), o(0.58f, 0.89f), strokeWidth = 0.036f * s, cap = StrokeCap.Round)
    // little crest feathers
    drawLine(Color(0xFFE5484D), o(0.45f, 0.25f), o(0.40f, 0.14f), strokeWidth = 0.042f * s, cap = StrokeCap.Round)
    drawLine(Color(0xFFF59E0B), o(0.51f, 0.23f), o(0.51f, 0.11f), strokeWidth = 0.042f * s, cap = StrokeCap.Round)
    drawLine(Color(0xFFE5484D), o(0.57f, 0.25f), o(0.62f, 0.14f), strokeWidth = 0.042f * s, cap = StrokeCap.Round)
    // body (plump egg shape)
    drawOval(Color(0xFF34B877), topLeft = o(0.26f, 0.22f), size = z(0.48f, 0.62f))
    // belly
    drawOval(Color(0xFFFFF1D6), topLeft = o(0.40f, 0.47f), size = z(0.31f, 0.35f))
    // wing
    rotate(-18f, pivot = o(0.38f, 0.56f)) {
        drawOval(Color(0xFF229265), topLeft = o(0.25f, 0.47f), size = z(0.24f, 0.20f))
    }
    // blue scarf (a nod to the Muse character's scarf, original design)
    rotate(8f, pivot = o(0.50f, 0.60f)) {
        drawRoundRect(
            color = Color(0xFF2E7DFF),
            topLeft = o(0.265f, 0.552f),
            size = z(0.47f, 0.09f),
            cornerRadius = CornerRadius(0.045f * s, 0.045f * s),
        )
        drawRoundRect(
            color = Color(0xFF5CA0FF),
            topLeft = o(0.30f, 0.585f),
            size = z(0.40f, 0.022f),
            cornerRadius = CornerRadius(0.02f * s, 0.02f * s),
        )
    }
    rotate(18f, pivot = o(0.66f, 0.62f)) {
        drawRoundRect(
            color = Color(0xFF1E63D6),
            topLeft = o(0.63f, 0.60f),
            size = z(0.09f, 0.21f),
            cornerRadius = CornerRadius(0.04f * s, 0.04f * s),
        )
    }
    // beak
    val beak = Path().apply {
        moveTo(ox + 0.68f * s, oy + 0.385f * s)
        lineTo(ox + 0.83f * s, oy + 0.43f * s)
        lineTo(ox + 0.68f * s, oy + 0.475f * s)
        close()
    }
    drawPath(beak, Color(0xFFF59E0B))
    // eye
    drawCircle(Color.White, radius = 0.045f * s, center = o(0.585f, 0.385f))
    drawCircle(Color(0xFF1B1D21), radius = 0.026f * s, center = o(0.593f, 0.388f))
    drawCircle(Color.White, radius = 0.009f * s, center = o(0.602f, 0.378f))
    // cheek blush
    drawCircle(Color(0x66FF8A65), radius = 0.036f * s, center = o(0.55f, 0.475f))
}

private fun DrawScope.drawPua(s: Float, ox: Float, oy: Float) {
    fun o(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
    fun z(w: Float, h: Float) = Size(w * s, h * s)
    val center = o(0.5f, 0.5f)
    // leaf behind the flower
    rotate(-38f, pivot = o(0.36f, 0.68f)) {
        drawOval(Color(0xFF2E9E6B), topLeft = o(0.10f, 0.64f), size = z(0.40f, 0.12f))
    }
    rotate(205f, pivot = o(0.58f, 0.62f)) {
        drawOval(Color(0xFF3BB37E), topLeft = o(0.48f, 0.58f), size = z(0.32f, 0.10f))
    }
    // five petals
    val petalColors = listOf(
        Color(0xFFE85D9A), Color(0xFFF06AA6), Color(0xFFDB4F8F), Color(0xFFF06AA6), Color(0xFFE85D9A),
    )
    for (i in 0 until 5) {
        rotate(i * 72f, pivot = center) {
            drawOval(petalColors[i], topLeft = o(0.405f, 0.12f), size = z(0.19f, 0.36f))
            drawOval(Color(0x55FFD1E6), topLeft = o(0.462f, 0.20f), size = z(0.05f, 0.16f))
        }
    }
    // center
    drawCircle(Color(0xFFFFD166), radius = 0.078f * s, center = center)
    drawCircle(Color(0xFFF59E0B), radius = 0.036f * s, center = center)
    drawCircle(Color(0xFFB45309), radius = 0.016f * s, center = Offset(center.x + 0.028f * s, center.y - 0.026f * s))
    drawCircle(Color(0xFFB45309), radius = 0.014f * s, center = Offset(center.x - 0.030f * s, center.y - 0.018f * s))
}

private fun DrawScope.drawNalu(s: Float, ox: Float, oy: Float) {
    fun o(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
    // curling wave body
    val wave = Path().apply {
        moveTo(ox + 0.08f * s, oy + 0.68f * s)
        cubicTo(ox + 0.20f * s, oy + 0.60f * s, ox + 0.24f * s, oy + 0.42f * s, ox + 0.40f * s, oy + 0.32f * s)
        cubicTo(ox + 0.56f * s, oy + 0.22f * s, ox + 0.76f * s, oy + 0.28f * s, ox + 0.82f * s, oy + 0.46f * s)
        cubicTo(ox + 0.71f * s, oy + 0.40f * s, ox + 0.60f * s, oy + 0.43f * s, ox + 0.59f * s, oy + 0.53f * s)
        cubicTo(ox + 0.74f * s, oy + 0.52f * s, ox + 0.88f * s, oy + 0.60f * s, ox + 0.92f * s, oy + 0.78f * s)
        lineTo(ox + 0.08f * s, oy + 0.80f * s)
        close()
    }
    drawPath(wave, Color(0xFF3B82F6))
    // foam along the top curl
    val foam = Path().apply {
        moveTo(ox + 0.35f * s, oy + 0.41f * s)
        cubicTo(ox + 0.46f * s, oy + 0.27f * s, ox + 0.62f * s, oy + 0.24f * s, ox + 0.77f * s, oy + 0.37f * s)
    }
    drawPath(foam, Color.White, style = Stroke(width = 0.04f * s, cap = StrokeCap.Round))
    drawCircle(Color.White, radius = 0.055f * s, center = o(0.58f, 0.31f))
    drawCircle(Color.White, radius = 0.038f * s, center = o(0.67f, 0.35f))
    drawCircle(Color.White, radius = 0.028f * s, center = o(0.50f, 0.34f))
    drawCircle(Color.White, radius = 0.05f * s, center = o(0.75f, 0.44f))
    // darker front water
    val front = Path().apply {
        moveTo(ox + 0.06f * s, oy + 0.68f * s)
        cubicTo(ox + 0.24f * s, oy + 0.62f * s, ox + 0.42f * s, oy + 0.66f * s, ox + 0.56f * s, oy + 0.71f * s)
        cubicTo(ox + 0.70f * s, oy + 0.76f * s, ox + 0.84f * s, oy + 0.71f * s, ox + 0.94f * s, oy + 0.67f * s)
        lineTo(ox + 0.94f * s, oy + 0.84f * s)
        lineTo(ox + 0.06f * s, oy + 0.84f * s)
        close()
    }
    drawPath(front, Color(0xFF2563EB))
    drawCircle(Color.White, radius = 0.026f * s, center = o(0.30f, 0.72f))
    drawCircle(Color.White, radius = 0.018f * s, center = o(0.67f, 0.75f))
}

private fun DrawScope.drawSun(s: Float, ox: Float, oy: Float) {
    fun o(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
    val center = o(0.5f, 0.5f)
    // rays
    for (i in 0 until 12) {
        rotate(i * 30f, pivot = center) {
            drawLine(
                color = Color(0xFFF59E0B),
                start = o(0.5f, 0.16f),
                end = o(0.5f, 0.25f),
                strokeWidth = 0.055f * s,
                cap = StrokeCap.Round,
            )
        }
    }
    // sun disc
    drawCircle(Color(0xFFFBBF24), radius = 0.245f * s, center = center)
    drawCircle(Color(0xFFFCD34D), radius = 0.17f * s, center = Offset(center.x, center.y - 0.02f * s))
    // smiling face
    val ink = Color(0xFF92400E)
    drawCircle(ink, radius = 0.022f * s, center = o(0.44f, 0.48f))
    drawCircle(ink, radius = 0.022f * s, center = o(0.56f, 0.48f))
    drawArc(
        color = ink,
        startAngle = 20f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = o(0.41f, 0.46f),
        size = Size(0.18f * s, 0.15f * s),
        style = Stroke(width = 0.026f * s, cap = StrokeCap.Round),
    )
    drawCircle(Color(0x66FF8A65), radius = 0.03f * s, center = o(0.36f, 0.56f))
    drawCircle(Color(0x66FF8A65), radius = 0.03f * s, center = o(0.64f, 0.56f))
}
