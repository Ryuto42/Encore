package com.ryuto.encore.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ryuto.encore.ui.theme.EncoreColors

private val BarHeights = floatArrayOf(10f, 20f, 32f, 20f, 10f)

@Composable
fun EncoreLogo(size: Dp, modifier: Modifier = Modifier, color: Color = EncoreColors.Green) {
    Canvas(modifier.size(size)) {
        val unit = this.size.width / 32f
        val barWidth = 4f * unit
        BarHeights.forEachIndexed { i, h ->
            val height = h * unit
            drawRoundRect(
                color = color,
                topLeft = Offset(i * 7f * unit, (this.size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

@Composable
fun EncoreLogoLabel(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = EncoreColors.Green, logoSize: Dp = 16.dp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        EncoreLogo(logoSize, color = color)
        Spacer(Modifier.width(6.dp))
        Text(text, style = style, color = color)
    }
}
