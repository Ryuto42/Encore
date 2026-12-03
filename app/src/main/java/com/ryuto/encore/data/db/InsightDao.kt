package com.ryuto.encore.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class ImageRef(val key: String, val url: String)

@Dao
interface InsightDao {

    @Query("SELECT id FROM insight_cards")
    suspend fun allIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(cards: List<InsightCardEntity>)

    @Query(
        """
        SELECT * FROM insight_cards WHERE dismissed = 0
        ORDER BY pinned DESC, CASE WHEN pinned = 1 THEN pinnedOrder END DESC, createdAt DESC
        """
    )
    fun observeFeed(): Flow<List<InsightCardEntity>>

    @Query(
        """
        SELECT * FROM insight_cards WHERE saved = 1 AND dismissed = 0
        ORDER BY pinned DESC, CASE WHEN pinned = 1 THEN pinnedOrder END DESC, createdAt DESC
        """
    )
    fun observeSaved(): Flow<List<InsightCardEntity>>

    @Query("SELECT * FROM insight_cards WHERE pinned = 1 AND dismissed = 0 ORDER BY pinnedOrder DESC")
    fun observePinned(): Flow<List<InsightCardEntity>>

    @Query("SELECT * FROM insight_cards WHERE id = :id AND dismissed = 0")
    fun observeCard(id: String): Flow<InsightCardEntity?>

    @Query("SELECT COUNT(*) FROM insight_cards WHERE dismissed = 0")
    suspend fun visibleCount(): Int

    @Query("SELECT COALESCE(MAX(pinnedOrder), 0) FROM insight_cards")
    suspend fun maxPinnedOrder(): Int

    @Query("UPDATE insight_cards SET pinned = :pinned, pinnedOrder = :order WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean, order: Int?)

    @Query("UPDATE insight_cards SET saved = :saved WHERE id = :id")
    suspend fun setSaved(id: String, saved: Boolean)

    @Query("UPDATE insight_cards SET dismissed = 1, pinned = 0, pinnedOrder = NULL WHERE id = :id")
    suspend fun dismiss(id: String)

    @Query("UPDATE insight_cards SET dismissed = 0 WHERE id = :id")
    suspend fun undismiss(id: String)

    @Query("SELECT * FROM insight_cards WHERE aiGenerated = 0 AND dismissed = 0 ORDER BY pinned DESC, createdAt DESC LIMIT :limit")
    suspend fun withoutAiText(limit: Int): List<InsightCardEntity>

    @Query("UPDATE insight_cards SET title = :title, body = :body, aiGenerated = 1 WHERE id = :id")
    suspend fun updateAiText(id: String, title: String, body: String)

    @Query("DELETE FROM insight_cards")
    suspend fun deleteAll()

    @Query("SELECT trackUri AS `key`, albumImageUrl AS url FROM track_meta WHERE trackUri IN (:uris) AND albumImageUrl IS NOT NULL")
    fun observeTrackImages(uris: List<String>): Flow<List<ImageRef>>

    @Query("SELECT name AS `key`, imageUrl AS url FROM artist_meta WHERE name IN (:names) AND imageUrl IS NOT NULL")
    fun observeArtistImages(names: List<String>): Flow<List<ImageRef>>
}
