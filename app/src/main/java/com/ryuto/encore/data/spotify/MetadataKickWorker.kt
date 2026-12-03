package com.ryuto.encore.data.spotify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ryuto.encore.EncoreApp

class MetadataKickWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as EncoreApp).container
        if (container.spotifyStore.catalogReady()) container.spotifySync.enqueueMetadata()
        return Result.success()
    }
}
