package com.ryuto.encore.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * ガラス部品が屈折・ぼかしの元にする背景。
 * null のとき（背景の記録がない場所）は、半透明の塗り＋縁のハイライト＋影だけの見た目になる。
 * 記録範囲（glassBackdropSource を付けた要素）の内側にあるガラスに、その記録を渡してはいけない（自分自身を描く循環になる）。
 */
val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

// 屈折シェーダー（AGSL）は API 33 から
private val SupportsRefraction = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** cubic-bezier(0.33, 1.12, 0.35, 1)：少し行き過ぎて戻るバネ */
private val LiquidEasing = CubicBezierEasing(0.33f, 1.12f, 0.35f, 1f)
private const val LIQUID_MS = 440

@Immutable
data class GlassStyle(
    val blur: Dp,
    val fallbackBlur: Dp,
    val refractionHeight: Dp,
    val refractionAmount: Dp,
    val saturation: Float,
    val tint: Color,
    /** 屈折が使えない（API 32 以下・背景の記録なし）ときに足す塗り */
    val fallbackTint: Color,
    val highlightAlpha: Float,
    val shadowAlpha: Float,
    val shadowRadius: Dp = 20.dp,
    val shadowOffsetY: Dp = 6.dp,
) {
    companion object {
        val Bar = GlassStyle(
            blur = 2.dp,
            fallbackBlur = 14.dp,
            refractionHeight = 22.dp,
            refractionAmount = 26.dp,
            saturation = 1.3f,
            tint = Color.White.copy(alpha = 0.035f),
            fallbackTint = Color(0xFF1C1C1C).copy(alpha = 0.6f),
            highlightAlpha = 0.6f,
            shadowAlpha = 0.55f,
            shadowRadius = 22.dp,
            shadowOffsetY = 2.dp,
        )

        val Control = GlassStyle(
            blur = 3.dp,
            fallbackBlur = 12.dp,
            refractionHeight = 12.dp,
            refractionAmount = 20.dp,
            saturation = 1.65f,
            tint = Color.White.copy(alpha = 0.06f),
            fallbackTint = Color(0xFF2A2A2A).copy(alpha = 0.6f),
            highlightAlpha = 0.7f,
            shadowAlpha = 0.28f,
        )

        val Capsule = GlassStyle(
            blur = 4.dp,
            fallbackBlur = 8.dp,
            refractionHeight = 10.dp,
            refractionAmount = 14.dp,
            saturation = 1.8f,
            tint = Color.White.copy(alpha = 0.1f),
            fallbackTint = Color.White.copy(alpha = 0.04f),
            highlightAlpha = 0.9f,
            shadowAlpha = 0.18f,
        )
    }
}

/** 背景の記録先。onDraw で下地を塗るので、透明な部分もアプリの背景色で屈折する。 */
@Composable
fun rememberGlassBackdrop(background: Color = EncoreColors.Background): LayerBackdrop {
    val onDraw: ContentDrawScope.() -> Unit = remember(background) {
        {
            drawRect(background)
            drawContent()
        }
    }
    return rememberLayerBackdrop(onDraw = onDraw)
}

/** この要素の描画内容をガラス部品の背景として記録する。ガラス部品はこの要素の外（兄弟や親の上）に置く。 */
fun Modifier.glassBackdropSource(backdrop: LayerBackdrop): Modifier = layerBackdrop(backdrop)

@Composable
fun ProvideGlassBackdrop(backdrop: Backdrop?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop, content = content)
}

fun Modifier.liquidGlass(
    shape: Shape,
    backdrop: Backdrop?,
    style: GlassStyle = GlassStyle.Control,
    tint: Color = Color.Unspecified,
    pressProgress: () -> Float = { 0f },
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier {
    val refracts = backdrop != null && SupportsRefraction
    return drawBackdrop(
        backdrop = backdrop ?: emptyBackdrop(),
        shape = { shape },
        effects = {
            if (backdrop != null) {
                colorControls(brightness = -0.02f, saturation = style.saturation)
                if (SupportsRefraction) {
                    blur(style.blur.toPx())
                    if (shape is CornerBasedShape) {
                        lens(
                            refractionHeight = minOf(style.refractionHeight.toPx(), size.minDimension / 2f),
                            refractionAmount = style.refractionAmount.toPx(),
                            chromaticAberration = true,
                        )
                    }
                } else {
                    blur(style.fallbackBlur.toPx())
                }
            }
        },
        highlight = {
            val p = pressProgress().coerceIn(0f, 1f)
            Highlight(
                width = 0.8.dp,
                alpha = ((if (SupportsRefraction) style.highlightAlpha else style.highlightAlpha * 0.5f) + 0.3f * p).coerceAtMost(1f),
                style = HighlightStyle.Default(angle = 55f),
            )
        },
        shadow = {
            if (style.shadowAlpha <= 0f) null
            else Shadow(radius = style.shadowRadius, offset = DpOffset(0.dp, style.shadowOffsetY), color = Color.Black.copy(alpha = style.shadowAlpha))
        },
        layerBlock = {
            val scale = lerp(1f, 0.96f, pressProgress())
            scaleX = scale
            scaleY = scale
            layerBlock?.invoke(this)
        },
        onDrawSurface = {
            if (!refracts) drawRect(style.fallbackTint)
            drawRect(if (tint.isSpecified) tint else style.tint)
            val p = pressProgress().coerceIn(0f, 1f)
            drawRect(
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = 0.05f + 0.14f * p),
                    1f to Color.Transparent,
                    center = Offset(size.width * 0.35f, -size.height * 0.2f),
                    radius = size.maxDimension.coerceAtLeast(1f),
                ),
            )
        },
    )
}

@Composable
fun GlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    backdrop: Backdrop? = LocalGlassBackdrop.current,
    style: GlassStyle = GlassStyle.Control,
    onClick: (() -> Unit)? = null,
    haptic: Boolean = false,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val press = rememberPressState()
    val hapticFeedback = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .liquidGlass(shape, backdrop, style, tint, pressProgress = { press.value })
            .then(
                if (onClick != null) {
                    Modifier.pressGesture(press).clickable(
                        interactionSource = null,
                        indication = null,
                        role = Role.Button,
                    ) {
                        if (haptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onClick()
                    }
                } else {
                    Modifier
                },
            ),
        contentAlignment = contentAlignment,
        content = content,
    )
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    iconTint: Color = EncoreColors.TextPrimary,
    selected: Boolean = false,
    selectedTint: Color = EncoreColors.Green,
    backdrop: Backdrop? = LocalGlassBackdrop.current,
    style: GlassStyle = GlassStyle.Control,
    haptic: Boolean = false,
    iconOffset: DpOffset = DpOffset.Zero,
) {
    val color by animateColorAsState(if (selected) selectedTint else iconTint, label = "glassIconTint")
    GlassSurface(
        shape = CircleShape,
        modifier = modifier.size(size),
        tint = if (selected) selectedTint.copy(alpha = 0.14f) else Color.Unspecified,
        backdrop = backdrop,
        style = style,
        onClick = onClick,
        haptic = haptic,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = color,
            modifier = Modifier.offset(iconOffset.x, iconOffset.y).size(iconSize),
        )
    }
}

@Composable
fun GlassCapsuleIndicator(
    selectedIndex: Int,
    count: Int,
    modifier: Modifier = Modifier,
    inset: Dp = 4.dp,
    visible: Boolean = true,
    shape: Shape = CircleShape,
    tint: Color = Color.Unspecified,
    backdrop: Backdrop? = LocalGlassBackdrop.current,
    style: GlassStyle = GlassStyle.Capsule,
) {
    val position = remember { Animatable(selectedIndex.toFloat()) }
    val morph = remember { Animatable(1f) }
    val capsuleAlpha by animateFloatAsState(if (visible) 1f else 0f, tween(260), label = "capsuleAlpha")

    LaunchedEffect(selectedIndex) {
        if (position.targetValue == selectedIndex.toFloat()) return@LaunchedEffect
        launch { position.animateTo(selectedIndex.toFloat(), tween(LIQUID_MS, easing = LiquidEasing)) }
        morph.snapTo(0f)
        morph.animateTo(1f, tween(LIQUID_MS, easing = LinearEasing))
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val segment = (maxWidth - inset * 2) / count.coerceAtLeast(1)
        Box(
            Modifier
                .offset {
                    val x = inset.toPx() + position.value * segment.toPx()
                    IntOffset(x.roundToInt(), 0)
                }
                .padding(vertical = inset)
                .width(segment)
                .fillMaxHeight()
                .liquidGlass(
                    shape = shape,
                    backdrop = backdrop,
                    style = style,
                    tint = tint,
                    layerBlock = {
                        val (sx, sy) = morphScale(morph.value)
                        scaleX *= sx
                        scaleY *= sy
                        alpha = capsuleAlpha
                    },
                ),
        )
    }
}

// keyframes: 0% (1,1) → 38% (1.13,0.93) → 70% (0.98,1.02) → 100% (1,1)
private fun morphScale(t: Float): Pair<Float, Float> {
    fun ease(x: Float) = x * x * (3f - 2f * x)
    return when {
        t >= 1f -> 1f to 1f
        t < 0.38f -> ease(t / 0.38f).let { lerp(1f, 1.13f, it) to lerp(1f, 0.93f, it) }
        t < 0.7f -> ease((t - 0.38f) / 0.32f).let { lerp(1.13f, 0.98f, it) to lerp(0.93f, 1.02f, it) }
        else -> ease((t - 0.7f) / 0.3f).let { lerp(0.98f, 1f, it) to lerp(1.02f, 1f, it) }
    }
}
