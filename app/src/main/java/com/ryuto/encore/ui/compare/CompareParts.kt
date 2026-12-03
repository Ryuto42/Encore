package com.ryuto.encore.ui.compare

import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.i18n.tr
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.ryuto.encore.domain.TimeRange
import com.ryuto.encore.ui.theme.EncoreColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

internal val ColorA = EncoreColors.Green
internal val ColorB = Color(0xFF9AA3AD)

@Composable
internal fun CountUpText(
    value: Double,
    format: (Double) -> String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    var from by remember { mutableDoubleStateOf(0.0) }
    var to by remember { mutableDoubleStateOf(0.0) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(value) {
        from += (to - from) * progress.value
        to = value
        progress.snapTo(0f)
        progress.animateTo(1f, tween(850, easing = FastOutSlowInEasing))
    }
    // 最終値の幅を先に確保して、数え上げ中に周りのレイアウトが揺れないようにする
    Box(modifier) {
        Text(format(value), style = style, color = Color.Transparent, maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
        Text(format(from + (to - from) * progress.value), style = style, color = color, maxLines = 1)
    }
}

@Composable
internal fun Dot(color: Color) {
    Spacer(Modifier.size(8.dp).background(color, CircleShape))
}

@Composable
internal fun HourlyOverlayChart(hoursA: List<Long>, hoursB: List<Long>, labelA: String, labelB: String, modifier: Modifier = Modifier) {
    val rawA = hoursA.sum()
    val rawB = hoursB.sum()
    val sumA = rawA.coerceAtLeast(1)
    val sumB = rawB.coerceAtLeast(1)
    val shareA = hoursA.map { it.toFloat() / sumA }
    val shareB = hoursB.map { it.toFloat() / sumB }
    val max = (shareA + shareB).maxOrNull()?.takeIf { it > 0f } ?: return
    val reveal = remember(hoursA, hoursB) { Animatable(0f) }
    LaunchedEffect(hoursA, hoursB) { reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = EncoreColors.TextTertiary)
    val peakA = shareA.indices.maxBy { shareA[it] }
    val peakB = shareB.indices.maxBy { shareB[it] }

    Column(modifier.padding(horizontal = 16.dp)) {
        Text(
            listOfNotNull(
                tr("$labelA は${peakA}時台", "$labelA at ${peakA}:00").takeIf { rawA > 0 },
                tr("$labelB は${peakB}時台", "$labelB at ${peakB}:00").takeIf { rawB > 0 },
            ).joinToString(tr("、", ", ")).let { tr(it + "がいちばん多い", "Busiest hour: $it") },
            style = MaterialTheme.typography.bodySmall,
            color = EncoreColors.TextSecondary,
        )
        Spacer(Modifier.height(10.dp))
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val chartH = size.height - 18.dp.toPx()
            val stepX = size.width / 23f
            fun path(values: List<Float>, closed: Boolean) = Path().apply {
                values.forEachIndexed { i, v ->
                    val x = i * stepX
                    val y = chartH - v / max * chartH * 0.92f
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                if (closed) {
                    lineTo(size.width, chartH)
                    lineTo(0f, chartH)
                    close()
                }
            }
            drawLine(EncoreColors.Hairline, Offset(0f, chartH), Offset(size.width, chartH), 1.dp.toPx())
            for (h in listOf(0, 6, 12, 18)) {
                drawText(measurer, tr("${h}時", "${h}:00"), Offset(h * stepX, chartH + 4.dp.toPx()), labelStyle)
            }
            clipRect(right = size.width * reveal.value) {
                drawPath(
                    path(shareA, closed = true),
                    Brush.verticalGradient(listOf(ColorA.copy(alpha = 0.45f), ColorA.copy(alpha = 0.02f)), endY = chartH),
                )
                drawPath(path(shareA, closed = false), ColorA, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(path(shareB, closed = false), ColorB, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Legend(ColorA, labelA)
            Legend(ColorB, labelB)
            Text(tr("再生時間に占める割合", "Share of listening time"), style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextTertiary)
        }
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(color)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextSecondary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RangePickerDialog(title: String, onDismiss: () -> Unit, onConfirm: (TimeRange) -> Unit) {
    val pickerState = rememberDateRangePickerState()
    val colors = DatePickerDefaults.colors(
        containerColor = EncoreColors.SurfaceHigh,
        selectedDayContainerColor = EncoreColors.Green,
        selectedDayContentColor = Color.Black,
        dayInSelectionRangeContainerColor = EncoreColors.Green.copy(alpha = 0.25f),
        todayDateBorderColor = EncoreColors.Green,
    )
    val start = pickerState.selectedStartDateMillis
    val end = pickerState.selectedEndDateMillis
    DatePickerDialog(
        onDismissRequest = onDismiss,
        colors = colors,
        confirmButton = {
            TextButton(
                enabled = start != null && end != null,
                onClick = {
                    if (start != null && end != null) {
                        // DatePicker の値は UTC の 0 時なので、日付だけ取り出してローカル時間の範囲にする
                        val startDate = Instant.ofEpochMilli(start).atZone(ZoneOffset.UTC).toLocalDate()
                        val endDate = Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate()
                        onConfirm(TimeRange.ofDates(startDate, endDate))
                    }
                },
            ) { Text(tr("決定", "OK"), color = if (start != null && end != null) EncoreColors.Green else EncoreColors.TextTertiary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("キャンセル", "Cancel"), color = EncoreColors.TextSecondary) }
        },
    ) {
        DateRangePicker(
            state = pickerState,
            colors = colors,
            showModeToggle = false,
            title = { Text(title, modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
            modifier = Modifier.weight(1f),
        )
    }
}

internal fun rangeLabel(range: TimeRange): String {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(range.from).atZone(zone).toLocalDate()
    val end = Instant.ofEpochMilli(range.to - 1).atZone(zone).toLocalDate()
    val today = DataTime.today()
    val withYear = start.year != today.year || end.year != start.year
    fun f(d: LocalDate, year: Boolean) = if (year) "${d.year}/${d.monthValue}/${d.dayOfMonth}" else "${d.monthValue}/${d.dayOfMonth}"
    val endText = if (end == today) tr("今日", "today") else f(end, withYear && end.year != start.year)
    return if (start == end) f(start, withYear) else tr("${f(start, withYear)}〜$endText", "${f(start, withYear)} – $endText")
}
