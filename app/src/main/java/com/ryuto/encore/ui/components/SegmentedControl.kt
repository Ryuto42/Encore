package com.ryuto.encore.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.ryuto.encore.ui.theme.EncoreColors

/** iOS 26 の UISegmentedControl 風。ガラスのトラックの上を、ガラスのカプセルがバネとモーフで滑る。 */
@Composable
fun SegmentedControl(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    // 文字を大きくする設定でもラベルが切れないよう、行の高さに合わせて伸ばす
    val height = with(LocalDensity.current) { max(34.dp, MaterialTheme.typography.labelMedium.lineHeight.toDp() + 16.dp) }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .liquidGlass(CircleShape, LocalGlassBackdrop.current, GlassStyle.Control.copy(shadowAlpha = 0f, highlightAlpha = 0.45f))
            .padding(2.dp),
    ) {
        val segmentWidth = maxWidth / items.size
        GlassCapsuleIndicator(
            selectedIndex = selectedIndex,
            count = items.size,
            inset = 0.dp,
            tint = Color.White.copy(alpha = 0.14f),
        )
        Row(Modifier.fillMaxHeight()) {
            items.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val color by animateColorAsState(
                    if (selected) EncoreColors.TextPrimary else EncoreColors.TextSecondary,
                    label = "segmentText",
                )
                Box(
                    modifier = Modifier
                        .width(segmentWidth)
                        .fillMaxHeight()
                        .selectable(selected = selected, interactionSource = null, indication = null, role = Role.Tab) {
                            if (!selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onSelect(index)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = color,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
