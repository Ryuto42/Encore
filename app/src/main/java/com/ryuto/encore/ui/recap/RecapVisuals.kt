package com.ryuto.encore.ui.recap

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.ryuto.encore.ui.components.seedColors
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

internal data class RecapPalette(val primary: Color, val secondary: Color) {
    companion object {
        fun seed(seed: String): RecapPalette = seedColors(seed).let { (a, b) -> RecapPalette(a, b) }
        val Spotify = RecapPalette(EncoreColors.Green, Color(0xFF0D3B22))
        val Navy = RecapPalette(Color(0xFF1ED760), Color(0xFF1E3264))
        val Gold = RecapPalette(Color(0xFFF59B23), Color(0xFF6B2E0A))
    }
}

private val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

@Composable
internal fun AuroraBackground(palette: RecapPalette, modifier: Modifier = Modifier, animate: Boolean = true) {
    val primary by animateColorAsState(palette.primary, tween(900), label = "auroraPrimary")
    val secondary by animateColorAsState(palette.secondary, tween(900), label = "auroraSecondary")
    val phase = if (animate) {
        val transition = rememberInfiniteTransition(label = "aurora")
        transition.animateFloat(0f, 1f, infiniteRepeatable(tween(16_000, easing = LinearEasing)), label = "auroraPhase").value
    } else {
        0.15f
    }
    Canvas(modifier.fillMaxSize()) {
        drawRect(EncoreColors.Background)
        val a = phase * 2f * PI.toFloat()
        val r = size.maxDimension
        val p1 = Offset(size.width * (0.3f + 0.25f * cos(a)), size.height * (0.22f + 0.12f * sin(a)))
        val p2 = Offset(size.width * (0.75f + 0.2f * cos(a + PI.toFloat())), size.height * (0.72f + 0.1f * sin(a * 2f)))
        val p3 = Offset(size.width * (0.5f + 0.35f * sin(a)), size.height * (0.5f + 0.2f * cos(a)))
        drawRect(Brush.radialGradient(listOf(secondary.copy(alpha = 0.95f), Color.Transparent), p2, r * 0.75f))
        drawRect(Brush.radialGradient(listOf(primary.copy(alpha = 0.85f), Color.Transparent), p1, r * 0.6f))
        drawRect(Brush.radialGradient(listOf(primary.copy(alpha = 0.3f), Color.Transparent), p3, r * 0.4f))
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.15f), Color.Transparent, Color.Black.copy(alpha = 0.55f))))
    }
}

@Composable
internal fun Modifier.enter(order: Int, fromScale: Float = 0.86f, baseDelay: Long = 0L): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(baseDelay + 140L + order * 110L)
        progress.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow))
    }
    return graphicsLayer {
        val v = progress.value
        alpha = v.coerceIn(0f, 1f)
        val s = fromScale + (1f - fromScale) * v
        scaleX = s
        scaleY = s
        translationY = (1f - v) * 28.dp.toPx()
    }
}

@Composable
internal fun countUp(target: Long, delayMillis: Long = 350, durationMillis: Int = 1600): Long {
    val progress = remember(target) { Animatable(0f) }
    LaunchedEffect(target) {
        delay(delayMillis)
        progress.animateTo(1f, tween(durationMillis, easing = EaseOutExpo))
    }
    return (target * progress.value.toDouble()).roundToLong()
}

@Composable
internal fun growth(delayMillis: Long): Float {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMillis)
        progress.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessVeryLow))
    }
    return progress.value
}

@Composable
internal fun StaggeredText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    delayMillis: Long = 0L,
    perChar: Int = 38,
    textAlign: TextAlign = TextAlign.Center,
) {
    val progress = remember(text) { Animatable(0f) }
    LaunchedEffect(text) {
        delay(delayMillis)
        progress.animateTo(text.length.toFloat() + 4f, tween(perChar * (text.length + 4), easing = LinearEasing))
    }
    val annotated = buildAnnotatedString {
        text.forEachIndexed { i, c ->
            val a = ((progress.value - i) / 4f).coerceIn(0f, 1f)
            withStyle(SpanStyle(color = color.copy(alpha = color.alpha * a))) { append(c) }
        }
    }
    Text(annotated, style = style, textAlign = textAlign, modifier = modifier)
}

internal fun Modifier.sideways(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(Constraints(maxWidth = constraints.maxHeight, maxHeight = constraints.maxWidth))
    layout(p.height, p.width) {
        p.placeWithLayer(-(p.width - p.height) / 2, (p.width - p.height) / 2) { rotationZ = 90f }
    }
}

@Composable
internal fun punch(key: Any, amount: Float = 0.22f): Float {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(key) {
        scale.snapTo(1f + amount)
        scale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow))
    }
    return scale.value
}
