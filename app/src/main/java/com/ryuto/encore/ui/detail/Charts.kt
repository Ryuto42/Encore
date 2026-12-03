package com.ryuto.encore.ui.detail

import com.ryuto.encore.i18n.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.ryuto.encore.domain.detail.MonthCount
import com.ryuto.encore.ui.components.formatCount
import com.ryuto.encore.ui.theme.EncoreColors

/** 0→1 を一度だけ再生する（棒が下から伸びるアニメ用）。値は描画の段階で読み、毎フレームの再コンポーズを避ける。 */
@Composable
private fun rememberGrowProgress(durationMillis: Int = 900): Animatable<Float, *> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(durationMillis, easing = FastOutSlowInEasing)) }
    return progress
}

private fun staggered(progress: Float, index: Int, count: Int): Float {
    if (count <= 1) return progress
    val delay = index.toFloat() / (count - 1) * 0.35f
    return ((progress - delay) / 0.65f).coerceIn(0f, 1f)
}

@Composable
private fun ChartCaption(text: String) {
    AnimatedContent(
        targetState = text,
        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(160)) },
        label = "chartCaption",
    ) {
        Text(it, style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextSecondary, maxLines = 1)
    }
}

@Composable
fun MonthlyBarChart(months: List<MonthCount>, modifier: Modifier = Modifier) {
    if (months.isEmpty()) return
    val max = remember(months) { months.maxOf { it.plays }.coerceAtLeast(1) }
    val peak = remember(months) { months.indices.maxBy { months[it].plays } }
    var selected by remember(months) { mutableStateOf<Int?>(null) }
    val progress = rememberGrowProgress()
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = EncoreColors.TextTertiary)
    val scroll = rememberScrollState(Int.MAX_VALUE)
    val barWidth = 9.dp
    val step = 14.dp
    val chartHeight = 132.dp
    val labelHeight = with(LocalDensity.current) { labelStyle.lineHeight.toDp() } + 6.dp

    val focus = selected ?: peak
    val caption = months[focus].let { m ->
        val prefix = if (selected == null) tr("最も聴いた月 ", "Top month · ") else ""
        val monthText = tr("${m.month.year}年${m.month.monthValue}月", m.month.format(java.time.format.DateTimeFormatter.ofPattern("MMM yyyy", java.util.Locale.US)))
        "$prefix$monthText · ${formatCount(m.plays)}"
    }

    Column(modifier) {
        Box(Modifier.padding(horizontal = 16.dp)) { ChartCaption(caption) }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
            Canvas(
                Modifier
                    .padding(horizontal = 16.dp)
                    .width(step * months.size)
                    .height(chartHeight + labelHeight)
                    .pointerInput(months) {
                        detectTapGestures { offset ->
                            val index = (offset.x / step.toPx()).toInt().coerceIn(0, months.lastIndex)
                            selected = if (selected == index) null else index
                        }
                    },
            ) {
                val stepPx = step.toPx()
                val barPx = barWidth.toPx()
                val heightPx = chartHeight.toPx()
                val radius = CornerRadius(3.dp.toPx())
                drawLine(EncoreColors.Hairline, Offset(0f, heightPx), Offset(size.width, heightPx), 1.dp.toPx())
                months.forEachIndexed { i, m ->
                    val x = i * stepPx + (stepPx - barPx) / 2
                    // 先頭の年は、すぐ後に 1 月が来るとラベルが重なるので省く
                    if ((i == 0 && m.month.monthValue <= 10) || m.month.monthValue == 1) {
                        if (i != 0) {
                            drawLine(EncoreColors.Hairline, Offset(i * stepPx, 0f), Offset(i * stepPx, heightPx), 1.dp.toPx())
                        }
                        drawText(measurer, m.month.year.toString(), Offset(i * stepPx + 2.dp.toPx(), heightPx + 4.dp.toPx()), labelStyle)
                    }
                    if (m.plays == 0) return@forEachIndexed
                    val grow = staggered(progress.value, months.lastIndex - i, months.size)
                    val h = (m.plays.toFloat() / max * heightPx * grow).coerceAtLeast(if (grow > 0f) 2.dp.toPx() else 0f)
                    val color = when {
                        i == selected -> EncoreColors.Green
                        selected == null && i == peak -> EncoreColors.Green
                        else -> EncoreColors.Green.copy(alpha = 0.42f)
                    }
                    drawRoundRect(color, Offset(x, heightPx - h), Size(barPx, h), radius)
                }
            }
        }
    }
}

@Composable
fun HourlyBarChart(hours: List<Int>, modifier: Modifier = Modifier) {
    if (hours.size != 24 || hours.all { it == 0 }) return
    val max = hours.max().coerceAtLeast(1)
    val peak = hours.indices.maxBy { hours[it] }
    var selected by remember(hours) { mutableStateOf<Int?>(null) }
    val progress = rememberGrowProgress()
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = EncoreColors.TextTertiary)
    val chartHeight = 96.dp
    val labelHeight = with(LocalDensity.current) { labelStyle.lineHeight.toDp() } + 6.dp
    val focus = selected ?: peak
    val caption = (if (selected == null) tr("よく聴く時間 ", "Peak hour · ") else "") + tr("${focus}時台", "$focus:00") + " · ${formatCount(hours[focus])}"

    Column(modifier.padding(horizontal = 16.dp)) {
        ChartCaption(caption)
        Spacer(Modifier.height(10.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(chartHeight + labelHeight)
                .pointerInput(hours) {
                    detectTapGestures { offset ->
                        val index = (offset.x / (size.width / 24f)).toInt().coerceIn(0, 23)
                        selected = if (selected == index) null else index
                    }
                },
        ) {
            val stepPx = size.width / 24f
            val barPx = stepPx * 0.62f
            val heightPx = chartHeight.toPx()
            val radius = CornerRadius(2.5.dp.toPx())
            drawLine(EncoreColors.Hairline, Offset(0f, heightPx), Offset(size.width, heightPx), 1.dp.toPx())
            hours.forEachIndexed { i, plays ->
                val x = i * stepPx + (stepPx - barPx) / 2
                if (i % 6 == 0) drawText(measurer, tr("${i}時", "$i:00"), Offset(i * stepPx, heightPx + 4.dp.toPx()), labelStyle)
                if (plays == 0) return@forEachIndexed
                val h = plays.toFloat() / max * heightPx * staggered(progress.value, i, 24)
                val color = if (i == focus) EncoreColors.Green else EncoreColors.Green.copy(alpha = 0.42f)
                drawRoundRect(color, Offset(x, heightPx - h), Size(barPx, h), radius)
            }
        }
    }
}

@Composable
fun YearlyBars(months: List<MonthCount>, modifier: Modifier = Modifier) {
    val years = remember(months) {
        months.groupBy { it.month.year }.map { (year, list) -> year to list.sumOf { it.plays } }.filter { it.second > 0 }
    }
    if (years.isEmpty()) return
    val max = years.maxOf { it.second }.coerceAtLeast(1)
    val progress = rememberGrowProgress(1_000)
    Column(modifier.padding(horizontal = 16.dp)) {
        years.forEachIndexed { index, (year, plays) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(year.toString(), style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextSecondary, maxLines = 1, modifier = Modifier.widthIn(min = 44.dp))
                val color = if (plays == max) EncoreColors.Green else EncoreColors.Green.copy(alpha = 0.42f)
                Canvas(Modifier.weight(1f).height(14.dp)) {
                    val fraction = plays.toFloat() / max * staggered(progress.value, index, years.size)
                    if (fraction > 0f) {
                        drawRoundRect(color, size = Size(size.width * fraction, size.height), cornerRadius = CornerRadius(4.dp.toPx()))
                    }
                }
                Text(
                    formatCount(plays),
                    style = MaterialTheme.typography.labelSmall,
                    color = EncoreColors.TextTertiary,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp).widthIn(min = 64.dp),
                )
            }
        }
    }
}
