package com.ryuto.encore.domain.recap

import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.i18n.tr
import com.ryuto.encore.i18n.Lang
import com.ryuto.encore.domain.TimeRange
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** month が null なら年間。範囲は端末のタイムゾーンの暦年／暦月。 */
data class RecapPeriod(val year: Int, val month: Int?) {
    val isYear: Boolean get() = month == null
    val label: String get() = if (Lang.isEnglish) {
        if (month == null) "$year" else "${java.time.Month.of(month).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.US)} $year"
    } else {
        if (month == null) "${year}年" else "${year}年${month}月"
    }

    val start: LocalDate get() = LocalDate.of(year, month ?: 1, 1)
    val endExclusive: LocalDate get() = if (month == null) start.plusYears(1) else start.plusMonths(1)

    fun range(zone: ZoneId): TimeRange = TimeRange(
        from = start.atStartOfDay(zone).toInstant().toEpochMilli(),
        to = endExclusive.atStartOfDay(zone).toInstant().toEpochMilli(),
    )

    fun previous(): RecapPeriod = if (month == null) {
        RecapPeriod(year - 1, null)
    } else {
        YearMonth.of(year, month).minusMonths(1).let { RecapPeriod(it.year, it.monthValue) }
    }
}

data class RecapMonth(
    val year: Int,
    val month: Int,
    val plays: Int,
    val totalMs: Long,
    val topArtist: String?,
    val topArtistImage: String?,
)

data class RecapYear(
    val year: Int,
    val plays: Int,
    val totalMs: Long,
    val topArtist: String?,
    val topArtistImage: String?,
    val months: List<RecapMonth>,
)

data class RecapTotals(
    val plays: Int,
    val totalMs: Long,
    val tracks: Int,
    val artists: Int,
    val albums: Int,
    val days: Int,
)

data class RecapNewArtist(val row: RankRow, val firstTs: Long)

data class RecapNewArtists(val count: Int, val top: List<RecapNewArtist>)

data class RecapTopDay(val date: LocalDate, val plays: Int, val totalMs: Long, val topTracks: List<RankRow>)

enum class DayPart(private val ja: String, private val en: String, val hours: Set<Int>) {
    MORNING("朝", "Morning", (5..10).toSet()),
    DAYTIME("昼", "Daytime", (11..16).toSet()),
    NIGHT("夜", "Evening", (17..22).toSet()),
    LATE_NIGHT("深夜", "Late night", setOf(23, 0, 1, 2, 3, 4));

    val label: String get() = tr(ja, en)

    companion object {
        fun of(hour: Int): DayPart = entries.first { hour in it.hours }
    }
}

data class RecapGenre(val name: String, val share: Float)

sealed interface RecapMilestone {
    val ts: Long

    data class TotalPlays(
        val count: Int,
        override val ts: Long,
        val trackUri: String?,
        val trackName: String?,
        val artistName: String?,
        val imageUrl: String?,
    ) : RecapMilestone

    data class ArtistPlays(
        val artist: String,
        val count: Int,
        override val ts: Long,
        val imageUrl: String?,
    ) : RecapMilestone
}

data class Recap(
    val period: RecapPeriod,
    val totals: RecapTotals,
    val previousTotalMs: Long?,
    val topArtists: List<RankRow>,
    val topTracks: List<RankRow>,
    val topAlbums: List<RankRow>,
    /** データの始まりを含む期間では「初めて」が判定できないので null。 */
    val newArtists: RecapNewArtists?,
    val topDay: RecapTopDay?,
    val monthlyMs: List<Long>?,
    val hourlyMs: List<Long>,
    val genres: List<RecapGenre>,
    val milestones: List<RecapMilestone>,
)
