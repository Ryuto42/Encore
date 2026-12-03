package com.ryuto.encore.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object MetaStatus {
    const val OK = 0

    /** Spotify Web API の制限中に代替の取得元で埋めた（後で Spotify のデータに差し替える） */
    const val FALLBACK = 2
}

object MetaSource {
    const val SPOTIFY = "spotify"
    const val SPOTIFY_EMBED = "spotify-embed"
    const val OEMBED = "oembed"
    const val ITUNES = "itunes"
    const val DEEZER = "deezer"
    const val NONE = "none"
    const val NOT_ON_SPOTIFY = "nf"
}

@Entity(
    tableName = "track_meta",
    indices = [Index("albumId"), Index("artistId"), Index("artistName")],
)
data class TrackMetaEntity(
    @PrimaryKey val trackUri: String,
    val name: String?,
    val durationMs: Long?,
    val albumId: String?,
    val albumName: String?,
    val albumImageUrl: String?,
    val releaseDate: String?,
    val artistId: String?,
    val artistIdsCsv: String?,
    val artistName: String?,
    val explicit: Boolean?,
    val popularity: Int?,
    val fetchedAt: Long,
    val status: Int,
    val source: String? = null,
)

@Entity(tableName = "artist_meta", indices = [Index("name")])
data class ArtistMetaEntity(
    @PrimaryKey val artistId: String,
    val name: String,
    val imageUrl: String?,
    val genresCsv: String?,
    val followers: Long?,
    val popularity: Int?,
    val fetchedAt: Long,
    val source: String? = null,
)

/** ヒストリーのカード。id は「種類 + 対象」で決まる安定キー（同じ事実のカードを重複生成しない）。 */
@Entity(tableName = "insight_cards", indices = [Index("pinned"), Index("createdAt")])
data class InsightCardEntity(
    @PrimaryKey val id: String,
    val type: String,
    val factsJson: String,
    val title: String,
    val body: String,
    val createdAt: Long,
    val pinned: Boolean = false,
    val pinnedOrder: Int? = null,
    val saved: Boolean = false,
    val dismissed: Boolean = false,
    val aiGenerated: Boolean = false,
)
