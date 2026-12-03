package com.ryuto.encore.domain

import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.i18n.tr
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

data class TimeRange(val from: Long, val to: Long) {
    val isAllTime: Boolean get() = from <= 0L && to == Long.MAX_VALUE

    fun previous(): TimeRange? = if (isAllTime) null else TimeRange(from - (to - from), from)

    companion object {
        val ALL = TimeRange(0L, Long.MAX_VALUE)

        fun ofDates(start: LocalDate, endInclusive: LocalDate, zone: ZoneId = ZoneId.systemDefault()) = TimeRange(
            from = start.atStartOfDay(zone).toInstant().toEpochMilli(),
            to = endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }
}

enum class RankingPeriod(private val ja: String, private val en: String) {
    WEEK("1週間", "1 week"),
    MONTH("1ヶ月", "1 month"),
    HALF_YEAR("半年", "6 months"),
    YEAR("1年", "1 year"),
    ALL_TIME("全期間", "All time"),
    CUSTOM("期間指定", "Custom");

    val label: String get() = tr(ja, en)

    fun range(now: ZonedDateTime, custom: TimeRange?): TimeRange {
        val to = now.toInstant().toEpochMilli()
        return when (this) {
            WEEK -> TimeRange(now.minusWeeks(1).toInstant().toEpochMilli(), to)
            MONTH -> TimeRange(now.minusMonths(1).toInstant().toEpochMilli(), to)
            HALF_YEAR -> TimeRange(now.minusMonths(6).toInstant().toEpochMilli(), to)
            YEAR -> TimeRange(now.minusYears(1).toInstant().toEpochMilli(), to)
            ALL_TIME -> TimeRange.ALL
            CUSTOM -> custom ?: TimeRange.ALL
        }
    }
}

enum class RankingCategory(private val ja: String, private val en: String) {
    TRACKS("曲", "Tracks"),
    ARTISTS("アーティスト", "Artists"),
    ALBUMS("アルバム", "Albums"),
    SHOWS("ポッドキャスト", "Podcasts");

    val label: String get() = tr(ja, en)
}

enum class RankingMetric(private val ja: String, private val en: String) {
    PLAYS("回数", "Plays"),
    TIME("時間", "Time");

    val label: String get() = tr(ja, en)
}

sealed interface RankChange {
    data object None : RankChange
    data object New : RankChange
    data object Same : RankChange
    data class Up(val by: Int) : RankChange
    data class Down(val by: Int) : RankChange
}

data class RankedItem(
    val rank: Int,
    val row: RankRow,
    val change: RankChange,
)
