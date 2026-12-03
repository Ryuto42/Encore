package com.ryuto.encore.data.spotify

import android.content.Context
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ryuto.encore.EncoreApp
import com.ryuto.encore.data.db.LocalTrackInfo
import com.ryuto.encore.data.db.MetaSource
import com.ryuto.encore.data.db.MetaStatus
import com.ryuto.encore.data.db.TrackMetaEntity
import com.ryuto.encore.domain.DataTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * plays にある曲・アーティストの画像を 1 件ずつ取得する。
 * アーティスト写真は Spotify を最優先にし、制限中は Deezer でつないで、解除予定の時刻に自動で再開して差し替える。
 * 曲のジャケットは Spotify Web API を使わず、oEmbed（曲 ID 指定）→ iTunes で取る（Spotify からは詳細画面の更新ボタンのときだけ）。
 * 1 件ごとに保存するので、止まっても次回は続きから再開できる。
 * 通信エラーで取れなかったものは「画像なし」として保存せず、この実行の間は飛ばして次回に回す。
 */
class MetadataSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val container = (context.applicationContext as EncoreApp).container
    private val store = container.spotifyStore
    private val fallback = container.fallbackSources
    private val refresher = container.metadataRefresher
    private val dao = container.database.metadataDao()
    private val startedAt = SystemClock.elapsedRealtime()

    private val blockedSources = mutableSetOf<String>()
    private var runBudgetMs = RUN_BUDGET_MS
    private var foreground = false
    private var madeProgress = false
    private var continuationScheduled = false
    private val trackFailures = FailureStreak()
    private val artistFailures = FailureStreak()

    private var tracksDone = 0
    private var tracksTotal = 0
    private var artistsDone = 0
    private var artistsTotal = 0
    private var reported = 0

    override suspend fun doWork(): Result {
        if (!store.catalogReady()) return Result.success()
        // 通知を出して前面のサービスとして動けば、アプリを閉じていても長く続けられる（出せなければ通常の時間で区切る）
        foreground = MetadataNotifications.startForeground(this, applicationContext)
        if (foreground) runBudgetMs = FOREGROUND_BUDGET_MS
        tracksDone = dao.fetchedTrackCount()
        tracksTotal = dao.distinctTrackCount()
        artistsDone = dao.fetchedArtistCount()
        artistsTotal = dao.distinctArtistCount()
        return try {
            // 曲のジャケットとアーティスト写真を同時に進める。共有する状態に同時に触れないよう 1 本のスレッドで交互に動かす
            withContext(Dispatchers.Default.limitedParallelism(1)) {
                coroutineScope {
                    val artists = async {
                        syncSpotifyArtists() && syncArtistsViaEmbed() && syncArtistsByName()
                    }
                    val tracks = async { syncTracks() }
                    if (artists.await() && tracks.await()) scheduleArtistRetryIfBlocked()
                }
            }
            Result.success()
        } catch (_: SpotifyNotConnectedException) {
            Result.success()
        } catch (_: IOException) {
            scheduleContinuation(NETWORK_RETRY_SEC, failure = true)
            Result.success()
        }
    }

    private suspend fun syncSpotifyArtists(): Boolean {
        val seen = HashSet<String>()
        while (spotifyAvailable()) {
            val limit = BATCH / 2 + seen.size
            val batch = interleave(dao.pendingSpotifyArtistNames(limit), dao.pendingSpotifyArtistNamesRecent(recentSince(), limit))
                .filterNot { it in seen }
            if (batch.isEmpty()) return true
            for (name in batch) {
                if (outOfTime()) return false
                seen += name
                try {
                    refresher.spotifyArtist(name)
                    artistSaved()
                } catch (e: SpotifyRateLimitException) {
                    markSpotifyBlocked(e)
                    return true
                } catch (e: SpotifyNotConnectedException) {
                    throw e
                } catch (e: SpotifyHttpException) {
                    // 400 などその人だけの失敗は「Spotify に無い」として飛ばす（全体を止めない）
                    if (e.code in 400..499) {
                        dao.upsertArtist(MetadataRefresher.notOnSpotify(name))
                        artistSaved()
                    } else if (artistFailures.tooMany()) {
                        return failedTooOften()
                    }
                } catch (_: IOException) {
                    if (artistFailures.tooMany()) return failedTooOften()
                }
                delay(SPOTIFY_INTERVAL_MS)
            }
        }
        return true
    }

    private suspend fun syncArtistsViaEmbed(): Boolean {
        if (spotifyAvailable() || MetaSource.SPOTIFY_EMBED in blockedSources) return true
        val seen = HashSet<String>()
        while (true) {
            val limit = BATCH + seen.size
            val batch = interleave(dao.pendingSpotifyArtistNames(limit), dao.pendingSpotifyArtistNamesRecent(recentSince(), limit))
                .filterNot { it in seen }
            if (batch.isEmpty()) return true
            for (name in batch) {
                if (outOfTime()) return false
                seen += name
                val ok = try {
                    refresher.spotifyArtistViaEmbed(name)
                } catch (_: FallbackBlockedException) {
                    blockedSources += MetaSource.SPOTIFY_EMBED
                    return true
                } catch (_: IOException) {
                    false
                }
                if (ok) artistSaved()
                delay(EMBED_INTERVAL_MS)
            }
        }
    }

    private suspend fun syncTracks(): Boolean {
        val skipped = HashSet<String>()
        while (true) {
            val limit = BATCH / 2 + skipped.size
            val batch = interleave(dao.pendingTrackUrisByPlays(limit), dao.pendingTrackUrisByRecent(limit))
                .filterNot { it in skipped }
            if (batch.isEmpty()) return true
            for (uri in batch) {
                if (outOfTime()) return false
                when (val outcome = fetchTrack(uri)) {
                    TrackOutcome.Blocked -> return stopUntilLater()
                    TrackOutcome.Failed -> {
                        skipped += uri
                        if (trackFailures.tooMany()) return failedTooOften()
                    }
                    TrackOutcome.Skipped -> skipped += uri
                    is TrackOutcome.Fetched -> {
                        dao.upsertTrack(outcome.meta)
                        trackFailures.reset()
                        madeProgress = true
                        tracksDone++
                        reportProgress()
                    }
                }
            }
        }
    }

    private suspend fun syncArtistsByName(): Boolean {
        val seen = HashSet<String>()
        while (true) {
            if (MetaSource.DEEZER in blockedSources) return true
            val limit = BATCH / 2 + seen.size
            val batch = interleave(dao.pendingArtistNames(limit), dao.pendingArtistNamesRecent(recentSince(), limit))
                .filterNot { it in seen }
            if (batch.isEmpty()) return true
            for (name in batch) {
                if (outOfTime()) return false
                seen += name
                val attempt = Attempt()
                val found = attempt.run(MetaSource.DEEZER) { fallback.deezerArtist(name) }
                when {
                    attempt.blocked -> return true
                    attempt.failed -> if (artistFailures.tooMany()) return failedTooOften()
                    else -> {
                        // 見つからなくても記録して同じ名前を何度も探さない（画像はランキング側でよく聴く曲のジャケットに代わる）
                        dao.upsertArtist(MetadataRefresher.deezerArtist(name, found))
                        artistFailures.reset()
                        madeProgress = true
                    }
                }
                delay(DEEZER_INTERVAL_MS)
            }
        }
    }

    private suspend fun artistSaved() {
        artistFailures.reset()
        madeProgress = true
        artistsDone++
        reportProgress()
    }

    private suspend fun reportProgress() {
        setProgress(
            workDataOf(
                KEY_TRACKS_DONE to tracksDone,
                KEY_TRACKS_TOTAL to tracksTotal,
                KEY_ARTISTS_DONE to artistsDone,
                KEY_ARTISTS_TOTAL to artistsTotal,
            ),
        )
        if (++reported % NOTIFY_EVERY == 0) {
            // 数え直して、件数が合計を超えたりずれたりしないようにする
            tracksDone = dao.fetchedTrackCount()
            artistsDone = dao.fetchedArtistCount()
            // 前面サービスの通知だけを更新する（それ以外で出すと、終わった後も消えない通知が残る）
            if (foreground) MetadataNotifications.update(applicationContext, tracksDone, tracksTotal, artistsDone, artistsTotal)
        }
    }

    private sealed interface TrackOutcome {
        data class Fetched(val meta: TrackMetaEntity) : TrackOutcome
        data object Blocked : TrackOutcome
        data object Failed : TrackOutcome
        data object Skipped : TrackOutcome
    }

    /** oEmbed（曲 ID 指定で正確）→ iTunes（名前一致のみ）。 */
    private suspend fun fetchTrack(uri: String): TrackOutcome {
        val info = dao.localTrackInfo(uri)
        val trackId = spotifyIdOf(uri, "track")
        val canItunes = info.track != null && info.artist != null
        // 調べる手がかりが無い曲は「画像なし」として記録する（毎回やり直さない）
        if (trackId == null && !canItunes) return TrackOutcome.Fetched(trackMeta(uri, info, null))

        fun allBlocked() = (trackId == null || MetaSource.OEMBED in blockedSources) &&
            (!canItunes || MetaSource.ITUNES in blockedSources)
        if (allBlocked()) return TrackOutcome.Blocked

        val attempt = Attempt()
        var art: FallbackArt? = null
        if (trackId != null && MetaSource.OEMBED !in blockedSources) {
            art = attempt.run(MetaSource.OEMBED) { fallback.oembed(trackId) }
            delay(OEMBED_INTERVAL_MS)
        }
        if (art == null && canItunes && MetaSource.ITUNES !in blockedSources) {
            art = attempt.run(MetaSource.ITUNES) { fallback.itunes(info.track, info.artist) }
            delay(ITUNES_INTERVAL_MS)
        }
        val untried = (trackId != null && MetaSource.OEMBED in blockedSources) || (canItunes && MetaSource.ITUNES in blockedSources)
        return when {
            art != null -> TrackOutcome.Fetched(trackMeta(uri, info, art))
            allBlocked() -> TrackOutcome.Blocked
            attempt.failed -> TrackOutcome.Failed
            untried -> TrackOutcome.Skipped
            else -> TrackOutcome.Fetched(trackMeta(uri, info, null))
        }
    }

    private fun trackMeta(uri: String, info: LocalTrackInfo, art: FallbackArt?) = TrackMetaEntity(
        trackUri = uri,
        name = info.track ?: art?.title,
        durationMs = null,
        albumId = null,
        albumName = info.album,
        albumImageUrl = art?.imageUrl,
        releaseDate = null,
        artistId = null,
        artistIdsCsv = null,
        artistName = info.artist,
        explicit = null,
        popularity = null,
        fetchedAt = System.currentTimeMillis(),
        status = MetaStatus.FALLBACK,
        source = art?.source,
    )

    private inner class Attempt {
        var blocked = false
        var failed = false

        suspend fun <T> run(source: String, block: suspend () -> T?): T? = try {
            block()
        } catch (_: FallbackBlockedException) {
            blockedSources += source
            blocked = true
            null
        } catch (_: IOException) {
            failed = true
            null
        }
    }

    private class FailureStreak {
        private var count = 0
        fun reset() {
            count = 0
        }

        fun tooMany(): Boolean = ++count >= MAX_CONSECUTIVE_FAILURES
    }

    private fun failedTooOften(): Boolean {
        scheduleContinuation(NETWORK_RETRY_SEC, failure = true)
        return false
    }

    private suspend fun spotifyAvailable(): Boolean = System.currentTimeMillis() >= store.apiBlockedUntil()

    private suspend fun markSpotifyBlocked(e: SpotifyRateLimitException) {
        val waitSec = e.retryAfterSec.coerceIn(MetadataRefresher.MIN_BLOCK_SEC, MetadataRefresher.MAX_BLOCK_SEC)
        store.setApiBlockedUntil(System.currentTimeMillis() + waitSec * 1000)
    }

    private fun stopUntilLater(): Boolean {
        scheduleContinuation(FALLBACK_RETRY_SEC, failure = true)
        return false
    }

    private suspend fun scheduleArtistRetryIfBlocked() {
        if (spotifyAvailable() || dao.pendingSpotifyArtistNames(1).isEmpty()) return
        val waitSec = (store.apiBlockedUntil() - System.currentTimeMillis()) / 1000
        scheduleContinuation(waitSec.coerceIn(MetadataRefresher.MIN_BLOCK_SEC, MAX_WAIT_SEC), failure = false)
    }

    /** 「最近よく聴いている」の範囲：履歴の最後の日から 90 日。 */
    private suspend fun recentSince(): Long = DataTime.instant().toEpochMilli() - RECENT_WINDOW_MS

    private fun interleave(a: List<String>, b: List<String>): List<String> {
        val result = LinkedHashSet<String>(a.size + b.size)
        for (i in 0 until maxOf(a.size, b.size)) {
            a.getOrNull(i)?.let(result::add)
            b.getOrNull(i)?.let(result::add)
        }
        return result.toList()
    }

    private fun outOfTime(): Boolean {
        if (SystemClock.elapsedRealtime() - startedAt < runBudgetMs) return false
        scheduleContinuation(0, failure = false)
        return true
    }

    /**
     * 曲とアーティストの両方から呼ばれても、続きの予約は 1 回だけにする。
     * 何も進まないまま失敗が続くときは間隔を倍々に延ばし、上限回数を超えたら定期の再開（[MetadataKickWorker]）に任せる。
     */
    private fun scheduleContinuation(delaySec: Long, failure: Boolean) {
        if (continuationScheduled) return
        continuationScheduled = true
        val retries = if (failure && !madeProgress) inputData.getInt(KEY_RETRIES, 0) + 1 else 0
        if (retries > MAX_RETRIES) return
        val delay = if (retries == 0) delaySec else (delaySec shl (retries - 1)).coerceAtMost(MAX_WAIT_SEC)
        container.spotifySync.continueMetadataLater(delay, retries)
    }

    companion object {
        const val KEY_TRACKS_DONE = "tracks_done"
        const val KEY_TRACKS_TOTAL = "tracks_total"
        const val KEY_ARTISTS_DONE = "artists_done"
        const val KEY_ARTISTS_TOTAL = "artists_total"
        const val KEY_RETRIES = "retries"

        private const val BATCH = 200

        // 取得元ごとの間隔（iTunes は 1 分あたり約 20 回まで）
        private const val SPOTIFY_INTERVAL_MS = 350L
        // アーティスト側も open.spotify.com を使うので、同時に動くぶん少し間を空ける
        private const val OEMBED_INTERVAL_MS = 300L
        private const val ITUNES_INTERVAL_MS = 3_000L
        private const val DEEZER_INTERVAL_MS = 200L

        // 埋め込みページと oEmbed で 1 人 2 回の通信になるので少し間を空ける
        private const val EMBED_INTERVAL_MS = 500L

        private const val RECENT_WINDOW_MS = 90L * 24 * 60 * 60 * 1000
        private const val FALLBACK_RETRY_SEC = 300L
        private const val MAX_WAIT_SEC = 6 * 60 * 60L

        // WorkManager の実行上限（約10分）より前に区切り、続きを別の Work として予約する
        private const val RUN_BUDGET_MS = 8 * 60_000L

        // 前面サービスとして動けたときの区切り（Android の dataSync の上限より十分短く）
        private const val FOREGROUND_BUDGET_MS = 50 * 60_000L
        private const val NETWORK_RETRY_SEC = 120L
        private const val MAX_CONSECUTIVE_FAILURES = 5
        private const val MAX_RETRIES = 6
        private const val NOTIFY_EVERY = 10
    }
}
