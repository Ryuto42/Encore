package com.ryuto.encore.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object PlayKind {
    const val TRACK = 0
    const val EPISODE = 1
    const val AUDIOBOOK = 2
}

object PlaySource {
    const val IMPORT = 0
    const val API = 1
}

/**
 * 1 再生 = 1 行。ts は Spotify の仕様どおり「再生が終わった時刻」(UTC epoch ms)。
 * エピソード・オーディオブックは episode* / show* 列を共用する（オーディオブックは章 = episode）。
 */
@Entity(
    tableName = "plays",
    indices = [
        Index(value = ["ts", "contentUri", "msPlayed"], unique = true),
        Index(value = ["kind", "ts"]),
        Index(value = ["trackUri"]),
        Index(value = ["artistName"]),
    ],
)
data class PlayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val msPlayed: Long,
    val kind: Int,
    val contentUri: String,
    val trackUri: String?,
    val trackName: String?,
    val artistName: String?,
    val albumName: String?,
    val episodeUri: String?,
    val episodeName: String?,
    val showName: String?,
    val platform: String,
    val device: String,
    val country: String?,
    val reasonStart: String?,
    val reasonEnd: String?,
    val shuffle: Boolean?,
    val skipped: Boolean?,
    val offline: Boolean?,
    val incognito: Boolean?,
    val isVideo: Boolean,
    val source: Int,
)

data class RankRow(
    val id: String,
    val title: String,
    val subtitle: String?,
    val plays: Int,
    val totalMs: Long,
    val extra: Int,
    val imageUrl: String?,
)

data class PeriodSummary(
    val plays: Int,
    val totalMs: Long,
    val tracks: Int,
    val artists: Int,
    val albums: Int,
)

data class TimeBounds(
    val firstTs: Long?,
    val lastTs: Long?,
)
