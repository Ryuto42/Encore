package com.ryuto.encore.ui.calendar

import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.i18n.tr
import com.ryuto.encore.i18n.Lang
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ryuto.encore.domain.calendar.CalendarMetric
import com.ryuto.encore.domain.calendar.DayValue
import com.ryuto.encore.ui.theme.EncoreColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

internal object HeatColors {
    val Empty = EncoreColors.SurfaceHigh
    private val stops = floatArrayOf(0.22f, 0.45f, 0.72f, 1f)

    fun of(level: Int): Color = if (level <= 0) Empty else lerp(Color(0xFF1B3A26), EncoreColors.Green, stops[(level - 1).coerceIn(0, 3)])
}

internal class HeatLevels(values: Collection<Double>) {
    private val q: DoubleArray = values.filter { it > 0 }.sorted().let { sorted ->
        if (sorted.isEmpty()) {
            doubleArrayOf(0.0, 0.0, 0.0)
        } else {
            doubleArrayOf(0.25, 0.5, 0.75).map { sorted[((sorted.size - 1) * it).toInt()] }.toDoubleArray()
        }
    }

    fun levelOf(value: Double): Int = when {
        value <= 0 -> 0
        value <= q[0] -> 1
        value <= q[1] -> 2
        value <= q[2] -> 3
        else -> 4
    }
}

internal fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))

private const val LABEL_COLUMN_DP = 22
private const val SWEEP_WIDTH = 8f

@Composable
internal fun YearHeatmap(
    year: Int,
    days: Map<LocalDate, DayValue>,
    metric: CalendarMetric,
    selected: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    scroll: ScrollState,
    modifier: Modifier = Modifier,
    cell: Dp = 13.dp,
    gap: Dp = 3.dp,
) {
    val first = LocalDate.of(year, 1, 1)
    val last = LocalDate.of(year, 12, 31)
    val gridStart = weekStart(first)
    val columns = (ChronoUnit.DAYS.between(gridStart, last) / 7 + 1).toInt()
    val today = DataTime.today()
    val levels = remember(days, metric) { HeatLevels(days.values.map { it.of(metric) }) }
    val reveal = remember(year, metric) { Animatable(0f) }
    LaunchedEffect(year, metric) { reveal.animateTo(1f, tween(1100, easing = LinearOutSlowInEasing)) }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = EncoreColors.TextTertiary)
    val step = cell + gap
    val density = LocalDensity.current
    // 文字を大きくしても月のラベルが 1 行目のマスに重ならないようにする
    val monthLabelHeight = remember(labelStyle, density) {
        with(density) { maxOf(18.dp, measurer.measure(tr("12月", "Dec"), labelStyle).size.height.toDp() + 4.dp) }
    }

    Row(modifier) {
        Column(Modifier.width(LABEL_COLUMN_DP.dp).padding(start = 2.dp)) {
            Spacer(Modifier.height(monthLabelHeight))
            for (row in 0..6) {
                Box(Modifier.height(step), contentAlignment = Alignment.CenterStart) {
                    if (row % 2 == 1) Text(WeekdayLabels[row], style = labelStyle)
                }
            }
        }
        Box(Modifier.horizontalScroll(scroll)) {
            Canvas(
                Modifier
                    .padding(end = 16.dp)
                    .size(width = step * columns, height = monthLabelHeight + step * 7)
                    .semantics { contentDescription = tr("${year}年の毎日の再生量。日付をタップすると詳細を表示します", "Daily listening volume for $year. Tap a day for details.") }
                    .pointerInput(year) {
                        detectTapGestures { offset ->
                            val col = (offset.x / step.toPx()).toInt()
                            val row = ((offset.y - monthLabelHeight.toPx()) / step.toPx()).toInt()
                            if (offset.y < monthLabelHeight.toPx() || row !in 0..6 || col !in 0 until columns) return@detectTapGestures
                            val date = gridStart.plusDays(col * 7L + row)
                            if (date.year == year && !date.isAfter(today)) onSelect(date)
                        }
                    },
            ) {
                val stepPx = step.toPx()
                val cellPx = cell.toPx()
                val top = monthLabelHeight.toPx()
                val radius = CornerRadius(3.dp.toPx())
                val sweep = reveal.value * (columns + SWEEP_WIDTH)
                var lastMonth = -1
                for (col in 0 until columns) {
                    val alpha = ((sweep - col) / SWEEP_WIDTH).coerceIn(0f, 1f)
                    val weekFirst = gridStart.plusDays(col * 7L)
                    val labelDate = if (weekFirst.year < year) first else weekFirst
                    if (labelDate.monthValue != lastMonth && labelDate.year == year && labelDate.dayOfMonth <= 7) {
                        lastMonth = labelDate.monthValue
                        drawText(measurer, tr("${labelDate.monthValue}月", java.time.Month.of(labelDate.monthValue).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US)), Offset(col * stepPx, 0f), labelStyle)
                    }
                    if (alpha <= 0f) continue
                    for (row in 0..6) {
                        val date = weekFirst.plusDays(row.toLong())
                        if (date.year != year) continue
                        val future = date.isAfter(today)
                        val level = if (future) 0 else levels.levelOf(days[date]?.of(metric) ?: 0.0)
                        val color = HeatColors.of(level).let { if (future) it.copy(alpha = 0.35f) else it }
                        val topLeft = Offset(col * stepPx, top + row * stepPx)
                        drawRoundRect(color.copy(alpha = color.alpha * alpha), topLeft, Size(cellPx, cellPx), radius)
                        if (date == selected) {
                            drawRoundRect(Color.White, topLeft, Size(cellPx, cellPx), radius, style = Stroke(1.5.dp.toPx()))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HeatLegend(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(tr("少ない", "Less"), style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextTertiary)
        Spacer(Modifier.width(6.dp))
        for (level in 0..4) {
            Box(Modifier.padding(horizontal = 1.5.dp).size(10.dp).background(HeatColors.of(level), RoundedCornerShape(2.dp)))
        }
        Spacer(Modifier.width(6.dp))
        Text(tr("多い", "More"), style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextTertiary)
    }
}

internal val WeekdayLabels: List<String> get() =
    if (Lang.isEnglish) listOf("S", "M", "T", "W", "T", "F", "S") else listOf("日", "月", "火", "水", "木", "金", "土")

internal val WeekdayFullEn = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
