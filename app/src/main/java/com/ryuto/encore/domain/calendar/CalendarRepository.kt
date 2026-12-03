package com.ryuto.encore.domain.calendar

import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.i18n.tr
import com.ryuto.encore.domain.RawQueries
import com.ryuto.encore.domain.StatsRepository
import com.ryuto.encore.domain.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class CalendarMetric(private val ja: String, private val en: String) {
    TIME("再生時間", "Time"),
    PLAYS("再生回数", "Plays");

    val label: String get() = tr(ja, en)
}

data class DayValue(val plays: Int, val ms: Long) {
    val active: Boolean get() = plays > 0
    fun of(metric: CalendarMetric): Double = if (metric == CalendarMetric.TIME) ms.toDouble() else plays.toDouble()
}

data class CalendarYear(
    val year: Int,
    val days: Map<LocalDate, DayValue>,
    /** 平均の分母にする日の範囲（データの最初の日〜今日をその年に切り詰めたもの）。 */
    val coveredFrom: LocalDate?,
    val coveredTo: LocalDate?,
)

data class Streak(val start: LocalDate, val end: LocalDate) {
    val days: Int get() = (ChronoUnit.DAYS.between(start, end) + 1).toInt()
}

data class YearStats(
    val totalPlays: Int,
    val totalMs: Long,
    val activeDays: Int,
    val longestStreak: Streak?,
    val bestDay: Pair<LocalDate, DayValue>?,
    val weekdayAverages: List<Double>,
)

data class DayTrack(val uri: String?, val name: String, val artist: String?, val plays: Int, val ms: Long, val imageUrl: String?)

data class DayMoment(val name: String, val artist: String?, val startedAt: Long, val trackUri: String?)

data class DeviceShare(val device: String, val plays: Int, val ms: Long)

data class DayDetail(
    val date: LocalDate,
    val total: DayValue,
    val distinctTracks: Int,
    val topTracks: List<DayTrack>,
    val first: DayMoment?,
    val last: DayMoment?,
    val devices: List<DeviceShare>,
)

/** 日単位の集計。日付は端末のタイムゾーンの現在のオフセットで区切る。 */
class CalendarRepository(private val q: RawQueries, private val zone: ZoneId = ZoneId.systemDefault()) {

    private val offsetMs: Long get() = zone.rules.getOffset(Instant.now()).totalSeconds * 1000L

    suspend fun years(): List<Int> = withContext(Dispatchers.IO) {
        val bounds = q.one("SELECT MIN(ts), MAX(ts) FROM plays") { c ->
            if (c.isNull(0)) null else c.getLong(0) to c.getLong(1)
        } ?: return@withContext emptyList()
        val first = dayOf(bounds.first).year
        val last = maxOf(dayOf(bounds.second).year, first)
        (first..last).toList()
    }

    suspend fun year(year: Int): CalendarYear = withContext(Dispatchers.IO) {
        val start = LocalDate.of(year, 1, 1)
        val end = start.plusYears(1)
        val days = daily(start, end)
        val dataFirst = q.one("SELECT MIN(ts) FROM plays") { c -> if (c.isNull(0)) null else dayOf(c.getLong(0)) }
        val today = DataTime.zoned().withZoneSameInstant(zone).toLocalDate()
        val from = listOfNotNull(start, dataFirst).max()
        val to = minOf(end.minusDays(1), today)
        CalendarYear(year, days, from.takeIf { !it.isAfter(to) }, to.takeIf { !from.isAfter(it) })
    }

    suspend fun day(date: LocalDate): DayDetail = withContext(Dispatchers.IO) {
        val from = startOf(date)
        val to = startOf(date.plusDays(1))
        val total = q.one(
            """
            SELECT COALESCE(SUM(msPlayed >= ?), 0), COALESCE(SUM(msPlayed), 0), COUNT(DISTINCT trackUri)
            FROM plays WHERE ts >= ? AND ts < ?
            """,
            MIN, from, to,
        ) { DayValue(it.getInt(0), it.getLong(1)) to it.getInt(2) } ?: (DayValue(0, 0) to 0)

        val top = q.rows(
            """
            SELECT r.trackUri, r.name, r.artist, r.plays, r.ms,
                   (SELECT m.albumImageUrl FROM track_meta m WHERE m.trackUri = r.trackUri)
            FROM (
                SELECT trackUri, MAX(trackName) AS name, MAX(artistName) AS artist,
                       SUM(msPlayed >= ?) AS plays, SUM(msPlayed) AS ms
                FROM plays
                WHERE kind = 0 AND trackName IS NOT NULL AND ts >= ? AND ts < ?
                GROUP BY trackUri
                ORDER BY plays DESC, ms DESC
                LIMIT 5
            ) r
            """,
            MIN, from, to,
        ) { DayTrack(it.str(0), it.getString(1), it.str(2), it.getInt(3), it.getLong(4), it.str(5)) }

        fun moment(order: String) = q.one(
            """
            SELECT COALESCE(trackName, episodeName, '—'), COALESCE(artistName, showName), ts - msPlayed, trackUri
            FROM plays WHERE ts >= ? AND ts < ?
            ORDER BY ts $order LIMIT 1
            """,
            from, to,
        ) { DayMoment(it.getString(0), it.str(1), it.getLong(2), it.str(3)) }

        val devices = q.rows(
            """
            SELECT device, SUM(msPlayed >= ?), SUM(msPlayed)
            FROM plays WHERE ts >= ? AND ts < ?
            GROUP BY device ORDER BY SUM(msPlayed) DESC
            """,
            MIN, from, to,
        ) { DeviceShare(it.getString(0), it.getInt(1), it.getLong(2)) }

        DayDetail(date, total.first, total.second, top, moment("ASC"), moment("DESC"), devices)
    }

    private fun daily(start: LocalDate, endExclusive: LocalDate): Map<LocalDate, DayValue> {
        val off = offsetMs
        val result = HashMap<LocalDate, DayValue>()
        q.rows(
            """
            SELECT (ts + ?) / $DAY_MS AS d, SUM(msPlayed >= ?), SUM(msPlayed)
            FROM plays WHERE ts >= ? AND ts < ?
            GROUP BY d
            """,
            off, MIN, startOf(start), startOf(endExclusive),
        ) { c -> LocalDate.ofEpochDay(c.getLong(0)) to DayValue(c.getInt(1), c.getLong(2)) }
            .forEach { (d, v) -> result[d] = v }
        return result
    }

    private fun startOf(date: LocalDate): Long = date.toEpochDay() * DAY_MS - offsetMs

    private fun dayOf(ts: Long): LocalDate = LocalDate.ofEpochDay(Math.floorDiv(ts + offsetMs, DAY_MS))

    companion object {
        private const val DAY_MS = 86_400_000L
        private const val MIN = StatsRepository.MIN_PLAY_MS

        fun stats(year: CalendarYear, metric: CalendarMetric): YearStats {
            val active = year.days.filterValues { it.active }
            var longest: Streak? = null
            var runStart: LocalDate? = null
            var prev: LocalDate? = null
            for (d in active.keys.sorted()) {
                runStart = if (prev != null && prev.plusDays(1) == d) runStart else d
                val streak = Streak(runStart!!, d)
                if (longest == null || streak.days > longest.days) longest = streak
                prev = d
            }
            val best = year.days.entries.filter { it.value.active }.maxByOrNull { it.value.of(metric) }?.toPair()

            val sums = DoubleArray(7)
            val counts = IntArray(7)
            val from = year.coveredFrom
            val to = year.coveredTo
            if (from != null && to != null) {
                var d: LocalDate = from
                while (!d.isAfter(to)) {
                    val index = d.dayOfWeek.value % 7
                    sums[index] += year.days[d]?.of(metric) ?: 0.0
                    counts[index]++
                    d = d.plusDays(1)
                }
            }
            return YearStats(
                totalPlays = year.days.values.sumOf { it.plays },
                totalMs = year.days.values.sumOf { it.ms },
                activeDays = active.size,
                longestStreak = longest,
                bestDay = best,
                weekdayAverages = (0..6).map { if (counts[it] == 0) 0.0 else sums[it] / counts[it] },
            )
        }
    }
}
