package com.ryuto.encore.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

// :minMs 以上の再生を「1回」と数える（Spotify と同じ 30 秒基準）
@Dao
interface PlayDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(plays: List<PlayEntity>): List<Long>

    @Query("SELECT COUNT(*) FROM plays")
    fun observeCount(): Flow<Int>

    @Query("SELECT MAX(ts) FROM plays")
    fun observeLastTs(): Flow<Long?>

    @Query("SELECT MIN(ts) AS firstTs, MAX(ts) AS lastTs FROM plays")
    suspend fun bounds(): TimeBounds

    @Query("SELECT * FROM plays WHERE kind = 0 ORDER BY ts ASC LIMIT 1")
    suspend fun firstTrackPlay(): PlayEntity?

    @Query("DELETE FROM plays")
    suspend fun deleteAll()

    @Query(
        """
        SELECT COALESCE(SUM(msPlayed >= :minMs), 0) AS plays,
               COALESCE(SUM(msPlayed), 0) AS totalMs,
               COUNT(DISTINCT trackUri) AS tracks,
               COUNT(DISTINCT artistName) AS artists,
               COUNT(DISTINCT artistName || char(1) || albumName) AS albums
        FROM plays
        WHERE ts >= :from AND ts < :to
        """
    )
    suspend fun summary(from: Long, to: Long, minMs: Long): PeriodSummary

    // 画像は LIMIT 後の行にだけ相関サブクエリで引く（集計の外側で評価して件数分の検索に抑える）
    @Query(
        """
        SELECT r.id, r.title, r.subtitle, r.plays, r.totalMs, r.extra,
               (SELECT m.albumImageUrl FROM track_meta m WHERE m.trackUri = r.id) AS imageUrl
        FROM (
            SELECT trackUri AS id,
                   COALESCE(MAX(trackName), '') AS title,
                   MAX(artistName) AS subtitle,
                   SUM(msPlayed >= :minMs) AS plays,
                   SUM(msPlayed) AS totalMs,
                   0 AS extra
            FROM plays
            WHERE kind = 0 AND ts >= :from AND ts < :to
            GROUP BY trackUri
            HAVING plays > 0
            ORDER BY CASE WHEN :byTime THEN totalMs ELSE plays END DESC, totalMs DESC
            LIMIT :limit
        ) r
        ORDER BY CASE WHEN :byTime THEN r.totalMs ELSE r.plays END DESC, r.totalMs DESC
        """
    )
    suspend fun topTracks(from: Long, to: Long, byTime: Boolean, limit: Int, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT r.id, r.title, r.subtitle, r.plays, r.totalMs, r.extra,
               COALESCE(
                   (SELECT a.imageUrl FROM track_meta m JOIN artist_meta a ON a.artistId = m.artistId
                    WHERE m.artistName = r.id AND a.imageUrl IS NOT NULL LIMIT 1),
                   (SELECT a.imageUrl FROM artist_meta a WHERE a.name = r.id AND a.imageUrl IS NOT NULL LIMIT 1),
                   (SELECT m.albumImageUrl FROM track_meta m
                    WHERE m.artistName = r.id AND m.albumImageUrl IS NOT NULL LIMIT 1)
               ) AS imageUrl
        FROM (
            SELECT artistName AS id,
                   artistName AS title,
                   NULL AS subtitle,
                   SUM(msPlayed >= :minMs) AS plays,
                   SUM(msPlayed) AS totalMs,
                   COUNT(DISTINCT trackUri) AS extra
            FROM plays
            WHERE kind = 0 AND artistName IS NOT NULL AND ts >= :from AND ts < :to
            GROUP BY artistName
            HAVING plays > 0
            ORDER BY CASE WHEN :byTime THEN totalMs ELSE plays END DESC, totalMs DESC
            LIMIT :limit
        ) r
        ORDER BY CASE WHEN :byTime THEN r.totalMs ELSE r.plays END DESC, r.totalMs DESC
        """
    )
    suspend fun topArtists(from: Long, to: Long, byTime: Boolean, limit: Int, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT r.id, r.title, r.subtitle, r.plays, r.totalMs, r.extra,
               COALESCE(
                   (SELECT m.albumImageUrl FROM track_meta m WHERE m.trackUri = r.anyTrack),
                   (SELECT m.albumImageUrl FROM track_meta m
                    WHERE m.artistName = r.subtitle AND m.albumName = r.title AND m.albumImageUrl IS NOT NULL LIMIT 1)
               ) AS imageUrl
        FROM (
            SELECT artistName || char(1) || albumName AS id,
                   albumName AS title,
                   artistName AS subtitle,
                   SUM(msPlayed >= :minMs) AS plays,
                   SUM(msPlayed) AS totalMs,
                   COUNT(DISTINCT trackUri) AS extra,
                   MAX(trackUri) AS anyTrack
            FROM plays
            WHERE kind = 0 AND albumName IS NOT NULL AND artistName IS NOT NULL
                  AND ts >= :from AND ts < :to
            GROUP BY artistName, albumName
            HAVING plays > 0
            ORDER BY CASE WHEN :byTime THEN totalMs ELSE plays END DESC, totalMs DESC
            LIMIT :limit
        ) r
        ORDER BY CASE WHEN :byTime THEN r.totalMs ELSE r.plays END DESC, r.totalMs DESC
        """
    )
    suspend fun topAlbums(from: Long, to: Long, byTime: Boolean, limit: Int, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT showName AS id,
               showName AS title,
               NULL AS subtitle,
               SUM(msPlayed >= :minMs) AS plays,
               SUM(msPlayed) AS totalMs,
               COUNT(DISTINCT episodeUri) AS extra,
               NULL AS imageUrl
        FROM plays
        WHERE kind IN (1, 2) AND showName IS NOT NULL AND ts >= :from AND ts < :to
        GROUP BY showName
        HAVING plays > 0
        ORDER BY CASE WHEN :byTime THEN totalMs ELSE plays END DESC, totalMs DESC
        LIMIT :limit
        """
    )
    suspend fun topShows(from: Long, to: Long, byTime: Boolean, limit: Int, minMs: Long): List<RankRow>
}
