package com.ryuto.encore.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

object EncoreMotion {
    fun <T> bouncy() = spring<T>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
    fun <T> smooth() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

    const val NAV_MS = 400

    /** iOS のナビゲーション遷移に近いカーブ cubic-bezier(0.32, 0.72, 0, 1) */
    val IosEasing: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    internal val PressIn = spring<Float>(dampingRatio = 1f, stiffness = 2200f)
    internal val PressOut = spring<Float>(dampingRatio = 0.55f, stiffness = 420f)
}

/** 押下の進み具合（0＝離している、1＝押し込んだ）。描画フェーズで value を読めば再コンポーズは起きない。 */
@Stable
class PressState internal constructor(private val scope: CoroutineScope) {
    private val anim = Animatable(0f)
    val value: Float get() = anim.value

    internal fun press() {
        scope.launch { anim.animateTo(1f, EncoreMotion.PressIn) }
    }

    internal fun release() {
        scope.launch { anim.animateTo(0f, EncoreMotion.PressOut) }
    }
}

@Composable
fun rememberPressState(): PressState {
    val scope = rememberCoroutineScope()
    return remember(scope) { PressState(scope) }
}

/** clickable と違い、スクロールできるリストの中でも押下の遅延がない。イベントは消費しない。 */
fun Modifier.pressGesture(state: PressState, enabled: Boolean = true): Modifier =
    if (!enabled) this else pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            state.press()
            try {
                val slop = viewConfiguration.touchSlop
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                    if (change.changedToUpIgnoreConsumed() || !change.pressed) break
                    if ((change.position - down.position).getDistance() > slop) break
                }
            } finally {
                state.release()
            }
        }
    }

@Composable
fun Modifier.pressable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
    haptic: Boolean = false,
    role: Role? = null,
): Modifier {
    val press = rememberPressState()
    val hapticFeedback = LocalHapticFeedback.current
    return this
        .graphicsLayer {
            val scale = lerp(1f, pressedScale, press.value)
            scaleX = scale
            scaleY = scale
        }
        .pressGesture(press, enabled)
        .clickable(interactionSource = null, indication = null, enabled = enabled, role = role) {
            if (haptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onClick()
        }
}
