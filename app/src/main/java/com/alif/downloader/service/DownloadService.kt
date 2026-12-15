package com.alif.downloader.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.alif.downloader.AlifDownloaderApp
import com.alif.downloader.MainActivity
import com.alif.downloader.R
import com.alif.downloader.data.DownloadRepository
import com.alif.downloader.data.DownloadStatus
import com.alif.downloader.data.QualityOption
import com.alif.downloader.engine.DownloaderEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

class DownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = AtomicInteger(0)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val jobId = intent?.getStringExtra(EXTRA_JOB_ID) ?: return START_NOT_STICKY
        val url = intent.getStringExtra(EXTRA_URL) ?: return START_NOT_STICKY
        val qualityId = intent.getStringExtra(EXTRA_QUALITY_ID) ?: QualityOption.VIDEO_720.id
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Downloading media..."
        val quality = QualityOption.entries.firstOrNull { it.id == qualityId } ?: QualityOption.VIDEO_720

        val initialNotif = buildProgressNotification(title, "Starting...", 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, initialNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, initialNotif)
        }

        activeJobs.incrementAndGet()
        serviceScope.launch {
            try {
                if (!waitForEngine()) {
                    val err = (application as AlifDownloaderApp).initError ?: "Engine failed to initialize"
                    DownloadRepository.updateItem(jobId) {
                        it.copy(status = DownloadStatus.FAILED, statusText = "Failed", errorMessage = err)
                    }
                    showResultNotification("Download failed", err, jobId.hashCode())
                    return@launch
                }

                val result = DownloaderEngine.download(
                    context = applicationContext,
                    url = url,
                    quality = quality,
                    processId = jobId
                ) { progress, statusText ->
                    DownloadRepository.updateItem(jobId) {
                        it.copy(progress = progress, statusText = statusText)
                    }
                    val pct = (progress * 100f).toInt().coerceIn(0, 100)
                    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    manager.notify(NOTIFICATION_ID, buildProgressNotification(title, statusText, pct))
                }

                DownloadRepository.updateItem(jobId) {
                    it.copy(
                        title = result.title,
                        progress = 1f,
                        statusText = "Saved to Gallery / Music",
                        status = DownloadStatus.COMPLETED,
                        contentUri = result.contentUri,
                        filePath = result.filePath,
                        fileSizeBytes = result.fileSizeBytes
                    )
                }
                DownloadRepository.setBanner("Saved: ${result.title}")
                showResultNotification("Download Complete", result.title, jobId.hashCode())
            } catch (e: Exception) {
                DownloadRepository.updateItem(jobId) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        statusText = "Failed",
                        errorMessage = e.message ?: "Download error"
                    )
                }
                DownloadRepository.setBanner("Failed: ${e.message}")
                showResultNotification("Download Failed", e.message ?: "Error", jobId.hashCode())
            } finally {
                if (activeJobs.decrementAndGet() <= 0) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }

        return START_NOT_STICKY
    }

    private suspend fun waitForEngine(): Boolean {
        val app = application as AlifDownloaderApp
        repeat(40) {
            if (app.isEngineReady) return true
            if (app.initError != null) return false
            delay(250)
        }
        return app.isEngineReady
    }

    private fun buildProgressNotification(title: String, status: String, pct: Int): Notification {
        val tapIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, tapIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(status)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, pct, pct == 0)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun showResultNotification(title: String, text: String, notifId: Int) {
        val tapIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, tapIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notifId, notif)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Alif's Downloader Background",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows background video & audio download progress"
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "alifs_downloader_channel"
        const val NOTIFICATION_ID = 1001
        const val EXTRA_JOB_ID = "extra_job_id"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_QUALITY_ID = "extra_quality_id"
        const val EXTRA_TITLE = "extra_title"
    }
}
