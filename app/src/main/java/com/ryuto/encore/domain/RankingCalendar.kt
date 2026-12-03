package com.ryuto.encore.domain

import java.time.DayOfWeek
import com.ryuto.encore.i18n.tr
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import com.ryuto.encore.i18n.Lang

/** ランキングの期間の種類。週は月曜始まり、半年は 1〜6月／7〜12月の暦どおりの区切り。 */
enum class PeriodKind(private val ja: String, private val en: String) {
    WEEK("週", "Week"),
    MONTH("月", "Month"),
    HALF("半年", "6 months"),
    YEAR("年", "Year"),
    ALL("全期間", "All time"),
    CUSTOM("期間指定", "Custom");

    val label: String get() = tr(ja, en)
}

data class PeriodSlot(val kind: PeriodKind, val start: LocalDate, val label: String) {
    val endExclusive: LocalDate get() = PeriodCalendar.next(kind, start)

    fun range(zone: ZoneId = ZoneId.systemDefault()) = TimeRange.ofDates(start, endExclusive.minusDays(1), zone)
}

object PeriodCalendar {

    fun startOf(kind: PeriodKind, date: LocalDate): LocalDate = when (kind) {
        PeriodKind.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        PeriodKind.MONTH -> date.withDayOfMonth(1)
        PeriodKind.HALF -> LocalDate.of(date.year, if (date.monthValue <= 6) 1 else 7, 1)
        PeriodKind.YEAR -> LocalDate.of(date.year, 1, 1)
        PeriodKind.ALL, PeriodKind.CUSTOM -> date
    }

    fun next(kind: PeriodKind, start: LocalDate): LocalDate = when (kind) {
        PeriodKind.WEEK -> start.plusWeeks(1)
        PeriodKind.MONTH -> start.plusMonths(1)
        PeriodKind.HALF -> start.plusMonths(6)
        PeriodKind.YEAR -> start.plusYears(1)
        PeriodKind.ALL, PeriodKind.CUSTOM -> start
    }

    private fun previous(kind: PeriodKind, start: LocalDate): LocalDate = when (kind) {
        PeriodKind.WEEK -> start.minusWeeks(1)
        PeriodKind.MONTH -> start.minusMonths(1)
        PeriodKind.HALF -> start.minusMonths(6)
        PeriodKind.YEAR -> start.minusYears(1)
        PeriodKind.ALL, PeriodKind.CUSTOM -> start
    }

    /** データのある最初の日〜最後の日を含む区切りを、新しい順に。最初の要素がデータのある中で最新。 */
    fun slots(kind: PeriodKind, firstTs: Long, lastTs: Long, zone: ZoneId = ZoneId.systemDefault()): List<PeriodSlot> {
        if (kind == PeriodKind.ALL || kind == PeriodKind.CUSTOM) return emptyList()
        val first = startOf(kind, Instant.ofEpochMilli(firstTs).atZone(zone).toLocalDate())
        val latest = startOf(kind, Instant.ofEpochMilli(lastTs).atZone(zone).toLocalDate())
        val result = ArrayList<PeriodSlot>()
        var cursor = latest
        while (!cursor.isBefore(first)) {
            result += PeriodSlot(kind, cursor, label(kind, cursor, latest.year))
            cursor = previous(kind, cursor)
        }
        return result
    }

    fun previousSlot(slot: PeriodSlot): PeriodSlot {
        val start = previous(slot.kind, slot.start)
        return PeriodSlot(slot.kind, start, label(slot.kind, start, start.year))
    }

    private fun label(kind: PeriodKind, start: LocalDate, latestYear: Int): String {
        val sameYear = start.year == latestYear
        return when (kind) {
            PeriodKind.WEEK -> if (Lang.isEnglish) {
                if (sameYear) "${start.monthValue}/${start.dayOfMonth}+" else "${start.monthValue}/${start.dayOfMonth}/${start.year}+"
            } else {
                if (sameYear) "${start.monthValue}/${start.dayOfMonth}〜" else "${start.year}/${start.monthValue}/${start.dayOfMonth}〜"
            }
            PeriodKind.MONTH -> if (Lang.isEnglish) {
                val m = start.month.getDisplayName(TextStyle.SHORT, Locale.US)
                if (sameYear) m else "$m ${start.year}"
            } else {
                if (sameYear) "${start.monthValue}月" else "${start.year}年${start.monthValue}月"
            }
            PeriodKind.HALF -> if (Lang.isEnglish) "${start.year} ${if (start.monthValue == 1) "H1" else "H2"}" else "${start.year} ${if (start.monthValue == 1) "上半期" else "下半期"}"
            PeriodKind.YEAR -> tr("${start.year}年", "${start.year}")
            PeriodKind.ALL, PeriodKind.CUSTOM -> ""
        }
    }
}
