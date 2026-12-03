package com.ryuto.encore.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class MetaProgress(val done: Int, val total: Int, val fallback: Int)

data class SourceCount(val source: String, val count: Int)

data class ArtistSourceRow(val name: String, val source: String?, val hasImage: Boolean)

data class LocalTrackInfo(val track: String?, val artist: String?, val album: String?)

@Dao
interface MetadataDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(meta: TrackMetaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtist(meta: ArtistMetaEntity)

    @Query(
        """
        SELECT p.trackUri FROM plays p
        WHERE p.trackUri IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM track_meta t WHERE t.trackUri = p.trackUri)
        GROUP BY p.trackUri
        ORDER BY COUNT(*) DESC
        LIMIT :limit
        """
    )
    suspend fun pendingTrackUrisByPlays(limit: Int): List<String>

    @Query(
        """
        SELECT p.trackUri FROM plays p
        WHERE p.trackUri IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM track_meta t WHERE t.trackUri = p.trackUri)
        GROUP BY p.trackUri
        ORDER BY MAX(p.ts) DESC
        LIMIT :limit
        """
    )
    suspend fun pendingTrackUrisByRecent(limit: Int): List<String>

    @Query("SELECT * FROM artist_meta WHERE artistId = :artistId")
    suspend fun artistById(artistId: String): ArtistMetaEntity?

    @Query(
        """
        SELECT p.artistName FROM plays p
        WHERE p.kind = 0 AND p.artistName IS NOT NULL AND p.ts >= :since
              AND NOT EXISTS (SELECT 1 FROM artist_meta a WHERE a.name = p.artistName
                              AND a.artistId NOT LIKE 'deezer:%' AND a.artistId NOT LIKE 'none:%')
        GROUP BY p.artistName
        ORDER BY COUNT(*) DESC
        LIMIT :limit
        """
    )
    suspend fun pendingSpotifyArtistNamesRecent(since: Long, limit: Int): List<String>

    @Query(
        """
        SELECT p.artistName FROM plays p
        WHERE p.kind = 0 AND p.artistName IS NOT NULL AND p.ts >= :since
              AND NOT EXISTS (SELECT 1 FROM artist_meta a WHERE a.name = p.artistName
                              AND (a.imageUrl IS NOT NULL OR a.artistId LIKE 'none:%'))
        GROUP BY p.artistName
        ORDER BY COUNT(*) DESC
        LIMIT :limit
        """
    )
    suspend fun pendingArtistNamesRecent(since: Long, limit: Int): List<String>

    @Query(
        """
        SELECT CASE WHEN t.albumImageUrl IS NULL THEN 'none' ELSE COALESCE(t.source, 'spotify') END AS source, COUNT(*) AS count
        FROM track_meta t
        WHERE EXISTS (SELECT 1 FROM plays p WHERE p.trackUri = t.trackUri)
        GROUP BY 1
        """
    )
    fun observeTrackSources(): Flow<List<SourceCount>>

    @Query("SELECT name, source, imageUrl IS NOT NULL AS hasImage FROM artist_meta")
    fun observeArtistSources(): Flow<List<ArtistSourceRow>>

    @Query("SELECT artistId FROM track_meta WHERE artistName = :name AND artistId IS NOT NULL LIMIT 1")
    suspend fun spotifyArtistId(name: String): String?

    @Query("DELETE FROM artist_meta WHERE name = :name AND imageUrl IS NULL")
    suspend fun deleteImagelessArtist(name: String)

    @Query(
        """
        SELECT trackUri FROM plays
        WHERE artistName = :artist AND albumName = :album AND trackUri IS NOT NULL
        GROUP BY trackUri ORDER BY COUNT(*) DESC LIMIT 1
        """
    )
    suspend fun representativeAlbumTrack(artist: String, album: String): String?

    @Query(
        """
        UPDATE track_meta SET albumImageUrl = :url
        WHERE trackUri IN (SELECT DISTINCT trackUri FROM plays WHERE artistName = :artist AND albumName = :album)
        """
    )
    suspend fun setAlbumImage(artist: String, album: String, url: String)

    @Query(
        """
        SELECT trackUri FROM plays
        WHERE artistName = :name AND trackUri LIKE 'spotify:track:%'
        GROUP BY trackUri ORDER BY COUNT(*) DESC LIMIT 1
        """
    )
    suspend fun representativeArtistTrack(name: String): String?

    /** 埋め込みページから分かったアーティスト ID を曲の情報にも入れる（「Spotify で開く」がアーティストページに飛べるように）。 */
    @Query("UPDATE track_meta SET artistId = :artistId WHERE artistName = :name AND artistId IS NULL")
    suspend fun fillArtistId(name: String, artistId: String)

    @Query("SELECT * FROM track_meta WHERE trackUri = :uri")
    suspend fun track(uri: String): TrackMetaEntity?

    @Query("SELECT MAX(trackName) AS track, MAX(artistName) AS artist, MAX(albumName) AS album FROM plays WHERE trackUri = :uri")
    suspend fun localTrackInfo(uri: String): LocalTrackInfo

    @Query(
        """
        SELECT p.artistName FROM plays p
        WHERE p.kind = 0 AND p.artistName IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM artist_meta a WHERE a.name = p.artistName
                              AND (a.imageUrl IS NOT NULL OR a.artistId LIKE 'none:%'))
        GROUP BY p.artistName
        ORDER BY COUNT(*) DESC
        LIMIT :limit
        """
    )
    suspend fun pendingArtistNames(limit: Int): List<String>

    @Query(
        """
        SELECT p.artistName FROM plays p
        WHERE p.kind = 0 AND p.artistName IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM artist_meta a WHERE a.name = p.artistName
                              AND a.artistId NOT LIKE 'deezer:%' AND a.artistId NOT LIKE 'none:%')
        GROUP BY p.artistName
        ORDER BY COUNT(*) DESC
        LIMIT :limit
        """
    )
    suspend fun pendingSpotifyArtistNames(limit: Int): List<String>

    @Query("DELETE FROM artist_meta WHERE name = :name AND (artistId LIKE 'deezer:%' OR artistId LIKE 'none:%')")
    suspend fun deleteNonSpotifyArtists(name: String)

    @Query(
        """
        SELECT (SELECT COUNT(*) FROM track_meta t
                WHERE EXISTS (SELECT 1 FROM plays p WHERE p.trackUri = t.trackUri)) AS done,
               (SELECT COUNT(DISTINCT trackUri) FROM plays WHERE trackUri IS NOT NULL) AS total,
               0 AS fallback
        """
    )
    fun observeTrackProgress(): Flow<MetaProgress>

    @Query(
        """
        SELECT (SELECT COUNT(DISTINCT name) FROM artist_meta
                WHERE artistId NOT LIKE 'deezer:%' AND artistId NOT LIKE 'none:%') AS done,
               (SELECT COUNT(DISTINCT artistName) FROM plays WHERE kind = 0 AND artistName IS NOT NULL) AS total,
               (SELECT COUNT(DISTINCT name) FROM artist_meta WHERE artistId LIKE 'deezer:%') AS fallback
        """
    )
    fun observeArtistProgress(): Flow<MetaProgress>

    @Query("SELECT COUNT(DISTINCT trackUri) FROM plays WHERE trackUri IS NOT NULL")
    suspend fun distinctTrackCount(): Int

    @Query("SELECT COUNT(*) FROM track_meta t WHERE EXISTS (SELECT 1 FROM plays p WHERE p.trackUri = t.trackUri)")
    suspend fun fetchedTrackCount(): Int

    @Query("SELECT COUNT(DISTINCT artistName) FROM plays WHERE kind = 0 AND artistName IS NOT NULL")
    suspend fun distinctArtistCount(): Int

    @Query("SELECT COUNT(DISTINCT name) FROM artist_meta WHERE artistId NOT LIKE 'deezer:%' AND artistId NOT LIKE 'none:%'")
    suspend fun fetchedArtistCount(): Int
}

