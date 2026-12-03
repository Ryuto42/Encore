package com.ryuto.encore.domain.detail

import com.ryuto.encore.i18n.tr
import android.net.Uri
import androidx.sqlite.db.SimpleSQLiteQuery
import com.ryuto.encore.data.db.EpisodeRow
import com.ryuto.encore.data.db.PlayEntity
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.data.db.SearchDao
import com.ryuto.encore.data.spotify.isSpotifyId
import com.ryuto.encore.data.spotify.spotifyIdOf
import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.domain.RankingPeriod
import com.ryuto.encore.domain.StatsRepository.Companion.MIN_PLAY_MS
import java.time.YearMonth
import java.time.ZonedDateTime

data class DetailHeader(
    val title: String,
    val artistName: String?,
    val albumName: String?,
    val imageUrl: String?,
    val spotifyUri: String,
    val webUrl: String,
)

data class DetailSummary(
    val plays: Int,
    val totalMs: Long,
    val firstTs: Long?,
    val lastTs: Long?,
    val skipRate: Float?,
    val items: Int,
)

data class FirstListen(
    val play: PlayEntity,
    val before: List<PlayEntity>,
    val after: List<PlayEntity>,
)

data class PeriodRank(val period: RankingPeriod, val rank: Int?, val total: Int)

data class MonthCount(val month: YearMonth, val plays: Int)

class DetailRepository(private val dao: SearchDao) {

    private class Where(val sql: String, val args: List<Any>)

    // 16万行に対して必ずインデックスが効く条件を先頭に置く。+p.kind は kind 側のインデックスを使わせないため
    private fun where(target: DetailTarget): Where = when (target) {
        is DetailTarget.Track -> Where("p.trackUri = ?", listOf(target.uri))
        is DetailTarget.Artist -> Where("p.artistName = ? AND +p.kind = 0", listOf(target.name))
        is DetailTarget.Album -> Where("p.artistName = ? AND p.albumName = ? AND +p.kind = 0", listOf(target.artist, target.album))
        is DetailTarget.Show -> Where("p.kind IN (1, 2) AND p.showName = ?", listOf(target.name))
    }

    private fun query(sql: String, args: List<Any>) = SimpleSQLiteQuery(sql, args.toTypedArray())

    suspend fun header(target: DetailTarget): DetailHeader {
        val w = where(target)
        val row = dao.header(
            query(
                """
                SELECT MAX(p.trackName) AS trackName, MAX(p.artistName) AS artistName, MAX(p.albumName) AS albumName,
                       MAX(p.showName) AS showName, MAX(m.albumImageUrl) AS albumImageUrl, MAX(m.albumId) AS albumId,
                       MAX(m.artistId) AS artistId, MAX(m.releaseDate) AS releaseDate
                FROM plays p LEFT JOIN track_meta m ON m.trackUri = p.trackUri
                WHERE ${w.sql}
                """.trimIndent(),
                w.args,
            ),
        )
        return when (target) {
            is DetailTarget.Track -> {
                // 取り込んだファイルの値をそのまま Intent に渡さない（Spotify の曲 ID の形のときだけ直接開く）
                val id = spotifyIdOf(target.uri, "track")
                val title = row.trackName ?: tr("不明な曲", "Unknown song")
                val query = listOfNotNull(row.trackName, row.artistName).joinToString(" ").ifBlank { title }
                DetailHeader(
                    title = title,
                    artistName = row.artistName,
                    albumName = row.albumName,
                    imageUrl = row.albumImageUrl,
                    spotifyUri = id?.let { "spotify:track:$it" } ?: searchUri(query),
                    webUrl = id?.let { "https://open.spotify.com/track/$it" } ?: searchWebUrl(query),
                )
            }
            is DetailTarget.Artist -> {
                val artistId = row.artistId?.takeIf(::isSpotifyId)
                val image = dao.artistImage(row.artistId, target.name) ?: dao.artistImageViaTracks(target.name)
                DetailHeader(
                    title = target.name,
                    artistName = null,
                    albumName = null,
                    imageUrl = image,
                    spotifyUri = artistId?.let { "spotify:artist:$it" } ?: searchUri(target.name),
                    webUrl = artistId?.let { "https://open.spotify.com/artist/$it" } ?: searchWebUrl(target.name),
                )
            }
            is DetailTarget.Album -> DetailHeader(
                title = target.album,
                artistName = target.artist,
                albumName = null,
                imageUrl = row.albumImageUrl,
                spotifyUri = row.albumId?.takeIf(::isSpotifyId)?.let { "spotify:album:$it" } ?: searchUri("${target.album} ${target.artist}"),
                webUrl = row.albumId?.takeIf(::isSpotifyId)?.let { "https://open.spotify.com/album/$it" } ?: searchWebUrl("${target.album} ${target.artist}"),
            )
            is DetailTarget.Show -> DetailHeader(
                title = target.name,
                artistName = null,
                albumName = null,
                imageUrl = null,
                spotifyUri = searchUri(target.name),
                webUrl = searchWebUrl(target.name),
            )
        }
    }

    suspend fun summary(target: DetailTarget): DetailSummary {
        val w = where(target)
        val row = dao.summary(
            query(
                """
                SELECT COALESCE(SUM(p.msPlayed >= ?), 0) AS plays,
                       COALESCE(SUM(p.msPlayed), 0) AS totalMs,
                       COUNT(*) AS rawCount,
                       COALESCE(SUM(p.skipped = 1 OR p.reasonEnd = 'fwdbtn'), 0) AS skips,
                       COALESCE(MIN(CASE WHEN p.msPlayed >= ? THEN p.ts END), MIN(p.ts)) AS firstTs,
                       COALESCE(MAX(CASE WHEN p.msPlayed >= ? THEN p.ts END), MAX(p.ts)) AS lastTs,
                       COUNT(DISTINCT COALESCE(p.trackUri, p.episodeUri)) AS items
                FROM plays p
                WHERE ${w.sql}
                """.trimIndent(),
                listOf<Any>(MIN_PLAY_MS, MIN_PLAY_MS, MIN_PLAY_MS) + w.args,
            ),
        )
        return DetailSummary(
            plays = row.plays,
            totalMs = row.totalMs,
            firstTs = row.firstTs,
            lastTs = row.lastTs,
            skipRate = if (row.rawCount > 0) row.skips.toFloat() / row.rawCount else null,
            items = row.items,
        )
    }

    suspend fun firstListen(target: DetailTarget): FirstListen? {
        val w = where(target)
        val sql = "SELECT p.* FROM plays p WHERE ${w.sql} %s ORDER BY p.ts ASC LIMIT 1"
        val play = dao.firstPlay(query(sql.format("AND p.msPlayed >= ?"), w.args + MIN_PLAY_MS))
            ?: dao.firstPlay(query(sql.format(""), w.args))
            ?: return null
        return FirstListen(
            play = play,
            before = dao.playsBefore(play.ts, NEIGHBOR_WINDOW_MS, 2).reversed(),
            after = dao.playsAfter(play.ts, NEIGHBOR_WINDOW_MS, 2),
        )
    }

    suspend fun rank(target: DetailTarget, period: RankingPeriod, now: ZonedDateTime = DataTime.zonedNow()): PeriodRank {
        val range = period.range(now, null)
        val (key, filter, me) = when (target) {
            is DetailTarget.Track -> Triple("p.trackUri", "p.kind = 0 AND p.trackUri IS NOT NULL", target.uri)
            is DetailTarget.Artist -> Triple("p.artistName", "p.kind = 0 AND p.artistName IS NOT NULL", target.name)
            is DetailTarget.Album -> Triple(
                "p.artistName || char(1) || p.albumName",
                "p.kind = 0 AND p.artistName IS NOT NULL AND p.albumName IS NOT NULL",
                "${target.artist}\u0001${target.album}",
            )
            is DetailTarget.Show -> Triple("p.showName", "p.kind IN (1, 2) AND p.showName IS NOT NULL", target.name)
        }
        val row = dao.rank(
            query(
                """
                WITH g AS (
                    SELECT $key AS k, SUM(p.msPlayed >= ?) AS c, SUM(p.msPlayed) AS t
                    FROM plays p
                    WHERE $filter AND p.ts >= ? AND p.ts < ?
                    GROUP BY k
                    HAVING c > 0
                ), me AS (SELECT c, t FROM g WHERE k = ?)
                SELECT (SELECT COUNT(*) FROM g, me WHERE g.c > me.c OR (g.c = me.c AND g.t > me.t)) + 1 AS rank,
                       (SELECT COUNT(*) FROM me) AS present,
                       (SELECT COUNT(*) FROM g) AS total
                """.trimIndent(),
                listOf(MIN_PLAY_MS, range.from, range.to, me),
            ),
        )
        return PeriodRank(period, if (row.present > 0) row.rank else null, row.total)
    }

    suspend fun monthly(target: DetailTarget): List<MonthCount> {
        val w = where(target)
        val rows = dao.buckets(
            query(
                """
                SELECT strftime('%Y-%m', p.ts / 1000, 'unixepoch', 'localtime') AS bucket,
                       SUM(p.msPlayed >= ?) AS plays, SUM(p.msPlayed) AS totalMs
                FROM plays p
                WHERE ${w.sql}
                GROUP BY bucket
                ORDER BY bucket
                """.trimIndent(),
                listOf<Any>(MIN_PLAY_MS) + w.args,
            ),
        )
        if (rows.isEmpty()) return emptyList()
        val counts = rows.associate { YearMonth.parse(it.bucket) to it.plays }
        val start = counts.keys.min()
        val end = maxOf(counts.keys.max(), YearMonth.from(DataTime.zoned()))
        return generateSequence(start) { it.plusMonths(1) }
            .takeWhile { it <= end }
            .map { MonthCount(it, counts[it] ?: 0) }
            .toList()
    }

    suspend fun hourly(target: DetailTarget): List<Int> {
        val w = where(target)
        val rows = dao.buckets(
            query(
                """
                SELECT strftime('%H', p.ts / 1000, 'unixepoch', 'localtime') AS bucket,
                       SUM(p.msPlayed >= ?) AS plays, SUM(p.msPlayed) AS totalMs
                FROM plays p
                WHERE ${w.sql}
                GROUP BY bucket
                """.trimIndent(),
                listOf<Any>(MIN_PLAY_MS) + w.args,
            ),
        )
        val byHour = rows.associate { it.bucket.toInt() to it.plays }
        return List(24) { byHour[it] ?: 0 }
    }

    suspend fun coListened(uri: String): List<RankRow> = dao.coListened(uri, CO_LISTEN_WINDOW_MS, 15, MIN_PLAY_MS)

    suspend fun aroundFirstListen(uri: String, firstTs: Long): List<RankRow> =
        dao.topTracksBetween(firstTs - WEEK_MS, firstTs + WEEK_MS, uri, 10, MIN_PLAY_MS)

    suspend fun artistTracks(artist: String): List<RankRow> = dao.artistTracks(artist, 50, MIN_PLAY_MS)

    suspend fun artistAlbums(artist: String): List<RankRow> = dao.artistAlbums(artist, 50, MIN_PLAY_MS)

    suspend fun albumTracks(artist: String, album: String): List<RankRow> = dao.albumTracks(artist, album, MIN_PLAY_MS)

    suspend fun showEpisodes(show: String): List<EpisodeRow> = dao.showEpisodes(show, 200, MIN_PLAY_MS)

    companion object {
        val RANK_PERIODS = listOf(
            RankingPeriod.ALL_TIME,
            RankingPeriod.WEEK,
            RankingPeriod.MONTH,
            RankingPeriod.HALF_YEAR,
            RankingPeriod.YEAR,
        )
        private const val NEIGHBOR_WINDOW_MS = 30 * 60_000L
        private const val CO_LISTEN_WINDOW_MS = 15 * 60_000L
        private const val WEEK_MS = 7 * 24 * 3_600_000L

        fun searchUri(query: String) = "spotify:search:${Uri.encode(query)}"
        fun searchWebUrl(query: String) = "https://open.spotify.com/search/${Uri.encode(query)}"
    }
}
