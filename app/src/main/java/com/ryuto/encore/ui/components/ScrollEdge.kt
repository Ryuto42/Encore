package com.ryuto.encore.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.ryuto.encore.ui.theme.EncoreColors

/** 自分の高さより少し下まで描いて、内容がバーの下へ自然に消えていくようにする。 */
fun Modifier.scrollEdgeFade(alpha: () -> Float): Modifier = drawBehind {
    val a = alpha()
    if (a <= 0f) return@drawBehind
    val extra = 28.dp.toPx()
    val height = size.height + extra
    drawRect(
        brush = Brush.verticalGradient(
            0f to EncoreColors.Background.copy(alpha = 0.96f * a),
            (size.height / height) * 0.6f to EncoreColors.Background.copy(alpha = 0.85f * a),
            1f to EncoreColors.Background.copy(alpha = 0f),
            startY = 0f,
            endY = height,
        ),
        topLeft = Offset.Zero,
        size = Size(size.width, height),
    )
}
