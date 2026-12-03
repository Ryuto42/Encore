package com.ryuto.encore.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery

// 画像は「先に集計してから外側で track_meta / artist_meta を引く」形にして、16万行への JOIN を避ける
private const val TRACK_IMAGE =
    "(SELECT m.albumImageUrl FROM track_meta m WHERE m.trackUri = g.id)"
private const val ARTIST_IMAGE =
    "COALESCE((SELECT a.imageUrl FROM artist_meta a WHERE a.name = g.title AND a.imageUrl IS NOT NULL LIMIT 1), " +
        "(SELECT a.imageUrl FROM track_meta m JOIN artist_meta a ON a.artistId = m.artistId " +
        "WHERE m.artistName = g.title AND a.imageUrl IS NOT NULL LIMIT 1))"
private const val ALBUM_IMAGE =
    "(SELECT m.albumImageUrl FROM track_meta m WHERE m.artistName = g.subtitle AND m.albumName = g.title " +
        "AND m.albumImageUrl IS NOT NULL LIMIT 1)"

@Dao
interface SearchDao {

    @Query(
        """
        SELECT g.id, g.title, g.subtitle, g.plays, g.totalMs, 0 AS extra, $TRACK_IMAGE AS imageUrl
        FROM (
            SELECT p.trackUri AS id, COALESCE(MAX(p.trackName), '') AS title, MAX(p.artistName) AS subtitle,
                   SUM(p.msPlayed >= :minMs) AS plays, SUM(p.msPlayed) AS totalMs,
                   MAX(p.trackName LIKE :pattern ESCAPE '\') AS titleHit
            FROM plays p
            WHERE p.kind = 0 AND p.trackUri IS NOT NULL
                  AND (p.trackName LIKE :pattern ESCAPE '\' OR p.artistName LIKE :pattern ESCAPE '\')
            GROUP BY p.trackUri
        ) g
        ORDER BY g.title = :exact COLLATE NOCASE DESC, g.titleHit DESC, g.plays DESC, g.totalMs DESC
        LIMIT :limit
        """
    )
    suspend fun searchTracks(pattern: String, exact: String, limit: Int, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT g.id, g.title, NULL AS subtitle, g.plays, g.totalMs, g.extra, $ARTIST_IMAGE AS imageUrl
        FROM (
            SELECT p.artistName AS id, p.artistName AS title,
                   SUM(p.msPlayed >= :minMs) AS plays, SUM(p.msPlayed) AS totalMs,
                   COUNT(DISTINCT p.trackUri) AS extra
            FROM plays p
            WHERE p.kind = 0 AND p.artistName LIKE :pattern ESCAPE '\'
            GROUP BY p.artistName
        ) g
        ORDER BY g.title = :exact COLLATE NOCASE DESC, g.plays DESC, g.totalMs DESC
        LIMIT :limit
        """
    )
    suspend fun searchArtists(pattern: String, exact: String, limit: Int, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT g.id, g.title, g.subtitle, g.plays, g.totalMs, g.extra, $ALBUM_IMAGE AS imageUrl
        FROM (
            SELECT p.artistName || char(1) || p.albumName AS id, p.albumName AS title, p.artistName AS subtitle,
                   SUM(p.msPlayed >= :minMs) AS plays, SUM(p.msPlayed) AS totalMs,
                   COUNT(DISTINCT p.trackUri) AS extra,
                   MAX(p.albumName LIKE :pattern ESCAPE '\') AS titleHit
            FROM plays p
            WHERE p.kind = 0 AND p.albumName IS NOT NULL AND p.artistName IS NOT NULL
                  AND (p.albumName LIKE :pattern ESCAPE '\' OR p.artistName LIKE :pattern ESCAPE '\')
            GROUP BY p.artistName, p.albumName
        ) g
        ORDER BY g.title = :exact COLLATE NOCASE DESC, g.titleHit DESC, g.plays DESC, g.totalMs DESC
        LIMIT :limit
        """
    )
    suspend fun searchAlbums(pattern: String, exact: String, limit: Int, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT g.id, g.title, g.subtitle, g.plays, g.totalMs, g.extra, NULL AS imageUrl
        FROM (
            SELECT p.showName AS id, p.showName AS title,
                   CASE WHEN MAX(p.showName LIKE :pattern ESCAPE '\') THEN NULL
                        ELSE MAX(CASE WHEN p.episodeName LIKE :pattern ESCAPE '\' THEN p.episodeName END) END AS subtitle,
                   SUM(p.msPlayed >= :minMs) AS plays, SUM(p.msPlayed) AS totalMs,
                   COUNT(DISTINCT p.episodeUri) AS extra
            FROM plays p
            WHERE p.kind IN (1, 2) AND p.showName IS NOT NULL
                  AND (p.showName LIKE :pattern ESCAPE '\' OR p.episodeName LIKE :pattern ESCAPE '\')
            GROUP BY p.showName
        ) g
        ORDER BY g.title = :exact COLLATE NOCASE DESC, g.subtitle IS NULL DESC, g.plays DESC, g.totalMs DESC
        LIMIT :limit
        """
    )
    suspend fun searchShows(pattern: String, exact: String, limit: Int, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT g.id, g.title, NULL AS subtitle, g.plays, g.totalMs, g.extra, $ARTIST_IMAGE AS imageUrl
        FROM (
            SELECT p.artistName AS id, p.artistName AS title,
                   SUM(p.msPlayed >= :minMs) AS plays, SUM(p.msPlayed) AS totalMs,
                   COUNT(DISTINCT p.trackUri) AS extra
            FROM plays p
            WHERE p.kind = 0 AND p.artistName IS NOT NULL
            GROUP BY p.artistName
            ORDER BY plays DESC, totalMs DESC
            LIMIT :limit
        ) g
        ORDER BY g.plays DESC, g.totalMs DESC
        """
    )
    suspend fun topArtists(limit: Int, minMs: Long): List<RankRow>

    @Query("SELECT DISTINCT trackUri FROM plays WHERE trackUri IN (:uris)")
    suspend fun knownTrackUris(uris: List<String>): List<String>

    @Query("SELECT DISTINCT artistName FROM plays WHERE artistName IN (:names)")
    suspend fun knownArtistNames(names: List<String>): List<String>

    @Query("SELECT DISTINCT artistId FROM track_meta WHERE artistId IN (:ids)")
    suspend fun knownArtistIds(ids: List<String>): List<String>

    @Query("SELECT DISTINCT albumId FROM track_meta WHERE albumId IN (:ids)")
    suspend fun knownAlbumIds(ids: List<String>): List<String>

    @Query(
        """
        SELECT DISTINCT artistName || char(1) || albumName FROM plays
        WHERE artistName IN (:artists) AND +kind = 0 AND albumName IN (:albums)
        """
    )
    suspend fun knownAlbumKeys(artists: List<String>, albums: List<String>): List<String>

    @Query("SELECT imageUrl FROM artist_meta WHERE (artistId = :artistId OR name = :name) AND imageUrl IS NOT NULL ORDER BY artistId = :artistId DESC LIMIT 1")
    suspend fun artistImage(artistId: String?, name: String): String?

    @Query(
        """
        SELECT a.imageUrl FROM track_meta m JOIN artist_meta a ON a.artistId = m.artistId
        WHERE m.artistName = :name AND a.imageUrl IS NOT NULL LIMIT 1
        """
    )
    suspend fun artistImageViaTracks(name: String): String?

    @Query(
        """
        SELECT * FROM plays
        WHERE ts < :ts AND ts >= :ts - :windowMs
        ORDER BY ts DESC LIMIT :limit
        """
    )
    suspend fun playsBefore(ts: Long, windowMs: Long, limit: Int): List<PlayEntity>

    @Query(
        """
        SELECT * FROM plays
        WHERE ts > :ts AND ts <= :ts + :windowMs
        ORDER BY ts ASC LIMIT :limit
        """
    )
    suspend fun playsAfter(ts: Long, windowMs: Long, limit: Int): List<PlayEntity>

    @Query(
        """
        SELECT g.id, g.title, g.subtitle, g.plays, g.totalMs, 0 AS extra, $TRACK_IMAGE AS imageUrl
        FROM (
            SELECT o.trackUri AS id, COALESCE(MAX(o.trackName), '') AS title, MAX(o.artistName) AS subtitle,
                   COUNT(DISTINCT t.id) AS plays, SUM(o.msPlayed) AS totalMs
            FROM plays t
            JOIN plays o ON o.ts BETWEEN t.ts - :windowMs AND t.ts + :windowMs
            WHERE t.trackUri = :uri AND t.msPlayed >= :minMs
                  AND o.kind = 0 AND o.trackUri IS NOT NULL AND o.trackUri != :uri AND o.msPlayed >= :minMs
            GROUP BY o.trackUri
            ORDER BY plays DESC, totalMs DESC
            LIMIT :limit
        ) g
        ORDER BY g.plays DESC, g.totalMs DESC
        """
    )
    suspend fun coListened(uri: String, windowMs: Long, limit: Int, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT g.id, g.title, g.subtitle, g.plays, g.totalMs, 0 AS extra, $TRACK_IMAGE AS imageUrl
        FROM (
            SELECT p.trackUri AS id, COALESCE(MAX(p.trackName), '') AS title, MAX(p.artistName) AS subtitle,
                   SUM(p.msPlayed >= :minMs) AS plays, SUM(p.msPlayed) AS totalMs
            FROM plays p
            WHERE p.kind = 0 AND p.ts >= :from AND p.ts < :to AND p.trackUri IS NOT NULL AND p.trackUri != :excludeUri
            GROUP BY p.trackUri
            HAVING plays > 0
            ORDER BY plays DESC, totalMs DESC
            LIMIT :limit
        ) g
        ORDER BY g.plays DESC, g.totalMs DESC
        """
    )
    suspend fun topTracksBetween(from: Long, to: Long, excludeUri: String, limit: Int, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT g.id, g.title, g.subtitle, g.plays, g.totalMs, 0 AS extra, $TRACK_IMAGE AS imageUrl
        FROM (
            SELECT p.trackUri AS id, COALESCE(MAX(p.trackName), '') AS title, MAX(p.albumName) AS subtitle,
                   SUM(p.msPlayed >= :minMs) AS plays, SUM(p.msPlayed) AS totalMs
            FROM plays p
            WHERE p.artistName = :artist AND +p.kind = 0 AND p.trackUri IS NOT NULL
            GROUP BY p.trackUri
            ORDER BY plays DESC, totalMs DESC
            LIMIT :limit
        ) g
        ORDER BY g.plays DESC, g.totalMs DESC
        """
    )
    suspend fun artistTracks(artist: String, limit: Int, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT g.id, g.title, g.subtitle, g.plays, g.totalMs, g.extra, $ALBUM_IMAGE AS imageUrl
        FROM (
            SELECT p.artistName || char(1) || p.albumName AS id, p.albumName AS title, p.artistName AS subtitle,
                   SUM(p.msPlayed >= :minMs) AS plays, SUM(p.msPlayed) AS totalMs,
                   COUNT(DISTINCT p.trackUri) AS extra
            FROM plays p
            WHERE p.artistName = :artist AND +p.kind = 0 AND p.albumName IS NOT NULL
            GROUP BY p.albumName
        ) g
        ORDER BY g.plays DESC, g.totalMs DESC
        LIMIT :limit
        """
    )
    suspend fun artistAlbums(artist: String, limit: Int, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT g.id, g.title, g.subtitle, g.plays, g.totalMs, 0 AS extra, $TRACK_IMAGE AS imageUrl
        FROM (
            SELECT p.trackUri AS id, COALESCE(MAX(p.trackName), '') AS title, MAX(p.artistName) AS subtitle,
                   SUM(p.msPlayed >= :minMs) AS plays, SUM(p.msPlayed) AS totalMs
            FROM plays p
            WHERE p.artistName = :artist AND p.albumName = :album AND +p.kind = 0 AND p.trackUri IS NOT NULL
            GROUP BY p.trackUri
        ) g
        ORDER BY g.plays DESC, g.totalMs DESC
        """
    )
    suspend fun albumTracks(artist: String, album: String, minMs: Long): List<RankRow>

    @Query(
        """
        SELECT p.episodeUri AS uri, COALESCE(MAX(p.episodeName), '') AS name,
               SUM(p.msPlayed >= :minMs) AS plays, SUM(p.msPlayed) AS totalMs, MAX(p.ts) AS lastTs
        FROM plays p
        WHERE p.kind IN (1, 2) AND p.showName = :show AND p.episodeUri IS NOT NULL
        GROUP BY p.episodeUri
        ORDER BY lastTs DESC
        LIMIT :limit
        """
    )
    suspend fun showEpisodes(show: String, limit: Int, minMs: Long): List<EpisodeRow>

    @RawQuery
    suspend fun header(query: SupportSQLiteQuery): DetailHeaderRow

    @RawQuery
    suspend fun summary(query: SupportSQLiteQuery): DetailSummaryRow

    @RawQuery
    suspend fun firstPlay(query: SupportSQLiteQuery): PlayEntity?

    @RawQuery
    suspend fun rank(query: SupportSQLiteQuery): RankResultRow

    @RawQuery
    suspend fun buckets(query: SupportSQLiteQuery): List<BucketRow>
}

data class EpisodeRow(
    val uri: String,
    val name: String,
    val plays: Int,
    val totalMs: Long,
    val lastTs: Long,
)

data class DetailHeaderRow(
    val trackName: String?,
    val artistName: String?,
    val albumName: String?,
    val showName: String?,
    val albumImageUrl: String?,
    val albumId: String?,
    val artistId: String?,
    val releaseDate: String?,
)

data class DetailSummaryRow(
    val plays: Int,
    val totalMs: Long,
    val rawCount: Int,
    val skips: Int,
    val firstTs: Long?,
    val lastTs: Long?,
    val items: Int,
)

data class RankResultRow(
    val rank: Int,
    val present: Int,
    val total: Int,
)

data class BucketRow(
    val bucket: String,
    val plays: Int,
    val totalMs: Long,
)
