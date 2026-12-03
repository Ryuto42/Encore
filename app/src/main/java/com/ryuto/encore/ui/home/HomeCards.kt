package com.ryuto.encore.ui.home

import com.ryuto.encore.i18n.tr
import com.ryuto.encore.i18n.plural
import com.ryuto.encore.i18n.Lang
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ryuto.encore.domain.home.CoverArt
import com.ryuto.encore.domain.home.Heatmap
import com.ryuto.encore.domain.home.HourProfile
import com.ryuto.encore.domain.home.MonthCompare
import com.ryuto.encore.domain.home.PeriodTotal
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.ArtworkStyle
import com.ryuto.encore.ui.components.EncoreLogoLabel
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.components.seedColors
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.delay
import java.time.YearMonth
import java.util.Locale
import kotlin.math.abs

private val TileShape = RoundedCornerShape(18.dp)

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = EncoreColors.TextPrimary, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Row(
                Modifier.pressable(onClick = onAction, pressedScale = 0.94f).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(actionLabel, style = MaterialTheme.typography.bodyMedium, color = EncoreColors.Green)
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = EncoreColors.Green, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun TileRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun Tile(
    title: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    background: Brush? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .pressable(onClick = { onClick?.invoke() }, enabled = onClick != null, pressedScale = 0.96f)
            .clip(TileShape)
            .background(background ?: Brush.linearGradient(listOf(EncoreColors.SurfaceHigh, EncoreColors.Surface)))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (onClick != null) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = EncoreColors.TextTertiary, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
fun MainNumber(value: String, unit: String?, color: Color = EncoreColors.TextPrimary) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, color = color, maxLines = 1)
        if (unit != null) {
            Text(unit, style = MaterialTheme.typography.labelLarge, color = color, modifier = Modifier.padding(start = 3.dp, bottom = 4.dp), maxLines = 1)
        }
    }
}

@Composable
fun Note(text: String, color: Color = EncoreColors.TextTertiary) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

private fun hoursParts(ms: Long): Pair<String, String> = when {
    ms < 3_600_000L -> "${ms / 60_000}" to tr("分", "min")
    ms < 100 * 3_600_000L -> String.format(Locale.US, "%.1f", ms / 3_600_000.0) to tr("時間", "hr")
    else -> String.format(Locale.US, "%,d", ms / 3_600_000L) to tr("時間", "hr")
}

private fun hoursText(ms: Long): String = hoursParts(ms).let { (v, u) -> v + (if (Lang.isEnglish) " " else "") + u }

@Composable
fun PeriodTile(title: String, previousLabel: String, total: PeriodTotal, modifier: Modifier = Modifier) {
    Tile(title, modifier) {
        val (value, unit) = hoursParts(total.currentMs)
        MainNumber(value, unit)
        Spacer(Modifier.weight(1f, fill = true).height(4.dp))
        val diff = total.currentMs - total.previousMs
        when {
            total.currentMs == 0L && total.previousMs == 0L -> Note(tr("まだ再生がありません", "No plays yet"))
            abs(diff) < 60_000L -> Note(tr("${previousLabel}と同じくらい", "Flat $previousLabel"))
            else -> Note(
                "$previousLabel ${if (diff > 0) "+" else "−"}${hoursText(abs(diff))}",
                if (diff > 0) EncoreColors.Up else EncoreColors.Down,
            )
        }
    }
}

@Composable
fun HourTile(profile: HourProfile, modifier: Modifier = Modifier) {
    Tile(tr("よく聴く時間帯", "Peak listening hour"), modifier) {
        MainNumber("${profile.peakHour}", tr("時台", ":00"))
        Spacer(Modifier.weight(1f, fill = true).height(8.dp))
        val peak = (profile.counts.maxOrNull() ?: 0).coerceAtLeast(1)
        Row(
            Modifier.fillMaxWidth().height(34.dp),
            horizontalArrangement = Arrangement.spacedBy(1.5.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            profile.counts.forEachIndexed { h, c ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight((c.toFloat() / peak).coerceIn(0.05f, 1f))
                        .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                        .background(if (h == profile.peakHour) EncoreColors.Green else EncoreColors.SurfaceHighest),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0", "6", "12", "18", "24").forEach { Text(it, fontSize = 9.sp, color = EncoreColors.TextTertiary) }
        }
    }
}

@Composable
fun CompareTile(compare: MonthCompare, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Tile(tr("今月と先月", "This month vs last"), modifier, onClick = onClick) {
        val (value, unit) = hoursParts(compare.thisMs)
        MainNumber(value, unit)
        Spacer(Modifier.weight(1f, fill = true).height(8.dp))
        val max = maxOf(compare.thisMs, compare.lastMs).coerceAtLeast(1L)
        CompareBar(tr("${compare.thisMonth.monthValue}月", compare.thisMonth.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.US)), compare.thisMs.toFloat() / max, EncoreColors.Green)
        Spacer(Modifier.height(5.dp))
        CompareBar(tr("${compare.lastMonth.monthValue}月", compare.lastMonth.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.US)), compare.lastMs.toFloat() / max, EncoreColors.TextTertiary)
    }
}

@Composable
private fun CompareBar(label: String, ratio: Float, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 10.sp, color = EncoreColors.TextSecondary, modifier = Modifier.widthIn(min = 28.dp).padding(end = 2.dp), maxLines = 1)
        Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(EncoreColors.SurfaceHighest)) {
            Box(Modifier.fillMaxWidth(ratio.coerceIn(0.02f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
        }
    }
}

@Composable
fun HeatmapCard(heatmap: Heatmap, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Tile(tr("リスニングカレンダー", "Listening calendar"), modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(), onClick = onClick) {
        MainNumber("${heatmap.activeDays}", tr("日", plural(heatmap.activeDays, "day", "days")))
        Note(tr("直近${heatmap.weeks}週間で音楽を聴いた日", "Days you listened in the last ${heatmap.weeks} ${plural(heatmap.weeks, "week", "weeks")}"))
        Spacer(Modifier.height(12.dp))
        val weeks = heatmap.weeks.coerceAtLeast(1)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 3.dp
            val cell = (maxWidth - gap * (weeks - 1)) / weeks
            val todayIndex = (heatmap.today.toEpochDay() - heatmap.start.toEpochDay()).toInt()
            Canvas(Modifier.width(maxWidth).height(cell * 7 + gap * 6)) {
                val cellPx = cell.toPx()
                val stepPx = cellPx + gap.toPx()
                val radius = CornerRadius(cellPx * 0.22f)
                for (w in 0 until weeks) {
                    for (d in 0 until 7) {
                        val i = w * 7 + d
                        if (i > todayIndex) continue
                        drawRoundRect(
                            color = heatColor(heatmap.dailyMs.getOrElse(i) { 0L }),
                            topLeft = Offset(w * stepPx, d * stepPx),
                            size = Size(cellPx, cellPx),
                            cornerRadius = radius,
                        )
                    }
                }
            }
        }
    }
}

private fun heatColor(ms: Long): Color = when {
    ms <= 0L -> EncoreColors.SurfaceHighest
    ms < 15 * 60_000L -> EncoreColors.Green.copy(alpha = 0.28f)
    ms < 60 * 60_000L -> EncoreColors.Green.copy(alpha = 0.5f)
    ms < 3 * 3_600_000L -> EncoreColors.Green.copy(alpha = 0.75f)
    else -> EncoreColors.Green
}

@Composable
fun ReplayBanner(year: Int, art: List<CoverArt>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = remember(art) { art.firstOrNull()?.let { seedColors(it.seed).first } ?: EncoreColors.Green }
    Box(
        modifier
            .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 6.dp)
            .fillMaxWidth()
            .heightIn(min = 176.dp)
            .pressable(onClick = onClick, pressedScale = 0.97f),
    ) {
        // カードの面（画像は面の外へはみ出して浮かぶので、面だけを角丸で切る）
        Box(
            Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(24.dp))
                .background(EncoreColors.SurfaceHigh)
                .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.28f), Color.Transparent))),
        )
        Column(Modifier.fillMaxWidth(0.56f).padding(20.dp)) {
            EncoreLogoLabel("Replay", style = MaterialTheme.typography.labelLarge)
            Text("$year", fontSize = 52.sp, lineHeight = 54.sp, fontWeight = FontWeight.Black, letterSpacing = (-2).sp, color = Color.White)
            Spacer(Modifier.height(10.dp))
            Text(
                tr("${year}年のあなたの音楽をふり返る", "Look back on your $year in music"),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = EncoreColors.TextSecondary,
            )
            Spacer(Modifier.height(12.dp))
            Box(Modifier.size(32.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
            }
        }
        FloatingArtCluster(art, YearArtSlots, Modifier.matchParentSize())
    }
}

@Composable
fun MonthRecapBanner(month: YearMonth, art: List<CoverArt>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = remember(art) { art.firstOrNull()?.let { seedColors(it.seed).first } ?: EncoreColors.Green }
    Box(
        modifier
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .pressable(onClick = onClick, pressedScale = 0.97f),
    ) {
        Box(
            Modifier
                .matchParentSize()
                .clip(TileShape)
                .background(EncoreColors.SurfaceHigh)
                .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.22f), Color.Transparent))),
        )
        Column(Modifier.fillMaxWidth(0.62f).align(Alignment.CenterStart).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(tr("${month.monthValue}月のリキャップ", "${month.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.US)} recap"), style = MaterialTheme.typography.titleMedium, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Note(tr("${month.year}年${month.monthValue}月の音楽をまとめて見る", "See ${month.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.US)} ${month.year} at a glance"), EncoreColors.TextSecondary)
        }
        FloatingArtCluster(art, MonthArtSlots, Modifier.matchParentSize())
    }
}

private data class ArtSlot(val end: Dp, val top: Dp, val size: Dp, val rotation: Float)

private val YearArtSlots = listOf(
    ArtSlot(end = (-8).dp, top = (-20).dp, size = 96.dp, rotation = 0f),
    ArtSlot(end = 86.dp, top = 6.dp, size = 70.dp, rotation = -8f),
    ArtSlot(end = 14.dp, top = 86.dp, size = 66.dp, rotation = 0f),
    ArtSlot(end = 96.dp, top = 96.dp, size = 56.dp, rotation = 9f),
    ArtSlot(end = 150.dp, top = (-14).dp, size = 44.dp, rotation = 0f),
)

private val MonthArtSlots = listOf(
    ArtSlot(end = (-6).dp, top = (-14).dp, size = 58.dp, rotation = 0f),
    ArtSlot(end = 50.dp, top = 30.dp, size = 46.dp, rotation = -7f),
    ArtSlot(end = 96.dp, top = (-8).dp, size = 38.dp, rotation = 0f),
)

/** 浮かぶ動きは描画の段階で読むので、毎フレームの再コンポーズは起きない。 */
@Composable
private fun FloatingArtCluster(art: List<CoverArt>, slots: List<ArtSlot>, modifier: Modifier = Modifier) {
    if (art.isEmpty()) return
    val float = rememberInfiniteTransition(label = "float")
    val phase by float.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "floatPhase",
    )
    Box(modifier) {
        art.take(slots.size).forEachIndexed { index, item ->
            val slot = slots[index]
            val appear = remember { Animatable(0f) }
            LaunchedEffect(item.seed) {
                delay(120L + index * 110L)
                appear.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
            }
            val bob = with(LocalDensity.current) { (4 + index % 3).dp.toPx() }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = slot.end.coerceAtLeast(0.dp), top = slot.top.coerceAtLeast(0.dp))
                    .offset(x = -slot.end.coerceAtMost(0.dp), y = slot.top.coerceAtMost(0.dp))
                    .graphicsLayer {
                        val p = appear.value
                        val wave = phase + index * 1.3f
                        scaleX = 0.4f + 0.6f * p
                        scaleY = 0.4f + 0.6f * p
                        alpha = p.coerceIn(0f, 1f)
                        translationY = kotlin.math.sin(wave) * bob + (1f - p) * 24.dp.toPx()
                        rotationZ = slot.rotation + kotlin.math.sin(wave * 0.7f) * 2.5f
                    }
                    .shadow(12.dp, if (item.circle) CircleShape else RoundedCornerShape(slot.size * 0.12f), clip = false),
            ) {
                Artwork(
                    seed = item.seed,
                    label = item.label,
                    size = slot.size,
                    imageUrl = item.imageUrl,
                    style = if (item.circle) ArtworkStyle.Circle else ArtworkStyle.Square,
                )
            }
        }
    }
}
