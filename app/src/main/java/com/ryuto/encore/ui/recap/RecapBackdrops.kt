package com.ryuto.encore.ui.recap

import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val TAU = (2 * PI).toFloat()
private val Base = Color(0xFF121212)

/** リキャップの背景。style ごとに違う動きをする。animate=false なら止まった 1 コマ（共有カード用）。 */
@Composable
internal fun RecapBackdrop(
    style: BackdropStyle,
    swatch: Swatch,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    grain: Boolean = true,
) {
    val t = if (animate) {
        val transition = rememberInfiniteTransition(label = "backdrop")
        val v by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "backdropT")
        v
    } else {
        0.18f
    }
    Box(modifier.fillMaxSize()) {
        when (style) {
            BackdropStyle.Liquid -> Liquid(swatch, { t })
            BackdropStyle.Rings -> Rings(swatch, { t })
            BackdropStyle.Swirl -> Swirl(swatch, { t })
            BackdropStyle.Aurora -> AuroraBackground(RecapPalette(swatch.colors[1].copy(alpha = 0.5f), swatch.dark.copy(alpha = 0.8f)), animate = animate)
            BackdropStyle.Streaks -> Streaks(swatch, { t })
        }
        if (grain) Grain()
    }
}

@Composable
private fun Liquid(swatch: Swatch, time: () -> Float) {
    Canvas(Modifier.fillMaxSize()) { drawRect(Base) }
    Canvas(Modifier.fillMaxSize().blur(44.dp, BlurredEdgeTreatment.Unbounded)) {
        val a = time() * TAU
        val w = size.width
        val h = size.height
        // 上下の端に寄せた塊。中央は文字のために空けておく
        val blobs = listOf(
            Triple(Offset(w * (0.2f + 0.12f * cos(a)), h * (0.08f + 0.04f * sin(a * 2))), 0.55f, 0),
            Triple(Offset(w * (0.95f + 0.08f * sin(a)), h * (0.18f + 0.05f * cos(a))), 0.38f, 1),
            Triple(Offset(w * (0.75f + 0.1f * cos(a + 1f)), h * (0.92f + 0.04f * sin(a * 2 + 2f))), 0.6f, 2),
            Triple(Offset(w * (0.05f + 0.1f * sin(a + 2f)), h * (0.82f + 0.05f * cos(a))), 0.42f, 3),
        )
        blobs.forEach { (center, scale, shift) ->
            val r = w * scale
            val bands = swatch.colors.dropLast(1)
            bands.indices.forEach { i ->
                val color = bands[(i + shift) % bands.size]
                val k = 1f - i * 0.2f
                val wobble = 1f + 0.12f * sin(a * 2 + i + shift)
                drawOval(
                    color = color,
                    topLeft = Offset(center.x - r * k * 1.3f * wobble, center.y - r * k * 0.55f),
                    size = Size(r * k * 2.6f * wobble, r * k * 1.1f),
                )
            }
        }
    }
    Vignette()
}

@Composable
private fun Rings(swatch: Swatch, time: () -> Float) {
    Canvas(Modifier.fillMaxSize()) { drawRect(Base) }
    Canvas(Modifier.fillMaxSize().blur(14.dp, BlurredEdgeTreatment.Unbounded)) {
        val t = time()
        val bands = swatch.colors.dropLast(1)
        val w = size.width
        listOf(Offset(w / 2f, -size.height * 0.06f) to 1f, Offset(w / 2f, size.height * 1.06f) to -1f).forEach { (origin, dir) ->
            repeat(7) { i ->
                val p = ((i / 7f) + t * 3f) % 1f
                val rx = w * (0.25f + p * 0.9f)
                val ry = rx * 0.42f
                val alpha = (1f - p) * 0.9f
                drawArc(
                    color = bands[i % bands.size].copy(alpha = alpha),
                    startAngle = if (dir > 0) 0f else 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(origin.x - rx, origin.y - ry),
                    size = Size(rx * 2, ry * 2),
                    style = Stroke(width = w * 0.07f * (1f - p * 0.5f), cap = StrokeCap.Round),
                )
            }
        }
    }
    Vignette()
}

@Composable
private fun Swirl(swatch: Swatch, time: () -> Float) {
    Canvas(Modifier.fillMaxSize()) { drawRect(Base) }
    Canvas(Modifier.fillMaxSize().blur(22.dp, BlurredEdgeTreatment.Unbounded)) {
        val t = time()
        val bands = swatch.colors.dropLast(1)
        val center = Offset(size.width * 0.5f, size.height * 0.62f)
        repeat(9) { i ->
            val r = size.width * (0.12f + i * 0.09f)
            rotate(t * 360f * (if (i % 2 == 0) 1f else -1f) + i * 23f, center) {
                drawOval(
                    color = bands[i % bands.size].copy(alpha = 0.85f - i * 0.06f),
                    topLeft = Offset(center.x - r * 1.25f, center.y - r * 0.7f),
                    size = Size(r * 2.5f, r * 1.4f),
                    style = Stroke(width = size.width * 0.055f),
                )
            }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(0f to Base, 0.45f to Base.copy(alpha = 0.6f), 0.7f to Color.Transparent))
    }
}

@Composable
private fun Streaks(swatch: Swatch, time: () -> Float) {
    val streaks = remember { List(22) { Random(it * 7919).let { r -> Triple(r.nextFloat() * TAU, r.nextFloat(), 0.6f + r.nextFloat()) } } }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.radialGradient(listOf(swatch.dark, Base), center, size.maxDimension * 0.7f))
        val t = time()
        val maxR = size.maxDimension * 0.75f
        val bands = swatch.colors.dropLast(1)
        streaks.forEachIndexed { i, (angle, phase, speed) ->
            val p = (phase + t * 6f * speed) % 1f
            val dir = Offset(cos(angle), sin(angle))
            val head = center + dir * (maxR * p)
            val tail = center + dir * (maxR * (p - 0.18f * p).coerceAtLeast(0f) * 0.75f)
            val color = bands[i % bands.size]
            drawLine(
                brush = Brush.linearGradient(listOf(Color.Transparent, color.copy(alpha = 0.95f), Color.White), tail, head),
                start = tail,
                end = head,
                strokeWidth = 3.dp.toPx() + 9.dp.toPx() * p,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun Vignette() {
    Canvas(Modifier.fillMaxSize()) { drawVignette() }
}

private fun DrawScope.drawVignette() {
    drawRect(
        Brush.radialGradient(
            listOf(Base.copy(alpha = 0.7f), Base.copy(alpha = 0.35f), Color.Transparent),
            center,
            size.maxDimension * 0.5f,
        ),
    )
}

@Composable
private fun Grain() {
    val brush = remember {
        val n = 160
        val rnd = Random(42)
        val pixels = IntArray(n * n) {
            val v = rnd.nextInt(256)
            val a = rnd.nextInt(60)
            (a shl 24) or (v shl 16) or (v shl 8) or v
        }
        val bitmap = Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888)
        ShaderBrush(ImageShader(bitmap.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
    Canvas(Modifier.fillMaxSize()) { drawRect(brush, alpha = 0.5f) }
}
