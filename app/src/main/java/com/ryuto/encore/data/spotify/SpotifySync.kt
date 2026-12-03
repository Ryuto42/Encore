package com.ryuto.encore.data.spotify

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.ryuto.encore.domain.ImportState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

sealed interface MetadataWorkState {
    data object Idle : MetadataWorkState
    data object Waiting : MetadataWorkState
    data class Running(val tracksDone: Int, val tracksTotal: Int, val artistsDone: Int, val artistsTotal: Int) : MetadataWorkState {
        val done: Int get() = tracksDone + artistsDone
        val total: Int get() = tracksTotal + artistsTotal
    }
}

class SpotifySync(
    context: Context,
    private val store: SpotifyStore,
    importState: StateFlow<ImportState>,
    private val scope: CoroutineScope,
) {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    val metadataState: Flow<MetadataWorkState> = workManager.getWorkInfosForUniqueWorkFlow(METADATA_WORK).map { infos ->
        val running = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
        when {
            running != null -> MetadataWorkState.Running(
                tracksDone = running.progress.getInt(MetadataSyncWorker.KEY_TRACKS_DONE, 0),
                tracksTotal = running.progress.getInt(MetadataSyncWorker.KEY_TRACKS_TOTAL, 0),
                artistsDone = running.progress.getInt(MetadataSyncWorker.KEY_ARTISTS_DONE, 0),
                artistsTotal = running.progress.getInt(MetadataSyncWorker.KEY_ARTISTS_TOTAL, 0),
            )
            infos.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED } -> MetadataWorkState.Waiting
            else -> MetadataWorkState.Idle
        }
    }.distinctUntilChanged()

    init {
        scope.launch {
            // 以前のログイン機能の名残（最新の再生の定期取得とトークン）を消す
            workManager.cancelUniqueWork(LEGACY_RECENT_WORK)
            workManager.cancelUniqueWork(LEGACY_RECENT_NOW_WORK)
            store.cleanUp()
        }
        scope.launch {
            store.catalogReady.distinctUntilChanged().collect { ready ->
                if (ready) {
                    enqueueMetadata()
                    scheduleKick()
                } else {
                    workManager.cancelUniqueWork(METADATA_WORK)
                    workManager.cancelUniqueWork(KICK_WORK)
                }
            }
        }
        scope.launch {
            importState.filterIsInstance<ImportState.Done>().collect {
                if (store.catalogReady()) enqueueMetadata()
            }
        }
    }

    /**
     * 自動の予約は Wi‑Fi（従量課金ではない回線）のときだけ動く。
     * replace = true は「今すぐ取得」用（待機中の予約も取り消して即実行）。allowMetered はその1回だけモバイル通信でも動かす。
     */
    fun enqueueMetadata(replace: Boolean = false, allowMetered: Boolean = false) {
        workManager.enqueueUniqueWork(
            METADATA_WORK,
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            metadataRequest(0, allowMetered),
        )
    }

    internal fun continueMetadataLater(delaySec: Long, retries: Int) {
        workManager.enqueueUniqueWork(METADATA_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, metadataRequest(delaySec, retries = retries))
    }

    private fun metadataRequest(delaySec: Long, allowMetered: Boolean = false, retries: Int = 0) = OneTimeWorkRequestBuilder<MetadataSyncWorker>()
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(if (allowMetered) NetworkType.CONNECTED else NetworkType.UNMETERED)
                .build(),
        )
        .setInitialDelay(delaySec, TimeUnit.SECONDS)
        .setInputData(workDataOf(MetadataSyncWorker.KEY_RETRIES to retries))
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
        .build()

    private fun scheduleKick() {
        val request = PeriodicWorkRequestBuilder<MetadataKickWorker>(KICK_INTERVAL_HOURS, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
            .build()
        workManager.enqueueUniquePeriodicWork(KICK_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private companion object {
        const val KICK_WORK = "spotify_metadata_kick"
        const val KICK_INTERVAL_HOURS = 3L
        const val METADATA_WORK = "spotify_metadata"
        const val LEGACY_RECENT_WORK = "spotify_recent_plays"
        const val LEGACY_RECENT_NOW_WORK = "spotify_recent_plays_now"
    }
}
