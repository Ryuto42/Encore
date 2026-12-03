package com.ryuto.encore.domain.home

import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.domain.RawQueries
import com.ryuto.encore.domain.StatsRepository
import com.ryuto.encore.domain.insight.InsightClock
import com.ryuto.encore.domain.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

data class PeriodTotal(val currentMs: Long, val previousMs: Long, val plays: Int)

data class TopTrack(val uri: String, val name: String, val artist: String?, val plays: Int, val imageUrl: String?)

data class TopArtist(val name: String, val plays: Int, val imageUrl: String?)

data class CoverArt(val seed: String, val label: String, val imageUrl: String?, val circle: Boolean)

data class RecentTrack(val uri: String, val name: String, val artist: String?, val ts: Long, val imageUrl: String?)

data class Streak(val current: Int, val best: Int)

data class NewArtists(val year: Int, val count: Int, val previousYearCount: Int?)

data class HourProfile(val counts: List<Int>, val peakHour: Int, val recentOnly: Boolean)

data class Heatmap(val start: LocalDate, val weeks: Int, val dailyMs: List<Long>, val today: LocalDate) {
    val activeDays: Int get() = dailyMs.count { it > 0 }
}

data class MonthCompare(val thisMonth: YearMonth, val thisMs: Long, val lastMonth: YearMonth, val lastMs: Long)

data class HomeSnapshot(
    val today: LocalDate,
    val week: PeriodTotal,
    val month: PeriodTotal,
    val topMonth: YearMonth,
    val topTrack: TopTrack?,
    val topArtist: TopArtist?,
    val recent: List<RecentTrack>,
    val streak: Streak,
    val newArtists: NewArtists?,
    val hours: HourProfile?,
    val heatmap: Heatmap,
    val compare: MonthCompare,
    val recapYear: Int,
    val recapMonth: YearMonth,
    val yearArt: List<CoverArt> = emptyList(),
    val monthArt: List<CoverArt> = emptyList(),
)

/** ホームの小さなカード用の集計。重いものも 16 万行で数百 ms 程度なので、まとめて IO で計算する。 */
class HomeRepository(private val q: RawQueries) {

    suspend fun load(): HomeSnapshot = withContext(Dispatchers.IO) {
        val clock = InsightClock(now = DataTime.instant())
        val today = clock.today
        val now = clock.now.toEpochMilli()
        val min = StatsRepository.MIN_PLAY_MS

        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekFrom = clock.startOf(weekStart)
        val elapsed = now - weekFrom
        val prevWeekFrom = clock.startOf(weekStart.minusWeeks(1))
        val (weekMs, weekPlays) = sum(weekFrom, now, min)
        val week = PeriodTotal(weekMs, sum(prevWeekFrom, prevWeekFrom + elapsed, min).first, weekPlays)

        val thisMonth = YearMonth.from(today)
        val lastMonth = thisMonth.minusMonths(1)
        val monthFrom = clock.startOf(thisMonth.atDay(1))
        val lastMonthFrom = clock.startOf(lastMonth.atDay(1))
        val sameDayLastMonth = lastMonth.atDay(today.dayOfMonth.coerceAtMost(lastMonth.lengthOfMonth()))
        val lastMonthSameSpan = clock.startOf(sameDayLastMonth) + (now - clock.startOf(today))
        val (monthMs, monthPlays) = sum(monthFrom, now, min)
        val month = PeriodTotal(monthMs, sum(lastMonthFrom, lastMonthSameSpan, min).first, monthPlays)
        val lastMonthMs = sum(lastMonthFrom, monthFrom, min).first

        val topMonth = if (monthPlays > 0) thisMonth else lastMonth
        val topFrom = clock.startOf(topMonth.atDay(1))
        val topTo = clock.startOf(topMonth.plusMonths(1).atDay(1))

        HomeSnapshot(
            today = today,
            week = week,
            month = month,
            topMonth = topMonth,
            topTrack = topTrack(topFrom, topTo, min),
            topArtist = topArtist(topFrom, topTo, min),
            recent = recent(min),
            streak = streak(clock, min),
            newArtists = newArtists(clock, min),
            hours = hours(clock, now, min),
            heatmap = heatmap(clock, weekStart),
            compare = MonthCompare(thisMonth, monthMs, lastMonth, lastMonthMs),
            recapYear = if (today.monthValue == 1) today.year - 1 else today.year,
            recapMonth = lastMonth,
            yearArt = (if (today.monthValue == 1) today.year - 1 else today.year).let { y ->
                coverArt(clock.startOfYear(y), clock.startOfYear(y + 1), min, artists = 3, tracks = 2)
            },
            monthArt = coverArt(clock.startOf(lastMonth.atDay(1)), clock.startOf(thisMonth.atDay(1)), min, artists = 2, tracks = 1),
        )
    }

    private fun coverArt(from: Long, to: Long, min: Long, artists: Int, tracks: Int): List<CoverArt> {
        val topArtists = q.rows(
            """
            SELECT p.artistName,
                   COALESCE(
                       (SELECT a.imageUrl FROM artist_meta a WHERE a.name = p.artistName AND a.imageUrl IS NOT NULL LIMIT 1),
                       (SELECT m.albumImageUrl FROM track_meta m WHERE m.artistName = p.artistName AND m.albumImageUrl IS NOT NULL LIMIT 1)
                   )
            FROM plays p
            WHERE p.kind = 0 AND p.artistName IS NOT NULL AND p.msPlayed >= ? AND p.ts >= ? AND p.ts < ?
            GROUP BY p.artistName ORDER BY COUNT(*) DESC LIMIT ?
            """.trimIndent(),
            min, from, to, artists,
        ) { CoverArt(it.getString(0), it.getString(0), it.str(1), circle = true) }
        val topTracks = q.rows(
            """
            SELECT p.trackUri, MAX(p.trackName), (SELECT m.albumImageUrl FROM track_meta m WHERE m.trackUri = p.trackUri)
            FROM plays p
            WHERE p.kind = 0 AND p.trackUri IS NOT NULL AND p.msPlayed >= ? AND p.ts >= ? AND p.ts < ?
            GROUP BY p.trackUri ORDER BY COUNT(*) DESC LIMIT ?
            """.trimIndent(),
            min, from, to, tracks,
        ) { CoverArt(it.getString(0), it.str(1).orEmpty(), it.str(2), circle = false) }
        return (0 until maxOf(topArtists.size, topTracks.size)).flatMap { listOfNotNull(topArtists.getOrNull(it), topTracks.getOrNull(it)) }
    }

    private fun sum(from: Long, to: Long, min: Long): Pair<Long, Int> = q.one(
        "SELECT COALESCE(SUM(msPlayed), 0), COALESCE(SUM(msPlayed >= ?), 0) FROM plays WHERE ts >= ? AND ts < ?",
        min, from, to,
    ) { it.getLong(0) to it.getInt(1) } ?: (0L to 0)

    private fun topTrack(from: Long, to: Long, min: Long): TopTrack? = q.one(
        """
        SELECT p.trackUri, MAX(p.trackName), MAX(p.artistName), COUNT(*) AS c,
               (SELECT m.albumImageUrl FROM track_meta m WHERE m.trackUri = p.trackUri)
        FROM plays p
        WHERE p.kind = 0 AND p.trackUri IS NOT NULL AND p.trackName IS NOT NULL AND p.msPlayed >= ? AND p.ts >= ? AND p.ts < ?
        GROUP BY p.trackUri ORDER BY c DESC, SUM(p.msPlayed) DESC LIMIT 1
        """,
        min, from, to,
    ) { TopTrack(it.getString(0), it.getString(1), it.str(2), it.getInt(3), it.str(4)) }

    private fun topArtist(from: Long, to: Long, min: Long): TopArtist? = q.one(
        """
        SELECT p.artistName, COUNT(*) AS c,
               (SELECT a.imageUrl FROM artist_meta a WHERE a.name = p.artistName AND a.imageUrl IS NOT NULL LIMIT 1)
        FROM plays p
        WHERE p.kind = 0 AND p.artistName IS NOT NULL AND p.msPlayed >= ? AND p.ts >= ? AND p.ts < ?
        GROUP BY p.artistName ORDER BY c DESC, SUM(p.msPlayed) DESC LIMIT 1
        """,
        min, from, to,
    ) { TopArtist(it.getString(0), it.getInt(1), it.str(2)) }

    private fun recent(min: Long): List<RecentTrack> = q.rows(
        """
        SELECT p.trackUri, p.trackName, p.artistName, p.ts, m.albumImageUrl
        FROM plays p LEFT JOIN track_meta m ON m.trackUri = p.trackUri
        WHERE p.kind = 0 AND p.trackUri IS NOT NULL AND p.trackName IS NOT NULL AND p.msPlayed >= ?
        ORDER BY p.ts DESC LIMIT 80
        """,
        min,
    ) { RecentTrack(it.getString(0), it.getString(1), it.str(2), it.getLong(3), it.str(4)) }
        .distinctBy { it.uri }
        .take(RECENT_COUNT)

    private fun streak(clock: InsightClock, min: Long): Streak {
        val days = q.rows("SELECT DISTINCT (ts + ?) / 86400000 AS d FROM plays WHERE msPlayed >= ? ORDER BY d", clock.offsetMs, min) { it.getLong(0) }
        if (days.isEmpty()) return Streak(0, 0)
        var best = 1
        var run = 1
        for (i in 1 until days.size) {
            run = if (days[i] == days[i - 1] + 1) run + 1 else 1
            if (run > best) best = run
        }
        // 今日まだ聴いていなくても、昨日まで続いていれば継続中とみなす
        val todayNum = clock.today.toEpochDay()
        val current = if (days.last() >= todayNum - 1) run else 0
        return Streak(current, best)
    }

    private fun newArtists(clock: InsightClock, min: Long): NewArtists? {
        val byYear = q.rows(
            """
            SELECT CAST(strftime('%Y', (f + ?) / 1000, 'unixepoch') AS INTEGER) AS y, COUNT(*) FROM (
                SELECT MIN(ts) AS f FROM plays
                WHERE kind = 0 AND artistName IS NOT NULL AND msPlayed >= ?
                GROUP BY artistName
            ) GROUP BY y
            """,
            clock.offsetMs, min,
        ) { it.getInt(0) to it.getInt(1) }.toMap()
        if (byYear.isEmpty()) return null
        val year = clock.today.year
        val firstYear = byYear.keys.min()
        return NewArtists(year, byYear[year] ?: 0, if (year - 1 > firstYear) byYear[year - 1] ?: 0 else null)
    }

    private fun hours(clock: InsightClock, now: Long, min: Long): HourProfile? {
        fun load(from: Long): IntArray {
            val counts = IntArray(24)
            q.forEach(
                "SELECT ((ts + ?) % 86400000) / 3600000 AS h, COUNT(*) FROM plays WHERE ts >= ? AND msPlayed >= ? GROUP BY h",
                clock.offsetMs, from, min,
            ) { c -> c.getInt(0).takeIf { it in 0..23 }?.let { counts[it] = c.getInt(1) } }
            return counts
        }
        var recentOnly = true
        var counts = load(now - 365L * InsightClock.DAY_MS)
        if (counts.sum() < 200) {
            recentOnly = false
            counts = load(0L)
        }
        if (counts.sum() == 0) return null
        val peak = counts.indices.maxBy { counts[it] }
        return HourProfile(counts.toList(), peak, recentOnly)
    }

    private fun heatmap(clock: InsightClock, weekStart: LocalDate): Heatmap {
        val start = weekStart.minusWeeks(HEATMAP_WEEKS - 1L)
        val totalDays = HEATMAP_WEEKS * 7
        val daily = LongArray(totalDays)
        val base = start.toEpochDay()
        q.forEach(
            "SELECT (ts + ?) / 86400000 AS d, SUM(msPlayed) FROM plays WHERE ts >= ? GROUP BY d",
            clock.offsetMs, clock.startOf(start),
        ) { c ->
            val i = (c.getLong(0) - base).toInt()
            if (i in 0 until totalDays) daily[i] = c.getLong(1)
        }
        return Heatmap(start, HEATMAP_WEEKS, daily.toList(), clock.today)
    }

    companion object {
        const val RECENT_COUNT = 15
        const val HEATMAP_WEEKS = 17
    }
}
