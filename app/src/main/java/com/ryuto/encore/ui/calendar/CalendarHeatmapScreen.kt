package com.ryuto.encore.ui.calendar

import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.i18n.tr
import com.ryuto.encore.i18n.plural
import com.ryuto.encore.i18n.Lang
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.domain.calendar.CalendarMetric
import com.ryuto.encore.domain.calendar.DayDetail
import com.ryuto.encore.domain.calendar.DayMoment
import com.ryuto.encore.domain.calendar.YearStats
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.EmptyState
import com.ryuto.encore.ui.components.LargeTitleList
import com.ryuto.encore.ui.components.SegmentedControl
import com.ryuto.encore.ui.components.formatCount
import com.ryuto.encore.ui.components.formatDuration
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.theme.EncoreColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayTitleFormatter: DateTimeFormatter get() =
    if (Lang.isEnglish) DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.US) else DateTimeFormatter.ofPattern("yyyy年M月d日（E）", Locale.JAPAN)
private val shortDayFormatter: DateTimeFormatter get() =
    if (Lang.isEnglish) DateTimeFormatter.ofPattern("MMM d", Locale.US) else DateTimeFormatter.ofPattern("M月d日", Locale.JAPAN)
private val timeFormatter: DateTimeFormatter get() =
    if (Lang.isEnglish) DateTimeFormatter.ofPattern("h:mm a", Locale.US) else DateTimeFormatter.ofPattern("H:mm", Locale.JAPAN)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarHeatmapScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val vm = viewModel { CalendarViewModel(container.calendarRepository, container.statsRepository.playCount) }
    val state by vm.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    LargeTitleList(title = tr("カレンダー", "Calendar"), onBack = onBack, bottomPadding = 0.dp) {
        if (state.years.isEmpty() && !state.loading) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.Rounded.CalendarMonth,
                    title = tr("再生履歴がありません", "No listening history"),
                    message = tr("設定から Spotify の拡張ストリーミング履歴を読み込むと、毎日の再生がカレンダーに表示されます。", "Import your Spotify extended streaming history from Settings to see your daily plays on the calendar."),
                )
            }
            return@LargeTitleList
        }
        item(key = "year") {
            YearSwitcher(
                year = state.year,
                years = state.years,
                onSelect = {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    vm.selectYear(it)
                },
            )
        }
        item(key = "metric") {
            SegmentedControl(
                items = CalendarMetric.entries.map { it.label },
                selectedIndex = state.metric.ordinal,
                onSelect = { vm.selectMetric(CalendarMetric.entries[it]) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        item(key = "heatmap") {
            val data = state.data
            Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                if (data == null || data.year != state.year) {
                    Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = EncoreColors.Green, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                    }
                } else {
                    val scroll = remember(data.year) { ScrollState(0) }
                    LaunchedEffect(data.year, scroll.maxValue) {
                        if (data.year == DataTime.today().year) scroll.scrollTo(scroll.maxValue)
                    }
                    YearHeatmap(
                        year = data.year,
                        days = data.days,
                        metric = state.metric,
                        selected = state.selectedDay,
                        onSelect = {
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            vm.selectDay(it)
                        },
                        scroll = scroll,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr("日付をタップすると詳細を表示", "Tap a day for details"),
                            style = MaterialTheme.typography.labelSmall,
                            color = EncoreColors.TextTertiary,
                            modifier = Modifier.weight(1f),
                        )
                        HeatLegend()
                    }
                }
            }
        }
        state.stats?.let { stats ->
            item(key = "stats") { StatsGrid(stats, state.metric, state.year) }
            item(key = "weekday") { WeekdayAverages(stats, state.metric) }
        }
    }

    val selected = state.selectedDay
    if (selected != null) {
        ModalBottomSheet(
            onDismissRequest = { vm.selectDay(null) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = EncoreColors.SurfaceHigh,
            contentColor = EncoreColors.TextPrimary,
        ) {
            DaySheet(date = selected, detail = state.dayDetail)
        }
    }
}

@Composable
private fun YearSwitcher(year: Int, years: List<Int>, onSelect: (Int) -> Unit) {
    val index = years.indexOf(year)
    val canPrev = index > 0
    val canNext = index in 0 until years.lastIndex
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChevronButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, tr("前の年", "Previous year"), canPrev) { onSelect(years[index - 1]) }
        AnimatedContent(
            targetState = year,
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally { if (forward) it / 3 else -it / 3 } + fadeIn()) togetherWith
                    (slideOutHorizontally { if (forward) -it / 3 else it / 3 } + fadeOut())
            },
            modifier = Modifier.weight(1f),
            label = "year",
        ) { y ->
            Text(
                tr("${y}年", "$y"),
                style = MaterialTheme.typography.headlineSmall,
                color = EncoreColors.TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        ChevronButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("次の年", "Next year"), canNext) { onSelect(years[index + 1]) }
    }
}

@Composable
private fun ChevronButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .alpha(if (enabled) 1f else 0.3f)
            .background(EncoreColors.SurfaceHigh, CircleShape)
            .pressable(onClick = onClick, enabled = enabled, pressedScale = 0.88f, role = Role.Button),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = EncoreColors.TextPrimary)
    }
}

@Composable
private fun StatsGrid(stats: YearStats, metric: CalendarMetric, year: Int) {
    val streak = stats.longestStreak
    val best = stats.bestDay
    val daysInYear = LocalDate.of(year, 1, 1).lengthOfYear()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(
                title = tr("年の合計", "Year total"),
                value = if (metric == CalendarMetric.TIME) formatDuration(stats.totalMs) else formatCount(stats.totalPlays),
                sub = if (metric == CalendarMetric.TIME) formatCount(stats.totalPlays) else formatDuration(stats.totalMs),
                modifier = Modifier.weight(1f),
            )
            StatTile(
                title = tr("聴いた日数", "Days listened"),
                value = tr("${stats.activeDays}日", "${stats.activeDays} ${plural(stats.activeDays, "day", "days")}"),
                sub = tr("1年の${stats.activeDays * 100 / daysInYear}%", "${stats.activeDays * 100 / daysInYear}% of the year"),
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(
                title = tr("最長ストリーク", "Longest streak"),
                value = streak?.let { tr("${it.days}日連続", "${it.days}-day streak") } ?: "—",
                sub = streak?.let { tr("${it.start.format(shortDayFormatter)}〜${it.end.format(shortDayFormatter)}", "${it.start.format(shortDayFormatter)} – ${it.end.format(shortDayFormatter)}") },
                modifier = Modifier.weight(1f),
            )
            StatTile(
                title = tr("最も聴いた日", "Most active day"),
                value = best?.first?.format(shortDayFormatter) ?: "—",
                sub = best?.second?.let { if (metric == CalendarMetric.TIME) formatDuration(it.ms) else formatCount(it.plays) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatTile(title: String, value: String, sub: String?, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(EncoreColors.Surface)
            .padding(14.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextSecondary)
        Spacer(Modifier.height(4.dp))
        AnimatedContent(targetState = value, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "statValue") {
            Text(it, style = MaterialTheme.typography.titleLarge, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(sub ?: " ", style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextTertiary, maxLines = 1)
    }
}

@Composable
private fun WeekdayAverages(stats: YearStats, metric: CalendarMetric) {
    val values = stats.weekdayAverages
    val max = values.maxOrNull()?.takeIf { it > 0 } ?: return
    val peak = values.indices.maxBy { values[it] }
    val grow = remember(values) { Animatable(0f) }
    LaunchedEffect(values) { grow.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    fun label(v: Double) = if (metric == CalendarMetric.TIME) formatDuration(v.toLong()) else if (Lang.isEnglish) String.format(Locale.US, "%.1f plays", v) else String.format(Locale.JAPAN, "%.1f回", v)

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(tr("曜日別の平均", "Average by weekday"), style = MaterialTheme.typography.titleLarge, color = EncoreColors.TextPrimary)
        Spacer(Modifier.height(2.dp))
        Text(
            tr("最も多いのは${WeekdayLabels[peak]}曜日 · 1日あたり${label(values[peak])}", "Busiest on ${WeekdayFullEn[peak]} · ${label(values[peak])} per day"),
            style = MaterialTheme.typography.bodySmall,
            color = EncoreColors.TextSecondary,
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEachIndexed { i, v ->
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        val fraction = (v / max).toFloat() * grow.value
                        if (fraction > 0f) {
                            Box(
                                Modifier
                                    .fillMaxWidth(0.7f)
                                    .fillMaxHeight(fraction.coerceAtLeast(0.02f))
                                    .background(
                                        if (i == peak) EncoreColors.Green else EncoreColors.Green.copy(alpha = 0.4f),
                                        RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                                    ),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(WeekdayLabels[i], style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextTertiary)
                }
            }
        }
    }
}

@Composable
private fun DaySheet(date: LocalDate, detail: DayDetail?) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 20.dp),
    ) {
        Text(
            date.format(dayTitleFormatter),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        if (detail == null || detail.date != date) {
            Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = EncoreColors.Green, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
            }
            return@Column
        }
        Text(
            if (detail.total.ms == 0L) {
                tr("この日の再生はありません", "No plays on this day")
            } else {
                tr("${formatDuration(detail.total.ms)} · ${formatCount(detail.total.plays)} · ${formatNumber(detail.distinctTracks)}曲", "${formatDuration(detail.total.ms)} · ${formatCount(detail.total.plays)} · ${formatNumber(detail.distinctTracks)} ${plural(detail.distinctTracks, "track", "tracks")}")
            },
            style = MaterialTheme.typography.bodyMedium,
            color = EncoreColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        if (detail.total.ms == 0L) return@Column

        if (detail.topTracks.isNotEmpty()) {
            SheetHeader(tr("トップ曲", "Top tracks"))
            detail.topTracks.forEachIndexed { i, t ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextTertiary, modifier = Modifier.widthIn(min = 20.dp))
                    Artwork(seed = t.uri ?: t.name, label = t.name, size = 42.dp, imageUrl = t.imageUrl)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        t.artist?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(formatCount(t.plays), style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextTertiary, maxLines = 1)
                }
            }
        }

        SheetHeader(tr("最初と最後", "First and last"))
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp)).background(EncoreColors.SurfaceHighest.copy(alpha = 0.6f)),
        ) {
            detail.first?.let { MomentRow(tr("最初", "First"), it) }
            if (detail.first != null && detail.last != null) {
                Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(EncoreColors.Hairline))
            }
            detail.last?.let { MomentRow(tr("最後", "Last"), it) }
        }

        if (detail.devices.isNotEmpty()) {
            SheetHeader(tr("端末", "Devices"))
            val total = detail.devices.sumOf { it.ms }.coerceAtLeast(1)
            detail.devices.forEach { d ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(d.device, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(8.dp))
                        Text(formatDuration(d.ms), style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextSecondary, maxLines = 1)
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(EncoreColors.SurfaceHighest)) {
                        Box(Modifier.fillMaxWidth(d.ms.toFloat() / total).fillMaxHeight().background(EncoreColors.Green))
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = EncoreColors.TextPrimary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun MomentRow(label: String, moment: DayMoment) {
    val time = remember(moment.startedAt) {
        Instant.ofEpochMilli(moment.startedAt).atZone(ZoneId.systemDefault()).format(timeFormatter)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.widthIn(min = 52.dp).padding(end = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextTertiary)
            Text(time, style = MaterialTheme.typography.labelLarge, color = EncoreColors.Green, maxLines = 1)
        }
        Column(Modifier.weight(1f)) {
            Text(moment.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            moment.artist?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}
