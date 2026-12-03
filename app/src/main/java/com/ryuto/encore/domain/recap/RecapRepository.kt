package com.ryuto.encore.domain.recap

import android.database.Cursor
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.domain.RawQueries
import com.ryuto.encore.domain.StatsRepository
import com.ryuto.encore.domain.str
import com.ryuto.encore.domain.TimeRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 年間／月間リキャップの集計。曲（kind = 0）だけを対象にし、30 秒以上を 1 回と数える。 */
class RecapRepository(
    private val q: RawQueries,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val min = StatsRepository.MIN_PLAY_MS

    suspend fun years(): List<RecapYear> = withContext(Dispatchers.IO) {
        val off = offsetAt(Instant.now())
        val months = topByBucket("%Y-%m", off).mapNotNull { b ->
            val (y, m) = b.key.split('-').map { it.toIntOrNull() ?: return@mapNotNull null }
            RecapMonth(y, m, b.plays, b.totalMs, b.artist, b.artist?.let(::artistImage))
        }.groupBy { it.year }
        topByBucket("%Y", off).mapNotNull { b ->
            val year = b.key.toIntOrNull() ?: return@mapNotNull null
            RecapYear(
                year = year,
                plays = b.plays,
                totalMs = b.totalMs,
                topArtist = b.artist,
                topArtistImage = b.artist?.let(::artistImage),
                months = months[year].orEmpty().sortedBy { it.month },
            )
        }.sortedByDescending { it.year }
    }

    suspend fun recap(year: Int, month: Int?): Recap = withContext(Dispatchers.IO) {
        val period = RecapPeriod(year, month)
        val range = period.range(zone)
        val off = offsetAt(Instant.ofEpochMilli(range.from))
        val totals = totals(range, off)
        val prevRange = period.previous().range(zone)
        val prevMs = q.long("SELECT COALESCE(SUM(msPlayed), 0) FROM plays WHERE kind = 0 AND ts >= ? AND ts < ?", prevRange.from, prevRange.to)
        val artists = topArtists(range, 12)
        Recap(
            period = period,
            totals = totals,
            previousTotalMs = prevMs.takeIf { it > 0 },
            topArtists = artists.take(5),
            topTracks = topTracks(range, 10),
            topAlbums = topAlbums(range, 5),
            newArtists = newArtists(range),
            topDay = topDay(range, off),
            monthlyMs = if (month == null) monthly(range, off) else null,
            hourlyMs = hourly(range, off),
            genres = genres(range, totals.plays),
            milestones = milestones(range, artists),
        )
    }

    private data class Bucket(val key: String, val plays: Int, val totalMs: Long, val artist: String?)

    private fun topByBucket(format: String, off: Long): List<Bucket> = q.rows(
        """
        SELECT b, artistName, tc, tms FROM (
            SELECT b, artistName,
                   ROW_NUMBER() OVER (PARTITION BY b ORDER BY (artistName IS NULL), c DESC, ms DESC) AS rn,
                   SUM(c) OVER (PARTITION BY b) AS tc,
                   SUM(ms) OVER (PARTITION BY b) AS tms
            FROM (
                SELECT strftime('$format', (ts + ?) / 1000, 'unixepoch') AS b, artistName,
                       SUM(msPlayed >= ?) AS c, SUM(msPlayed) AS ms
                FROM plays WHERE kind = 0
                GROUP BY b, artistName
            )
        )
        WHERE rn = 1 AND tc > 0
        ORDER BY b
        """,
        off, min,
    ) { Bucket(it.getString(0), it.getInt(2), it.getLong(3), it.str(1)) }

    private fun totals(range: TimeRange, off: Long): RecapTotals = q.one(
        """
        SELECT COALESCE(SUM(msPlayed >= ?), 0), COALESCE(SUM(msPlayed), 0),
               COUNT(DISTINCT trackUri), COUNT(DISTINCT artistName),
               COUNT(DISTINCT artistName || char(1) || albumName),
               COUNT(DISTINCT (ts + ?) / $DAY_MS)
        FROM plays WHERE kind = 0 AND ts >= ? AND ts < ?
        """,
        min, off, range.from, range.to,
    ) { RecapTotals(it.getInt(0), it.getLong(1), it.getInt(2), it.getInt(3), it.getInt(4), it.getInt(5)) }
        ?: RecapTotals(0, 0, 0, 0, 0, 0)

    private fun topTracks(range: TimeRange, limit: Int): List<RankRow> = q.rows(
        """
        SELECT r.id, r.title, r.subtitle, r.plays, r.totalMs, 0,
               (SELECT m.albumImageUrl FROM track_meta m WHERE m.trackUri = r.id)
        FROM (
            SELECT COALESCE(trackUri, trackName) AS id, COALESCE(MAX(trackName), '') AS title,
                   MAX(artistName) AS subtitle, SUM(msPlayed >= ?) AS plays, SUM(msPlayed) AS totalMs
            FROM plays
            WHERE kind = 0 AND ts >= ? AND ts < ? AND COALESCE(trackUri, trackName) IS NOT NULL
            GROUP BY COALESCE(trackUri, trackName)
            HAVING plays > 0
            ORDER BY plays DESC, totalMs DESC
            LIMIT $limit
        ) r
        ORDER BY r.plays DESC, r.totalMs DESC
        """,
        min, range.from, range.to, map = ::rankRow,
    )

    private fun topArtists(range: TimeRange, limit: Int): List<RankRow> = q.rows(
        """
        SELECT r.id, r.id, NULL, r.plays, r.totalMs, r.extra, ${artistImageSql("r.id")}
        FROM (
            SELECT artistName AS id, SUM(msPlayed >= ?) AS plays, SUM(msPlayed) AS totalMs,
                   COUNT(DISTINCT trackUri) AS extra
            FROM plays
            WHERE kind = 0 AND artistName IS NOT NULL AND ts >= ? AND ts < ?
            GROUP BY artistName
            HAVING plays > 0
            ORDER BY plays DESC, totalMs DESC
            LIMIT $limit
        ) r
        ORDER BY r.plays DESC, r.totalMs DESC
        """,
        min, range.from, range.to, map = ::rankRow,
    )

    private fun topAlbums(range: TimeRange, limit: Int): List<RankRow> = q.rows(
        """
        SELECT r.id, r.title, r.subtitle, r.plays, r.totalMs, r.extra,
               COALESCE(
                   (SELECT m.albumImageUrl FROM track_meta m WHERE m.trackUri = r.anyTrack),
                   (SELECT m.albumImageUrl FROM track_meta m
                    WHERE m.artistName = r.subtitle AND m.albumName = r.title AND m.albumImageUrl IS NOT NULL LIMIT 1)
               )
        FROM (
            SELECT artistName || char(1) || albumName AS id, albumName AS title, artistName AS subtitle,
                   SUM(msPlayed >= ?) AS plays, SUM(msPlayed) AS totalMs,
                   COUNT(DISTINCT trackUri) AS extra, MAX(trackUri) AS anyTrack
            FROM plays
            WHERE kind = 0 AND albumName IS NOT NULL AND artistName IS NOT NULL AND ts >= ? AND ts < ?
            GROUP BY artistName, albumName
            HAVING plays > 0
            ORDER BY plays DESC, totalMs DESC
            LIMIT $limit
        ) r
        ORDER BY r.plays DESC, r.totalMs DESC
        """,
        min, range.from, range.to, map = ::rankRow,
    )

    private fun newArtists(range: TimeRange): RecapNewArtists? {
        val firstTs = q.long("SELECT COALESCE(MIN(ts), 0) FROM plays WHERE kind = 0")
        if (firstTs == 0L || firstTs >= range.from) return null
        val all = q.rows(
            """
            SELECT p.artistName, SUM(p.msPlayed >= ?) AS c, SUM(p.msPlayed) AS ms, MIN(p.ts),
                   COUNT(DISTINCT p.trackUri)
            FROM plays p
            WHERE p.kind = 0 AND p.artistName IS NOT NULL AND p.ts >= ? AND p.ts < ?
                  AND p.artistName NOT IN (SELECT artistName FROM plays WHERE kind = 0 AND ts < ? AND artistName IS NOT NULL)
            GROUP BY p.artistName
            HAVING c > 0
            ORDER BY c DESC, ms DESC
            """,
            min, range.from, range.to, range.from,
        ) { c ->
            val name = c.getString(0)
            RecapNewArtist(RankRow(name, name, null, c.getInt(1), c.getLong(2), c.getInt(4), null), c.getLong(3))
        }
        if (all.isEmpty()) return null
        val top = all.take(5).map { it.copy(row = it.row.copy(imageUrl = artistImage(it.row.id))) }
        return RecapNewArtists(all.size, top)
    }

    private fun topDay(range: TimeRange, off: Long): RecapTopDay? {
        val day = q.one(
            """
            SELECT (ts + ?) / $DAY_MS AS d, SUM(msPlayed >= ?) AS c, SUM(msPlayed) AS ms
            FROM plays WHERE kind = 0 AND ts >= ? AND ts < ?
            GROUP BY d ORDER BY ms DESC LIMIT 1
            """,
            off, min, range.from, range.to,
        ) { Triple(it.getLong(0), it.getInt(1), it.getLong(2)) } ?: return null
        if (day.second <= 0) return null
        val dayStart = day.first * DAY_MS - off
        return RecapTopDay(
            date = LocalDate.ofEpochDay(day.first),
            plays = day.second,
            totalMs = day.third,
            topTracks = topTracks(TimeRange(dayStart, dayStart + DAY_MS), 3),
        )
    }

    private fun monthly(range: TimeRange, off: Long): List<Long> {
        val values = LongArray(12)
        q.rows(
            """
            SELECT CAST(strftime('%m', (ts + ?) / 1000, 'unixepoch') AS INTEGER) AS m, SUM(msPlayed)
            FROM plays WHERE kind = 0 AND ts >= ? AND ts < ?
            GROUP BY m
            """,
            off, range.from, range.to,
        ) { it.getInt(0) to it.getLong(1) }.forEach { (m, ms) -> if (m in 1..12) values[m - 1] = ms }
        return values.toList()
    }

    private fun hourly(range: TimeRange, off: Long): List<Long> {
        val values = LongArray(24)
        q.rows(
            """
            SELECT ((ts + ?) / 3600000) % 24 AS h, SUM(msPlayed)
            FROM plays WHERE kind = 0 AND ts >= ? AND ts < ?
            GROUP BY h
            """,
            off, range.from, range.to,
        ) { it.getInt(0) to it.getLong(1) }.forEach { (h, ms) -> if (h in 0..23) values[h] = ms }
        return values.toList()
    }

    // genresCsv があるアーティストの再生回数をジャンルに配分する。補完済みの割合が低いときは出さない
    private fun genres(range: TimeRange, totalPlays: Int): List<RecapGenre> {
        if (totalPlays <= 0) return emptyList()
        val weights = HashMap<String, Double>()
        var covered = 0
        q.rows(
            """
            SELECT r.c, (SELECT a.genresCsv FROM artist_meta a
                         WHERE a.name = r.artistName AND a.genresCsv IS NOT NULL AND a.genresCsv != '' LIMIT 1)
            FROM (
                SELECT artistName, SUM(msPlayed >= ?) AS c
                FROM plays WHERE kind = 0 AND artistName IS NOT NULL AND ts >= ? AND ts < ?
                GROUP BY artistName HAVING c > 0
            ) r
            """,
            min, range.from, range.to,
        ) { it.getInt(0) to it.str(1) }.forEach { (count, csv) ->
            val genres = csv?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            if (genres.isEmpty()) return@forEach
            covered += count
            genres.forEach { g -> weights[g] = (weights[g] ?: 0.0) + count.toDouble() / genres.size }
        }
        if (covered < totalPlays * 0.15 || weights.size < 3) return emptyList()
        val sum = weights.values.sum()
        return weights.entries.sortedByDescending { it.value }.take(5)
            .map { RecapGenre(it.key, (it.value / sum).toFloat()) }
    }

    private fun milestones(range: TimeRange, topArtists: List<RankRow>): List<RecapMilestone> {
        val result = mutableListOf<RecapMilestone>()
        val before = q.long("SELECT COUNT(*) FROM plays WHERE kind = 0 AND msPlayed >= ? AND ts < ?", min, range.from)
        val after = q.long("SELECT COUNT(*) FROM plays WHERE kind = 0 AND msPlayed >= ? AND ts < ?", min, range.to)
        TOTAL_THRESHOLDS.filter { it in (before + 1)..after }.takeLast(2).reversed().forEach { n ->
            q.one(
                """
                SELECT ts, trackUri, trackName, artistName,
                       (SELECT m.albumImageUrl FROM track_meta m WHERE m.trackUri = plays.trackUri)
                FROM plays WHERE kind = 0 AND msPlayed >= ?
                ORDER BY ts LIMIT 1 OFFSET ?
                """,
                min, n - 1,
            ) { RecapMilestone.TotalPlays(n.toInt(), it.getLong(0), it.str(1), it.str(2), it.str(3), it.str(4)) }
                ?.let(result::add)
        }
        for (artist in topArtists) {
            if (result.size >= 4) break
            val name = artist.id
            val prior = q.long(
                "SELECT COUNT(*) FROM plays WHERE artistName = ? AND kind = 0 AND msPlayed >= ? AND ts < ?",
                name, min, range.from,
            )
            val n = ARTIST_THRESHOLDS.filter { it in (prior + 1)..(prior + artist.plays) }.maxOrNull() ?: continue
            val ts = q.one(
                "SELECT ts FROM plays WHERE artistName = ? AND kind = 0 AND msPlayed >= ? ORDER BY ts LIMIT 1 OFFSET ?",
                name, min, n - 1,
            ) { it.getLong(0) } ?: continue
            result += RecapMilestone.ArtistPlays(name, n.toInt(), ts, artist.imageUrl)
        }
        return result
    }

    private fun artistImage(name: String): String? = q.one("SELECT ${artistImageSql("?")}", name, name) { it.str(0) }

    private fun offsetAt(instant: Instant): Long = zone.rules.getOffset(instant).totalSeconds * 1000L

    private fun rankRow(c: Cursor) = RankRow(
        id = c.getString(0),
        title = c.getString(1),
        subtitle = c.str(2),
        plays = c.getInt(3),
        totalMs = c.getLong(4),
        extra = c.getInt(5),
        imageUrl = c.str(6),
    )

    private companion object {
        const val DAY_MS = 86_400_000L
        val TOTAL_THRESHOLDS = listOf(1_000L, 5_000L, 10_000L, 25_000L, 50_000L, 75_000L) +
            (100_000L..1_000_000L step 25_000L).toList()
        val ARTIST_THRESHOLDS = listOf(100L, 250L, 500L, 1_000L, 2_000L, 3_000L, 5_000L, 10_000L)

        // 名前はプレースホルダ（?）か列名。? のときは引数を 2 回渡す
        fun artistImageSql(name: String) = """
            COALESCE(
                (SELECT a.imageUrl FROM track_meta m JOIN artist_meta a ON a.artistId = m.artistId
                 WHERE m.artistName = $name AND a.imageUrl IS NOT NULL LIMIT 1),
                (SELECT a.imageUrl FROM artist_meta a WHERE a.name = $name AND a.imageUrl IS NOT NULL LIMIT 1)
            )
        """
    }
}
