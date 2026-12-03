package com.ryuto.encore.domain.insight

import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.domain.RawQueries
import com.ryuto.encore.domain.StatsRepository
import com.ryuto.encore.domain.str
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

data class TrackHit(val uri: String?, val name: String, val artist: String?, val ts: Long, val count: Int = 0)

/** 再生時刻（UTC ms）をローカル日付に変換するための固定オフセット。 */
class InsightClock(val zone: ZoneId = ZoneId.systemDefault(), val now: Instant = DataTime.instantNow()) {
    val offsetMs: Long = zone.rules.getOffset(now).totalSeconds * 1000L
    val today: LocalDate = now.atZone(zone).toLocalDate()

    fun dayOf(ts: Long): LocalDate = LocalDate.ofEpochDay(Math.floorDiv(ts + offsetMs, DAY_MS))
    fun dateTimeOf(ts: Long): LocalDateTime = LocalDateTime.ofEpochSecond(Math.floorDiv(ts + offsetMs, 1000L), 0, ZoneOffset.UTC)
    fun startOf(day: LocalDate): Long = day.toEpochDay() * DAY_MS - offsetMs
    fun startOfYear(year: Int): Long = startOf(LocalDate.of(year, 1, 1))

    companion object {
        const val DAY_MS = 86_400_000L
    }
}

class InsightContext(
    val q: RawQueries,
    val clock: InsightClock,
    val existing: Set<String>,
) {
    val off: Long get() = clock.offsetMs
    val min: Long get() = StatsRepository.MIN_PLAY_MS

    fun exists(type: InsightType, key: String) = cardId(type, key) in existing

    fun topTracks(where: String, vararg args: Any?, limit: Int = 1): List<TrackHit> = q.rows(
        """
        SELECT trackUri, MAX(trackName), MAX(artistName), MIN(ts), COUNT(*) AS c
        FROM plays
        WHERE kind = 0 AND trackName IS NOT NULL AND msPlayed >= ? AND ($where)
        GROUP BY trackUri
        ORDER BY c DESC, SUM(msPlayed) DESC
        LIMIT $limit
        """,
        min, *args,
    ) { TrackHit(it.str(0), it.getString(1), it.str(2), it.getLong(3), it.getInt(4)) }
}
