package com.alif.downloader.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.alif.downloader.MainActivity
import com.alif.downloader.R
import com.alif.downloader.engine.YouTubeFeedClient
import java.util.concurrent.TimeUnit

class SubscriptionNotifierWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ALERTS_ENABLED, true)) {
            return Result.success()
        }
        if (!YouTubeFeedClient.isSignedIn()) {
            return Result.success()
        }

        val videos = YouTubeFeedClient.fetchSubscriptions()
        val latest = videos.firstOrNull() ?: return Result.success()

        val lastSeenId = prefs.getString(KEY_LAST_VIDEO_ID, null)
        if (lastSeenId == null) {
            prefs.edit().putString(KEY_LAST_VIDEO_ID, latest.videoId).apply()
            return Result.success()
        }

        if (latest.videoId != lastSeenId) {
            prefs.edit().putString(KEY_LAST_VIDEO_ID, latest.videoId).apply()
            sendNewVideoNotification(latest.channel, latest.title, latest.watchUrl)
        }

        return Result.success()
    }

    private fun sendNewVideoNotification(channel: String, title: String, watchUrl: String) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notifChannel = NotificationChannel(
                CHANNEL_ID,
                "New Subscribed Videos",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when subscribed YouTube channels upload new videos"
            }
            manager.createNotificationChannel(notifChannel)
        }

        val tapIntent = Intent(applicationContext, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, watchUrl)
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            watchUrl.hashCode(),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("New video from $channel")
            .setContentText(title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        manager.notify(watchUrl.hashCode(), notif)
    }

    companion object {
        const val PREFS_NAME = "alifs_downloader_prefs"
        const val KEY_LAST_VIDEO_ID = "last_sub_video_id"
        const val KEY_ALERTS_ENABLED = "sub_alerts_enabled"
        private const val CHANNEL_ID = "new_video_alerts"
        private const val WORK_NAME = "subscription_notifier_work"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<SubscriptionNotifierWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
