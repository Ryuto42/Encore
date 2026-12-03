package com.ryuto.encore.domain

import androidx.room.withTransaction
import com.ryuto.encore.data.db.EncoreDatabase
import com.ryuto.encore.data.db.PeriodSummary
import com.ryuto.encore.data.db.PlayDao
import com.ryuto.encore.data.db.PlayEntity
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.data.db.TimeBounds
import kotlinx.coroutines.flow.Flow

data class Overview(
    val summary: PeriodSummary,
    val bounds: TimeBounds,
    val firstPlay: PlayEntity?,
)

class StatsRepository(private val dao: PlayDao, private val db: EncoreDatabase) {

    val playCount: Flow<Int> = dao.observeCount()

    suspend fun ranking(
        category: RankingCategory,
        range: TimeRange,
        metric: RankingMetric,
        limit: Int = 100,
        previous: TimeRange? = range.previous(),
    ): List<RankedItem> {
        val current = top(category, range, metric, limit)
        val previousRanks = previous?.let { prev ->
            top(category, prev, metric, PREVIOUS_LIMIT)
                .mapIndexed { index, row -> row.id to index + 1 }
                .toMap()
        }
        return current.mapIndexed { index, row ->
            val rank = index + 1
            val change = when {
                previousRanks == null -> RankChange.None
                else -> when (val before = previousRanks[row.id]) {
                    null -> RankChange.New
                    rank -> RankChange.Same
                    else -> if (before > rank) RankChange.Up(before - rank) else RankChange.Down(rank - before)
                }
            }
            RankedItem(rank, row, change)
        }
    }

    suspend fun summary(range: TimeRange): PeriodSummary = dao.summary(range.from, range.to, MIN_PLAY_MS)

    suspend fun overview(): Overview = Overview(
        summary = summary(TimeRange.ALL),
        bounds = dao.bounds(),
        firstPlay = dao.firstTrackPlay(),
    )

    suspend fun bounds(): TimeBounds = dao.bounds()

    /** 再生履歴と、そこから作ったカードを消す（画像のメタデータは再取得の手間を避けるため残す）。 */
    suspend fun deleteAll() = db.withTransaction {
        dao.deleteAll()
        db.insightDao().deleteAll()
    }

    private suspend fun top(category: RankingCategory, range: TimeRange, metric: RankingMetric, limit: Int): List<RankRow> {
        val byTime = metric == RankingMetric.TIME
        return when (category) {
            RankingCategory.TRACKS -> dao.topTracks(range.from, range.to, byTime, limit, MIN_PLAY_MS)
            RankingCategory.ARTISTS -> dao.topArtists(range.from, range.to, byTime, limit, MIN_PLAY_MS)
            RankingCategory.ALBUMS -> dao.topAlbums(range.from, range.to, byTime, limit, MIN_PLAY_MS)
            RankingCategory.SHOWS -> dao.topShows(range.from, range.to, byTime, limit, MIN_PLAY_MS)
        }
    }

    companion object {
        const val MIN_PLAY_MS = 30_000L
        private const val PREVIOUS_LIMIT = 1000
    }
}
