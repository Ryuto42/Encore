package com.ryuto.encore.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object EncoreColors {
    val Green = Color(0xFF1ED760)
    val GreenDeep = Color(0xFF1DB954)
    val Background = Color(0xFF121212)
    val Surface = Color(0xFF181818)
    val SurfaceHigh = Color(0xFF242424)
    val SurfaceHighest = Color(0xFF333333)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFB3B3B3)
    // 背景・カードの上でも小さい文字のコントラスト比 4.5:1 を保つ明るさ
    val TextTertiary = Color(0xFF8A8A8A)
    val Hairline = Color(0x1FFFFFFF)
    val Up = Color(0xFF1ED760)
    val Down = Color(0xFFF15E6C)
}

private val ColorScheme = darkColorScheme(
    primary = EncoreColors.Green,
    onPrimary = Color.Black,
    primaryContainer = EncoreColors.GreenDeep,
    onPrimaryContainer = Color.Black,
    secondary = EncoreColors.TextSecondary,
    background = EncoreColors.Background,
    onBackground = EncoreColors.TextPrimary,
    surface = EncoreColors.Surface,
    onSurface = EncoreColors.TextPrimary,
    surfaceVariant = EncoreColors.SurfaceHigh,
    onSurfaceVariant = EncoreColors.TextSecondary,
    surfaceContainerLowest = EncoreColors.Background,
    surfaceContainerLow = EncoreColors.Surface,
    surfaceContainer = EncoreColors.Surface,
    surfaceContainerHigh = EncoreColors.SurfaceHigh,
    surfaceContainerHighest = EncoreColors.SurfaceHighest,
    outline = EncoreColors.TextTertiary,
    outlineVariant = EncoreColors.Hairline,
    error = EncoreColors.Down,
)

// iOS のテキストスタイル（Large Title 34 / Title2 22 / Headline 17 / Body 17 / Subhead 15 / Footnote 13 / Caption 11）に寄せる
private val EncoreTypography = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun EncoreTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ColorScheme, typography = EncoreTypography, content = content)
}
