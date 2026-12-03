package com.ryuto.encore.data.spotify

import android.app.NotificationChannel
import com.ryuto.encore.i18n.Lang
import com.ryuto.encore.i18n.tr
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import com.ryuto.encore.R
import kotlinx.coroutines.CancellationException
import java.util.Locale

object MetadataNotifications {
    private const val CHANNEL_ID = "metadata_sync"
    private const val NOTIFICATION_ID = 4201

    suspend fun startForeground(worker: CoroutineWorker, context: Context): Boolean = try {
        worker.setForeground(foregroundInfo(context, build(context, tr("画像を取得する準備をしています", "Getting ready to fetch images"), null)))
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // バックグラウンドからは前面サービスを始められないことがある
        false
    }

    fun update(context: Context, tracksDone: Int, tracksTotal: Int, artistsDone: Int, artistsTotal: Int) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val text = tr("ジャケット ${num(tracksDone)} / ${num(tracksTotal)}・" +
            "アーティスト ${num(artistsDone)} / ${num(artistsTotal)}",
            "Album art ${num(tracksDone)} / ${num(tracksTotal)} · " +
            "Artists ${num(artistsDone)} / ${num(artistsTotal)}")
        val progress = (tracksDone + artistsDone) to (tracksTotal + artistsTotal)
        try {
            manager.notify(NOTIFICATION_ID, build(context, text, progress))
        } catch (_: SecurityException) {
        }
    }

    private fun num(value: Int) = String.format(Lang.locale, "%,d", value)

    private fun foregroundInfo(context: Context, notification: android.app.Notification) =
        ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    private fun build(context: Context, text: String, progress: Pair<Int, Int>?): android.app.Notification {
        ensureChannel(context)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_encore)
            .setContentTitle("Encore")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .apply {
                if (progress != null && progress.second > 0) setProgress(progress.second, progress.first, false)
                else setProgress(0, 0, true)
            }
            .build()
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, tr("画像の取得", "Fetching images"), NotificationManager.IMPORTANCE_LOW).apply {
                description = tr("Wi‑Fi につながっている間、ジャケットやアーティスト写真を取得している進み具合を表示します", "Shows progress while album art and artist photos are fetched over Wi‑Fi")
            },
        )
    }
}
