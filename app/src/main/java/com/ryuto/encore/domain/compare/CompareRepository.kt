package com.ryuto.encore.domain.compare

import com.ryuto.encore.data.db.PlayDao
import com.ryuto.encore.i18n.tr
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.domain.RawQueries
import com.ryuto.encore.domain.StatsRepository
import com.ryuto.encore.domain.TimeRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

enum class ComparePreset(
    private val labelJa: String, private val labelEn: String,
    private val aJa: String, private val aEn: String,
    private val bJa: String, private val bEn: String,
) {
    MONTH("今月 vs 先月", "This month vs last month", "今月", "This month", "先月", "Last month"),
    YEAR("今年 vs 去年", "This year vs last year", "今年", "This year", "去年", "Last year"),
    WEEK("今週 vs 先週", "This week vs last week", "今週", "This week", "先週", "Last week"),
    CUSTOM("任意", "Custom", "期間A", "Period A", "期間B", "Period B");

    val label: String get() = tr(labelJa, labelEn)
    val labelA: String get() = tr(aJa, aEn)
    val labelB: String get() = tr(bJa, bEn)

    /** 現在側は今日の終わりまで。CUSTOM は null（呼び出し側が指定する）。 */
    fun periods(now: ZonedDateTime): Pair<TimeRange, TimeRange>? {
        val today = now.toLocalDate()
        val zone = now.zone
        fun range(start: LocalDate, endInclusive: LocalDate) = TimeRange.ofDates(start, endInclusive, zone)
        return when (this) {
            MONTH -> {
                val start = today.withDayOfMonth(1)
                range(start, today) to range(start.minusMonths(1), start.minusDays(1))
            }
            YEAR -> {
                val start = today.withDayOfYear(1)
                range(start, today) to range(start.minusYears(1), start.minusDays(1))
            }
            WEEK -> {
                val start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                range(start, today) to range(start.minusWeeks(1), start.minusDays(1))
            }
            CUSTOM -> null
        }
    }
}

enum class CompareCategory(private val ja: String, private val en: String) {
    ARTISTS("アーティスト", "Artists"),
    TRACKS("曲", "Tracks");

    val label: String get() = tr(ja, en)
}

data class CompareSummary(
    val plays: Int,
    val ms: Long,
    val tracks: Int,
    val artists: Int,
    val newArtists: Int,
)

data class Mover(val row: RankRow, val rankA: Int?, val rankB: Int?) {
    val delta: Int get() = if (rankA != null && rankB != null) rankB - rankA else 0
}

data class CompareLists(
    val topA: List<RankRow>,
    val topB: List<RankRow>,
    val risers: List<Mover>,
    val fallers: List<Mover>,
    val onlyA: List<RankRow>,
    val onlyB: List<RankRow>,
)

data class CompareResult(
    val a: CompareSummary,
    val b: CompareSummary,
    val artists: CompareLists,
    val tracks: CompareLists,
    val hoursA: List<Long>,
    val hoursB: List<Long>,
)

class CompareRepository(
    private val q: RawQueries,
    private val dao: PlayDao,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    suspend fun compare(a: TimeRange, b: TimeRange): CompareResult = withContext(Dispatchers.IO) {
        coroutineScope {
            val news = async { newArtists(a, b) }
            val summaryA = async { dao.summary(a.from, a.to, MIN) }
            val summaryB = async { dao.summary(b.from, b.to, MIN) }
            val artists = async { lists(CompareCategory.ARTISTS, a, b) }
            val tracks = async { lists(CompareCategory.TRACKS, a, b) }
            val hoursA = async { hours(a) }
            val hoursB = async { hours(b) }
            val (newA, newB) = news.await()
            val sa = summaryA.await()
            val sb = summaryB.await()
            CompareResult(
                a = CompareSummary(sa.plays, sa.totalMs, sa.tracks, sa.artists, newA),
                b = CompareSummary(sb.plays, sb.totalMs, sb.tracks, sb.artists, newB),
                artists = artists.await(),
                tracks = tracks.await(),
                hoursA = hoursA.await(),
                hoursB = hoursB.await(),
            )
        }
    }

    private suspend fun lists(category: CompareCategory, a: TimeRange, b: TimeRange): CompareLists {
        val listA = top(category, a)
        val listB = top(category, b)
        val rankA = listA.withIndex().associate { it.value.id to it.index + 1 }
        val rankB = listB.withIndex().associate { it.value.id to it.index + 1 }
        val idsA = ids(category, a)
        val idsB = ids(category, b)

        val risers = listA.take(MOVER_WINDOW)
            .mapNotNull { row -> rankB[row.id]?.let { Mover(row, rankA[row.id], it) } }
            .filter { it.delta > 0 }
            .sortedByDescending { it.delta }
            .take(SHOW)
        val fallers = listB.take(MOVER_WINDOW)
            .mapNotNull { row ->
                val ra = rankA[row.id] ?: return@mapNotNull null
                Mover(listA[ra - 1], ra, rankB[row.id])
            }
            .filter { it.delta < 0 }
            .sortedBy { it.delta }
            .take(SHOW)
        return CompareLists(
            topA = listA.take(TOP),
            topB = listB.take(TOP),
            risers = risers,
            fallers = fallers,
            onlyA = listA.filter { it.id !in idsB }.take(SHOW),
            onlyB = listB.filter { it.id !in idsA }.take(SHOW),
        )
    }

    private suspend fun top(category: CompareCategory, range: TimeRange): List<RankRow> = when (category) {
        CompareCategory.ARTISTS -> dao.topArtists(range.from, range.to, false, LIST_LIMIT, MIN)
        CompareCategory.TRACKS -> dao.topTracks(range.from, range.to, false, LIST_LIMIT, MIN)
    }

    private fun ids(category: CompareCategory, range: TimeRange): Set<String> {
        val column = if (category == CompareCategory.ARTISTS) "artistName" else "trackUri"
        return q.rows(
            "SELECT DISTINCT $column FROM plays WHERE kind = 0 AND $column IS NOT NULL AND ts >= ? AND ts < ?",
            range.from, range.to,
        ) { it.getString(0) }.toHashSet()
    }

    private fun newArtists(a: TimeRange, b: TimeRange): Pair<Int, Int> = q.one(
        """
        SELECT COALESCE(SUM(f >= ? AND f < ?), 0), COALESCE(SUM(f >= ? AND f < ?), 0)
        FROM (SELECT MIN(ts) AS f FROM plays WHERE kind = 0 AND artistName IS NOT NULL GROUP BY artistName)
        """,
        a.from, a.to, b.from, b.to,
    ) { it.getInt(0) to it.getInt(1) } ?: (0 to 0)

    private fun hours(range: TimeRange): List<Long> {
        val off = zone.rules.getOffset(Instant.ofEpochMilli(range.from.coerceAtLeast(0))).totalSeconds * 1000L
        val result = LongArray(24)
        q.rows(
            "SELECT ((ts + ?) / 3600000) % 24 AS h, SUM(msPlayed) FROM plays WHERE ts >= ? AND ts < ? GROUP BY h",
            off, range.from, range.to,
        ) { it.getInt(0) to it.getLong(1) }.forEach { (h, ms) -> if (h in 0..23) result[h] = ms }
        return result.toList()
    }

    private companion object {
        const val MIN = StatsRepository.MIN_PLAY_MS
        const val LIST_LIMIT = 300
        const val MOVER_WINDOW = 50
        const val TOP = 5
        const val SHOW = 5
    }
}
